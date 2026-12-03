package com.lightpeak.app.data

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 契约锁定单测：先于实现编写，锁定 ConfigRepository 的领域方法语义。
 *
 * 刻意用 FakeConfigStore（而非 Room）跑在 JVM 上：
 * - 不依赖 android.jar / Robolectric / instrumentation；
 * - 断言「局部写只动相关表」「多表聚合」「事务性删除」这些与存储实现无关的行为。
 * Room 侧的 Entity/DAO 测试由 data-entity 负责。
 */
class ConfigRepositoryTest {

    private lateinit var store: FakeConfigStore
    private lateinit var repo: ConfigRepository

    @Before
    fun setUp() {
        store = FakeConfigStore()
        repo = ConfigRepository(store, Dispatchers.Unconfined)
    }

    // ---- observeConfig：多表聚合 + 默认值 ----

    @Test
    fun observeConfig_initialEmitsEmptyDefault() = runBlocking {
        val cfg = repo.observeConfig().first()

        assertEquals(GlobalConfig(), cfg.global)
        assertTrue(cfg.servers.isEmpty())
        assertTrue(cfg.subscriptions.isEmpty())
        assertTrue(cfg.results.isEmpty())
        assertEquals(setOf(UNGROUPED_GROUP), cfg.visibleGroups)
        assertEquals("dest-whitelist", cfg.routeMode)
        assertEquals("none", cfg.domainResolution)
        assertTrue(cfg.appWhitelist.isEmpty())
        assertTrue(cfg.appBlacklist.isEmpty())
        assertEquals("", cfg.activeId)
    }

    @Test
    fun observeConfig_aggregatesAllTables() = runBlocking {
        store.state.value = GlobalState(
            global = GlobalConfig(logLevel = "debug", listenPort = "1090"),
            activeId = "s1",
            routeMode = "app-whitelist",
            domainResolution = "resolve",
            appWhitelist = setOf("com.a"),
            appBlacklist = setOf("com.b"),
        )
        store.servers.value = listOf(ServerConfig(id = "s1", name = "n1", subscriptionId = "sub1"))
        store.subscriptions.value = listOf(SubscriptionConfig(id = "sub1", name = "sub"))
        store.results.value = mapOf("s1" to ServerResult(latencyMs = 12, speedBps = 3.5))
        store.visibleGroups.value = setOf("sub1")
        store.policies.value = listOf(PolicyConfig(value = "a.com", action = "direct"))
        store.dnsProviders.value = listOf(DnsProviderConfig(id = "d1", name = "dns", addresses = listOf("1.1.1.1")))

        val cfg = repo.observeConfig().first()

        assertEquals("debug", cfg.global.logLevel)
        assertEquals("1090", cfg.global.listenPort)
        assertEquals(listOf(PolicyConfig(value = "a.com", action = "direct")), cfg.global.policies)
        assertEquals(listOf(DnsProviderConfig(id = "d1", name = "dns", addresses = listOf("1.1.1.1"))), cfg.global.dnsProviders)
        assertEquals("s1", cfg.activeId)
        assertEquals("app-whitelist", cfg.routeMode)
        assertEquals("resolve", cfg.domainResolution)
        assertEquals(setOf("com.a"), cfg.appWhitelist)
        assertEquals(setOf("com.b"), cfg.appBlacklist)
        assertEquals(setOf("sub1", UNGROUPED_GROUP), cfg.visibleGroups)
        assertEquals(1, cfg.servers.size)
        assertEquals(1, cfg.subscriptions.size)
        assertEquals(12, cfg.results["s1"]?.latencyMs)
        assertEquals(3.5, cfg.results["s1"]?.speedBps ?: 0.0, 0.0)
    }

    @Test
    fun observeConfig_localUpdateEmitsExactlyOnce() = runBlocking {
        val emissions = mutableListOf<AppConfig>()
        val job = launch(Dispatchers.Unconfined) {
            repo.observeConfig().take(2).collect { emissions += it }
        }

        repo.upsertServer(ServerConfig(id = "s1"))
        job.join()

        assertEquals(2, emissions.size)
        assertEquals(1, emissions[1].servers.size)
    }

    // ---- updateGlobal：单行局部更新 + Result 语义 ----

    @Test
    fun updateGlobal_onlyTouchesGlobalRow() = runBlocking {
        store.servers.value = listOf(ServerConfig(id = "s1"))

        val result = repo.updateGlobal { it.copy(logLevel = "warn") }

        assertTrue(result.isSuccess)
        assertEquals("warn", store.state.value.global.logLevel)
        assertEquals(1, store.servers.value.size)
        assertEquals(1, store.stateWrites)
        assertEquals(0, store.serverWrites)
    }

    @Test
    fun updateGlobal_failureIsWrappedInResult() = runBlocking {
        store.failStateWrite = true

        val result = repo.updateGlobal { it.copy(logLevel = "warn") }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }

    // ---- 显式 app 级写方法 ----

    @Test
    fun setActive_persistsId() = runBlocking {
        assertTrue(repo.setActive("s1").isSuccess)
        assertEquals("s1", store.state.value.activeId)
    }

    @Test
    fun appLevelSetters_persistIndependently() = runBlocking {
        assertTrue(repo.setRouteMode("dest-blacklist").isSuccess)
        assertEquals("dest-blacklist", store.state.value.routeMode)

        // 只改 domainResolution 列，不碰 domainStrategy（后者由 ViewModel 独立写路径负责）。
        assertTrue(repo.setDomainResolution("resolve").isSuccess)
        assertEquals("resolve", store.state.value.domainResolution)
        assertEquals("asis", store.state.value.global.domainStrategy)

        assertTrue(repo.setAppWhitelist(setOf("com.a")).isSuccess)
        assertEquals(setOf("com.a"), store.state.value.appWhitelist)

        assertTrue(repo.setAppBlacklist(setOf("com.b")).isSuccess)
        assertEquals(setOf("com.b"), store.state.value.appBlacklist)

        assertEquals(4, store.stateWrites)
    }

    // ---- Server / Result：局部写、级联删除 ----

    @Test
    fun upsertServer_insertThenUpdate() = runBlocking {
        repo.upsertServer(ServerConfig(id = "s1", name = "a"))
        repo.upsertServer(ServerConfig(id = "s1", name = "b"))

        assertEquals(1, store.servers.value.size)
        assertEquals("b", store.servers.value[0].name)
    }

    @Test
    fun deleteServers_removesServersAndTheirResults() = runBlocking {
        store.servers.value = listOf(ServerConfig(id = "s1"), ServerConfig(id = "s2"))
        store.results.value = mapOf(
            "s1" to ServerResult(latencyMs = 1),
            "s2" to ServerResult(latencyMs = 2),
        )

        assertTrue(repo.deleteServers(setOf("s1")).isSuccess)

        assertEquals(listOf("s2"), store.servers.value.map { it.id })
        assertEquals(setOf("s2"), store.results.value.keys)
    }

    @Test
    fun updateResults_upsertsOnlyProvidedKeys() = runBlocking {
        store.results.value = mapOf(
            "s1" to ServerResult(latencyMs = 1),
            "s2" to ServerResult(latencyMs = 2),
        )

        assertTrue(repo.updateResults(mapOf("s1" to ServerResult(latencyMs = 9))).isSuccess)

        assertEquals(9, store.results.value["s1"]?.latencyMs)
        assertEquals(2, store.results.value["s2"]?.latencyMs)
        assertEquals(2, store.results.value.size)
    }

    // ---- Subscription：事务级联删除服务器与结果 ----

    @Test
    fun upsertSubscription_insertAndUpdate() = runBlocking {
        repo.upsertSubscription(SubscriptionConfig(id = "sub1", name = "a"))
        repo.upsertSubscription(SubscriptionConfig(id = "sub1", name = "b"))

        assertEquals(1, store.subscriptions.value.size)
        assertEquals("b", store.subscriptions.value[0].name)
    }

    @Test
    fun deleteSubscriptions_cascadesServersAndResults() = runBlocking {
        store.subscriptions.value = listOf(SubscriptionConfig(id = "sub1"), SubscriptionConfig(id = "sub2"))
        store.servers.value = listOf(
            ServerConfig(id = "s1", subscriptionId = "sub1"),
            ServerConfig(id = "s2", subscriptionId = "sub1"),
            ServerConfig(id = "s3", subscriptionId = "sub2"),
            ServerConfig(id = "s4", subscriptionId = ""),
        )
        store.results.value = mapOf(
            "s1" to ServerResult(), "s2" to ServerResult(),
            "s3" to ServerResult(), "s4" to ServerResult(),
        )

        assertTrue(repo.deleteSubscriptions(setOf("sub1")).isSuccess)

        assertEquals(setOf("sub2"), store.subscriptions.value.map { it.id }.toSet())
        assertEquals(setOf("s3", "s4"), store.servers.value.map { it.id }.toSet())
        assertEquals(setOf("s3", "s4"), store.results.value.keys)
    }

    // ---- VisibleGroups / Policies / DnsProvider ----

    @Test
    fun setVisibleGroups_storesRawAndInjectsUngroupedOnRead() = runBlocking {
        assertTrue(repo.setVisibleGroups(setOf("sub1")).isSuccess)

        // 表内只存被勾选的订阅分组；UNGROUPED 由读取侧注入。
        assertEquals(setOf("sub1"), store.visibleGroups.value)
        assertEquals(setOf("sub1", UNGROUPED_GROUP), repo.observeConfig().first().visibleGroups)
    }

    @Test
    fun replacePolicies_replacesAllKeepingOrder() = runBlocking {
        store.policies.value = listOf(PolicyConfig(value = "old"))
        val next = listOf(PolicyConfig(value = "a"), PolicyConfig(value = "b"))

        assertTrue(repo.replacePolicies(next).isSuccess)

        assertEquals(next, store.policies.value)
    }

    @Test
    fun dnsProvider_upsertAndDelete() = runBlocking {
        assertTrue(repo.upsertDnsProvider(DnsProviderConfig(id = "d1", name = "A")).isSuccess)
        assertTrue(repo.upsertDnsProvider(DnsProviderConfig(id = "d2", name = "B")).isSuccess)
        assertEquals(2, store.dnsProviders.value.size)

        assertTrue(repo.deleteDnsProvider("d1").isSuccess)
        assertEquals(listOf("d2"), store.dnsProviders.value.map { it.id })
    }

    // ---- 写线程契约 ----

    @Test
    fun writesRunOnConfiguredDispatcher() = runBlocking {
        val counting = CountingDispatcher()
        val dispatched = ConfigRepository(store, counting)

        dispatched.updateGlobal { it.copy(logLevel = "trace") }

        assertTrue(counting.count > 0)
    }
}

/** Fake 存储层：用 StateFlow 模拟 Room DAO 的 Flow，并统计每个表的写入次数。 */
private class FakeConfigStore : ConfigStore {
    val state = MutableStateFlow(GlobalState())
    val servers = MutableStateFlow<List<ServerConfig>>(emptyList())
    val subscriptions = MutableStateFlow<List<SubscriptionConfig>>(emptyList())
    val results = MutableStateFlow<Map<String, ServerResult>>(emptyMap())
    val visibleGroups = MutableStateFlow<Set<String>>(emptySet())
    val policies = MutableStateFlow<List<PolicyConfig>>(emptyList())
    val dnsProviders = MutableStateFlow<List<DnsProviderConfig>>(emptyList())

    var stateWrites = 0
    var serverWrites = 0
    var subscriptionWrites = 0
    var resultWrites = 0
    var groupWrites = 0
    var policyWrites = 0
    var dnsWrites = 0
    var failStateWrite = false

    override suspend fun snapshot(): AppConfig = AppConfig(
        global = state.value.global.copy(
            policies = policies.value,
            dnsProviders = dnsProviders.value,
        ),
        servers = servers.value,
        subscriptions = subscriptions.value,
        activeId = state.value.activeId,
        results = results.value,
        visibleGroups = visibleGroups.value + com.lightpeak.app.data.UNGROUPED_GROUP,
        routeMode = state.value.routeMode,
        domainResolution = state.value.domainResolution,
        appWhitelist = state.value.appWhitelist,
        appBlacklist = state.value.appBlacklist,
    )

    override fun observeState(): Flow<GlobalState> = state
    override fun observeServers(): Flow<List<ServerConfig>> = servers
    override fun observeSubscriptions(): Flow<List<SubscriptionConfig>> = subscriptions
    override fun observeResults(): Flow<Map<String, ServerResult>> = results
    override fun observeVisibleGroups(): Flow<Set<String>> = visibleGroups
    override fun observePolicies(): Flow<List<PolicyConfig>> = policies
    override fun observeDnsProviders(): Flow<List<DnsProviderConfig>> = dnsProviders

    private fun writeState(block: (GlobalState) -> GlobalState) {
        stateWrites++
        if (failStateWrite) throw IllegalStateException("state write failed")
        state.value = block(state.value)
    }

    override suspend fun updateState(block: (GlobalState) -> GlobalState) = writeState(block)

    override suspend fun setActive(id: String) = writeState { it.copy(activeId = id) }

    override suspend fun setRouteMode(mode: String) = writeState { it.copy(routeMode = mode) }

    override suspend fun setDomainResolution(value: String) = writeState {
        it.copy(domainResolution = value)
    }

    override suspend fun setAppWhitelist(packages: Set<String>) = writeState {
        it.copy(appWhitelist = packages)
    }

    override suspend fun setAppBlacklist(packages: Set<String>) = writeState {
        it.copy(appBlacklist = packages)
    }

    override suspend fun upsertServer(server: ServerConfig) {
        serverWrites++
        servers.value = servers.value.filterNot { it.id == server.id } + server
    }

    override suspend fun deleteServers(ids: Set<String>) {
        serverWrites++
        servers.value = servers.value.filterNot { it.id in ids }
        results.value = results.value.filterKeys { it !in ids }
    }

    override suspend fun upsertSubscription(sub: SubscriptionConfig) {
        subscriptionWrites++
        subscriptions.value = subscriptions.value.filterNot { it.id == sub.id } + sub
    }

    override suspend fun deleteSubscriptions(ids: Set<String>) {
        subscriptionWrites++
        val removedServerIds = servers.value.filter { it.subscriptionId in ids }.map { it.id }.toSet()
        subscriptions.value = subscriptions.value.filterNot { it.id in ids }
        servers.value = servers.value.filterNot { it.subscriptionId in ids }
        results.value = results.value.filterKeys { it !in removedServerIds }
    }

    override suspend fun setVisibleGroups(ids: Set<String>) {
        groupWrites++
        visibleGroups.value = ids
    }

    override suspend fun replacePolicies(list: List<PolicyConfig>) {
        policyWrites++
        policies.value = list
    }

    override suspend fun updateResults(map: Map<String, ServerResult>) {
        resultWrites++
        results.value = results.value + map
    }

    override suspend fun upsertDnsProvider(p: DnsProviderConfig) {
        dnsWrites++
        dnsProviders.value = dnsProviders.value.filterNot { it.id == p.id } + p
    }

    override suspend fun deleteDnsProvider(id: String) {
        dnsWrites++
        dnsProviders.value = dnsProviders.value.filterNot { it.id == id }
    }
}

/** 验证所有写方法都切到调用方指定的 dispatcher（生产构造传入 Dispatchers.IO）。 */
private class CountingDispatcher : kotlinx.coroutines.CoroutineDispatcher() {
    var count = 0
    override fun dispatch(context: CoroutineContext, block: Runnable) {
        count++
        block.run()
    }
}
