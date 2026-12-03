package com.lightpeak.app.data

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import com.lightpeak.app.data.entity.AppDatabase
import com.lightpeak.app.data.entity.DnsProviderEntity
import com.lightpeak.app.data.entity.GlobalConfigEntity
import com.lightpeak.app.data.entity.PolicyEntity
import com.lightpeak.app.data.entity.ServerEntity
import com.lightpeak.app.data.entity.ServerResultEntity
import com.lightpeak.app.data.entity.SubscriptionEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

/**
 * 全局配置单行表的完整快照。
 *
 * GlobalConfig 领域模型保持不变（顶层 JSON 形状是导出与 gobridge 契约的一部分），
 * 但 activeId / routeMode / domainResolution / appWhitelist / appBlacklist 这些
 * AppConfig 顶层字段落在这张单行表里；GlobalState 只是存储层与领域层之间的 DTO。
 */
internal data class GlobalState(
    val global: GlobalConfig = GlobalConfig(),
    val activeId: String = "",
    val routeMode: String = "dest-whitelist",
    val domainResolution: String = "none",
    val appWhitelist: Set<String> = emptySet(),
    val appBlacklist: Set<String> = emptySet(),
)

/**
 * 存储层契约：每组实体一个 Flow，写入按表拆分。
 *
 * 1. Repository 单测可以完全跑在 JVM 上（FakeConfigStore），无需 Room / Robolectric；
 * 2. Entity <-> 领域模型的映射集中在 [RoomConfigStore] 一个地方；
 * 3. app 级字段用单列写方法，避免为了改一个字段重写整行。
 */
internal interface ConfigStore {
    /** One-shot snapshot for service-layer callers that cannot collect a Flow. */
    suspend fun snapshot(): AppConfig
    /** 任一配置表发生已提交写入时发射一次；事务内多表变更合并为一次。 */
    fun observeChanges(): Flow<Unit>
    fun observeState(): Flow<GlobalState>
    fun observeServers(): Flow<List<ServerConfig>>
    fun observeSubscriptions(): Flow<List<SubscriptionConfig>>
    fun observeResults(): Flow<Map<String, ServerResult>>
    fun observeVisibleGroups(): Flow<Set<String>>
    fun observePolicies(): Flow<List<PolicyConfig>>
    fun observeDnsProviders(): Flow<List<DnsProviderConfig>>

    /** 单事务读改写 global_config 单行（仅用于 updateGlobal）。 */
    suspend fun updateState(block: (GlobalState) -> GlobalState)
    /** 单事务：读改写 global 行并整体替换 dns_providers。 */
    suspend fun updateStateAndDnsProviders(block: (GlobalConfig) -> GlobalConfig)
    suspend fun setActive(id: String)
    suspend fun setRouteMode(mode: String)
    suspend fun setDomainResolution(value: String)
    suspend fun setAppWhitelist(packages: Set<String>)
    suspend fun setAppBlacklist(packages: Set<String>)
    suspend fun upsertServer(server: ServerConfig)
    suspend fun deleteServers(ids: Set<String>)
    suspend fun upsertSubscription(sub: SubscriptionConfig)
    /** 单事务：删订阅，服务器与结果由 Room 外键 CASCADE 清理。 */
    suspend fun deleteSubscriptions(ids: Set<String>)
    suspend fun setVisibleGroups(ids: Set<String>)
    /** 单事务：清空后按入参顺序重建。 */
    suspend fun replacePolicies(list: List<PolicyConfig>)
    /** 仅 upsert 传入 key，不清空其它节点的测速结果。 */
    suspend fun updateResults(map: Map<String, ServerResult>)
    suspend fun upsertDnsProvider(p: DnsProviderConfig)
    suspend fun deleteDnsProvider(id: String)
    /** 单事务：删差集旧节点、upsert 新节点、更新订阅行并切换 activeId。 */
    suspend fun replaceSubscriptionData(
        subId: String,
        staleIds: Set<String>,
        incoming: List<ServerConfig>,
        updatedSub: SubscriptionConfig,
        activeId: String,
    )
}

/**
 * 领域化配置仓库。
 *
 * - 不做旧 JSON 读取、数据迁移、外部导入；首次启动各表为空，全局行使用 [GlobalState] 默认值；
 * - 所有写在 [io] 上执行，返回 [Result]（异常包装而非抛出）；
 * - 导出/分享逻辑不属于本类，由 ViewModel 层负责。
 */
class ConfigRepository internal constructor(
    private val store: ConfigStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    constructor(context: Context) : this(
        store = RoomConfigStore(context.applicationContext),
        io = Dispatchers.IO,
    )

    /**
     * Synchronous snapshot for service-layer callers that cannot collect a Flow.
     * Must not be called on the main thread.
     */
    fun currentConfig(): AppConfig = runBlocking(io) { store.snapshot() }

    /**
     * 多表聚合：每次已提交的写事务只做一次事务内快照。
     * 不用多表 combine，避免各表 Flow 分别重发导致「节点已删但结果还在」的中间态。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeConfig(): Flow<AppConfig> = store.observeChanges()
        .mapLatest { withContext(io) { store.snapshot() } }

    suspend fun updateGlobal(block: (GlobalConfig) -> GlobalConfig): Result<Unit> = write {
        store.updateState { state -> state.copy(global = block(state.global)) }
    }

    /** 单事务写 global 行 + dns_providers；block 收到的 GlobalConfig 含当前 dnsProviders。 */
    suspend fun atomicUpdateGlobalWithDns(block: (GlobalConfig) -> GlobalConfig): Result<Unit> = write {
        store.updateStateAndDnsProviders(block)
    }

    suspend fun setActive(id: String): Result<Unit> = write { store.setActive(id) }

    suspend fun setRouteMode(mode: String): Result<Unit> = write { store.setRouteMode(mode) }

    /** 只写 domainResolution 列；domainStrategy 由 ViewModel 的独立写路径负责。 */
    suspend fun setDomainResolution(value: String): Result<Unit> = write {
        store.setDomainResolution(value)
    }

    suspend fun setAppWhitelist(packages: Set<String>): Result<Unit> = write {
        store.setAppWhitelist(packages)
    }

    suspend fun setAppBlacklist(packages: Set<String>): Result<Unit> = write {
        store.setAppBlacklist(packages)
    }

    suspend fun upsertServer(server: ServerConfig): Result<Unit> = write {
        store.upsertServer(server)
    }

    suspend fun deleteServers(ids: Set<String>): Result<Unit> = write {
        store.deleteServers(ids)
    }

    suspend fun upsertSubscription(sub: SubscriptionConfig): Result<Unit> = write {
        store.upsertSubscription(sub)
    }

    suspend fun deleteSubscriptions(ids: Set<String>): Result<Unit> = write {
        store.deleteSubscriptions(ids)
    }

    /** 单事务替换订阅数据：仅删差集节点，保留其余节点的测速结果。 */
    suspend fun replaceSubscriptionData(
        subId: String,
        staleIds: Set<String>,
        incoming: List<ServerConfig>,
        updatedSub: SubscriptionConfig,
        activeId: String,
    ): Result<Unit> = write {
        store.replaceSubscriptionData(subId, staleIds, incoming, updatedSub, activeId)
    }

    suspend fun setVisibleGroups(ids: Set<String>): Result<Unit> = write {
        // 表里只存订阅分组；UNGROUPED 在读取侧注入。
        store.setVisibleGroups(ids - UNGROUPED_GROUP)
    }

    suspend fun replacePolicies(list: List<PolicyConfig>): Result<Unit> = write {
        store.replacePolicies(list)
    }

    suspend fun updateResults(map: Map<String, ServerResult>): Result<Unit> = write {
        store.updateResults(map)
    }

    suspend fun upsertDnsProvider(p: DnsProviderConfig): Result<Unit> = write {
        store.upsertDnsProvider(p)
    }

    suspend fun deleteDnsProvider(id: String): Result<Unit> = write {
        store.deleteDnsProvider(id)
    }

    private suspend fun write(action: suspend () -> Unit): Result<Unit> =
        runCatching { withContext(io) { action() } }
}

private val CONFIG_TABLES = arrayOf(
    "global_config", "subscriptions", "servers", "policies",
    "server_results", "visible_groups", "dns_providers",
)

/** Room 实现：DAO 的 Flow<Entity> 映射成领域模型，写在 Dispatchers.IO 上由 Repository 保证。 */
private class RoomConfigStore(context: Context) : ConfigStore {
    private val db = Room.databaseBuilder(context, AppDatabase::class.java, "lightpeak.db")
        // 内测阶段允许丢数据：DB 损坏/版本冲突时重建，不做迁移。
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()

    private val globalDao = db.globalConfigDao()
    private val subscriptionDao = db.subscriptionDao()
    private val serverDao = db.serverDao()
    private val policyDao = db.policyDao()
    private val resultDao = db.serverResultDao()
    private val groupDao = db.visibleGroupDao()
    private val dnsDao = db.dnsProviderDao()

    override fun observeChanges(): Flow<Unit> =
        db.invalidationTracker.createFlow(*CONFIG_TABLES, emitInitialState = true).map { }

    /** 事务内一次性读取所有表，保证 servers/results/activeId 来自同一快照。 */
    override suspend fun snapshot(): AppConfig = db.withTransaction {
        val state = globalDao.get()?.toGlobalState() ?: GlobalState()
        assembleAppConfig(
            state = state,
            servers = serverDao.getAll().map { it.toModel() },
            subscriptions = subscriptionDao.getAll().map { it.toModel() },
            results = resultDao.getAll().associate { it.serverId to it.toModel() },
            groups = groupDao.getAll().toSet(),
            policies = policyDao.getAll().map { it.toModel() },
            dnsProviders = dnsDao.getAll().map { it.toModel() },
        )
    }

    override fun observeState(): Flow<GlobalState> =
        globalDao.observe().map { it?.toGlobalState() ?: GlobalState() }

    override fun observeServers(): Flow<List<ServerConfig>> =
        serverDao.observeAll().map { list -> list.map { it.toModel() } }

    override fun observeSubscriptions(): Flow<List<SubscriptionConfig>> =
        subscriptionDao.observeAll().map { list -> list.map { it.toModel() } }

    override fun observeResults(): Flow<Map<String, ServerResult>> =
        resultDao.observeAll().map { list -> list.associate { it.serverId to it.toModel() } }

    override fun observeVisibleGroups(): Flow<Set<String>> =
        groupDao.observeAll().map { it.toSet() }

    override fun observePolicies(): Flow<List<PolicyConfig>> =
        policyDao.observeAll().map { list -> list.map { it.toModel() } }

    override fun observeDnsProviders(): Flow<List<DnsProviderConfig>> =
        dnsDao.observeAll().map { list -> list.map { it.toModel() } }

    /** 首次启动时单行还不存在；单列 UPDATE 会静默影响 0 行，先补出默认行。 */
    private suspend fun ensureGlobalRow() {
        if (globalDao.get() == null) globalDao.upsert(GlobalConfigEntity())
    }

    override suspend fun updateState(block: (GlobalState) -> GlobalState) {
        db.withTransaction {
            val entity = globalDao.get() ?: GlobalConfigEntity()
            globalDao.upsert(entity.withGlobalState(block(entity.toGlobalState())))
        }
    }

    override suspend fun updateStateAndDnsProviders(block: (GlobalConfig) -> GlobalConfig) {
        db.withTransaction {
            val entity = globalDao.get() ?: GlobalConfigEntity()
            val state = entity.toGlobalState()
            val current = state.global.copy(
                dnsProviders = dnsDao.getAll().map { it.toModel() },
            )
            val next = block(current)
            globalDao.upsert(entity.withGlobalState(state.copy(global = next)))
            dnsDao.deleteAll()
            dnsDao.upsertAll(next.dnsProviders.mapIndexed { index, p ->
                DnsProviderEntity(
                    id = p.id,
                    position = index,
                    name = p.name,
                    type = p.type,
                    addresses = p.addresses,
                )
            })
        }
    }

    override suspend fun setActive(id: String) = db.withTransaction {
        ensureGlobalRow()
        globalDao.setActiveId(id)
    }

    override suspend fun setRouteMode(mode: String) = db.withTransaction {
        ensureGlobalRow()
        globalDao.setRouteMode(mode)
    }

    override suspend fun setDomainResolution(value: String) = db.withTransaction {
        ensureGlobalRow()
        globalDao.setDomainResolution(value)
    }

    override suspend fun setAppWhitelist(packages: Set<String>) = db.withTransaction {
        ensureGlobalRow()
        globalDao.setAppWhitelist(packages.toList())
    }

    override suspend fun setAppBlacklist(packages: Set<String>) = db.withTransaction {
        ensureGlobalRow()
        globalDao.setAppBlacklist(packages.toList())
    }

    override suspend fun upsertServer(server: ServerConfig) = serverDao.upsert(server.toEntity())

    override suspend fun deleteServers(ids: Set<String>) {
        if (ids.isEmpty()) return
        // server_results 外键 CASCADE 会一并清理。
        db.withTransaction { serverDao.deleteByIds(ids.toList()) }
    }

    override suspend fun upsertSubscription(sub: SubscriptionConfig) =
        subscriptionDao.upsert(sub.toEntity())

    override suspend fun deleteSubscriptions(ids: Set<String>) {
        if (ids.isEmpty()) return
        // subscriptions -> servers -> server_results 两级外键 CASCADE。
        db.withTransaction { subscriptionDao.deleteByIds(ids.toList()) }
    }

    override suspend fun replaceSubscriptionData(
        subId: String,
        staleIds: Set<String>,
        incoming: List<ServerConfig>,
        updatedSub: SubscriptionConfig,
        activeId: String,
    ) {
        db.withTransaction {
            // 只允许删除确实属于该订阅的节点，避免误删未分组节点及其测速结果。
            val owned = serverDao.getBySubscription(subId).map { it.id }.toSet()
            val toDelete = staleIds intersect owned
            if (toDelete.isNotEmpty()) serverDao.deleteByIds(toDelete.toList())
            incoming.forEach { serverDao.upsert(it.toEntity()) }
            subscriptionDao.upsert(updatedSub.copy(id = subId).toEntity())
            ensureGlobalRow()
            globalDao.setActiveId(activeId)
        }
    }

    override suspend fun setVisibleGroups(ids: Set<String>) =
        groupDao.replaceAll(ids.toList())

    override suspend fun replacePolicies(list: List<PolicyConfig>) =
        policyDao.replaceAll(list.mapIndexed { index, p ->
            PolicyEntity(position = index, type = p.type, value = p.value, action = p.action)
        })

    override suspend fun updateResults(map: Map<String, ServerResult>) {
        if (map.isEmpty()) return
        resultDao.upsertAll(map.map { (id, result) ->
            ServerResultEntity(
                serverId = id,
                latencyMs = result.latencyMs,
                speedBps = result.speedBps,
                testedAt = result.testedAt,
            )
        })
    }

    override suspend fun upsertDnsProvider(p: DnsProviderConfig) {
        db.withTransaction {
            val all = dnsDao.getAll()
            val position = all.firstOrNull { it.id == p.id }?.position
                ?: (all.maxOfOrNull { it.position }?.plus(1) ?: 0)
            dnsDao.upsert(
                DnsProviderEntity(
                    id = p.id,
                    position = position,
                    name = p.name,
                    type = p.type,
                    addresses = p.addresses,
                ),
            )
        }
    }

    override suspend fun deleteDnsProvider(id: String) = dnsDao.deleteById(id)
}

// ---- 唯一组装入口：observeConfig 与 snapshot 共用，避免两处逻辑漂移 ----

internal fun assembleAppConfig(
    state: GlobalState,
    servers: List<ServerConfig>,
    subscriptions: List<SubscriptionConfig>,
    results: Map<String, ServerResult>,
    groups: Set<String>,
    policies: List<PolicyConfig>,
    dnsProviders: List<DnsProviderConfig>,
): AppConfig = AppConfig(
    global = state.global.copy(policies = policies, dnsProviders = dnsProviders),
    servers = servers,
    subscriptions = subscriptions,
    activeId = state.activeId,
    results = results,
    // 未分组始终可见；visible_groups 表只存被勾选的订阅分组。
    visibleGroups = groups + UNGROUPED_GROUP,
    routeMode = state.routeMode,
    domainResolution = state.domainResolution,
    appWhitelist = state.appWhitelist,
    appBlacklist = state.appBlacklist,
)

// ---- Entity <-> 领域模型映射 ----

private fun GlobalConfigEntity.toGlobalState() = GlobalState(
    global = GlobalConfig(
        listenPort = listenPort,
        allowLan = allowLan,
        logLevel = logLevel,
        proxyMode = proxyMode,
        autoStart = autoStart,
        envProxy = envProxy,
        softRender = softRender,
        touchBar = touchBar,
        routeCn = routeCn,
        routeAds = routeAds,
        domainStrategy = domainStrategy,
        dnsPreset = dnsPreset,
        dnsCustom = dnsCustom,
        dnsProviderId = dnsProviderId,
        tunEnabled = tunEnabled,
        tunName = tunName,
        tunMtu = tunMtu,
        tunGateway = tunGateway,
        proxyEnabled = proxyEnabled,
        speedNotification = speedNotification,
    ),
    activeId = activeId,
    routeMode = routeMode,
    domainResolution = domainResolution,
    appWhitelist = appWhitelist.toSet(),
    appBlacklist = appBlacklist.toSet(),
)

private fun GlobalConfigEntity.withGlobalState(state: GlobalState) = copy(
    listenPort = state.global.listenPort,
    allowLan = state.global.allowLan,
    logLevel = state.global.logLevel,
    proxyMode = state.global.proxyMode,
    autoStart = state.global.autoStart,
    envProxy = state.global.envProxy,
    softRender = state.global.softRender,
    touchBar = state.global.touchBar,
    routeCn = state.global.routeCn,
    routeAds = state.global.routeAds,
    domainStrategy = state.global.domainStrategy,
    dnsPreset = state.global.dnsPreset,
    dnsCustom = state.global.dnsCustom,
    dnsProviderId = state.global.dnsProviderId,
    tunEnabled = state.global.tunEnabled,
    tunName = state.global.tunName,
    tunMtu = state.global.tunMtu,
    tunGateway = state.global.tunGateway,
    proxyEnabled = state.global.proxyEnabled,
    speedNotification = state.global.speedNotification,
    activeId = state.activeId,
    routeMode = state.routeMode,
    domainResolution = state.domainResolution,
    appWhitelist = state.appWhitelist.toList(),
    appBlacklist = state.appBlacklist.toList(),
)

internal fun ServerEntity.toModel() = ServerConfig(
    id = id,
    subscriptionId = subscriptionId ?: "",
    name = name,
    protocol = protocol,
    address = address,
    port = port,
    secret = secret,
    method = method,
    user = user,
    pass = pass,
    peerKey = peerKey,
    flow = flow,
    vlessEncrypt = vlessEncrypt,
    vmessSecurity = vmessSecurity,
    vmessAlterId = vmessAlterId,
    freedomDomainStrategy = freedomDomainStrategy,
    inboundTag = inboundTag,
    wgPreSharedKey = wgPreSharedKey,
    wgKeepAlive = wgKeepAlive,
    wgMtu = wgMtu,
    wgLocalAddr = wgLocalAddr,
    remoteDns = remoteDns,
    network = network,
    path = path,
    host = host,
    service = service,
    security = security,
    sni = sni,
    alpn = alpn,
    fingerprint = fingerprint,
    allowInsecure = allowInsecure,
    publicKey = publicKey,
    shortId = shortId,
    spiderX = spiderX,
)

internal fun ServerConfig.toEntity() = ServerEntity(
    id = id,
    subscriptionId = subscriptionId.ifBlank { null },
    name = name,
    protocol = protocol,
    address = address,
    port = port,
    secret = secret,
    method = method,
    user = user,
    pass = pass,
    peerKey = peerKey,
    flow = flow,
    vlessEncrypt = vlessEncrypt,
    vmessSecurity = vmessSecurity,
    vmessAlterId = vmessAlterId,
    freedomDomainStrategy = freedomDomainStrategy,
    inboundTag = inboundTag,
    wgPreSharedKey = wgPreSharedKey,
    wgKeepAlive = wgKeepAlive,
    wgMtu = wgMtu,
    wgLocalAddr = wgLocalAddr,
    remoteDns = remoteDns,
    network = network,
    path = path,
    host = host,
    service = service,
    security = security,
    sni = sni,
    alpn = alpn,
    fingerprint = fingerprint,
    allowInsecure = allowInsecure,
    publicKey = publicKey,
    shortId = shortId,
    spiderX = spiderX,
)

private fun SubscriptionEntity.toModel() = SubscriptionConfig(
    id = id,
    name = name,
    url = url,
    createdAt = createdAt,
    updatedAt = updatedAt,
    serverCount = serverCount,
    lastError = lastError,
)

private fun SubscriptionConfig.toEntity() = SubscriptionEntity(
    id = id,
    name = name,
    url = url,
    createdAt = createdAt,
    updatedAt = updatedAt,
    serverCount = serverCount,
    lastError = lastError,
)

private fun PolicyEntity.toModel() = PolicyConfig(type = type, value = value, action = action)

private fun ServerResultEntity.toModel() = ServerResult(
    latencyMs = latencyMs,
    speedBps = speedBps,
    testedAt = testedAt,
)

private fun DnsProviderEntity.toModel() = DnsProviderConfig(
    id = id,
    name = name,
    type = type,
    addresses = addresses,
)
