package com.lightpeak.app.data.entity

import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Room in-memory database 契约测试：覆盖单表 CRUD、外键级联、position 保序、
 * JSON TypeConverter 落库往返，以及单列局部 UPDATE。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppDatabaseTest {
    private lateinit var db: AppDatabase
    private lateinit var globalConfigDao: GlobalConfigDao
    private lateinit var subscriptionDao: SubscriptionDao
    private lateinit var serverDao: ServerDao
    private lateinit var policyDao: PolicyDao
    private lateinit var serverResultDao: ServerResultDao
    private lateinit var visibleGroupDao: VisibleGroupDao
    private lateinit var dnsProviderDao: DnsProviderDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java,
        )
            .allowMainThreadQueries()
            .build()
        globalConfigDao = db.globalConfigDao()
        subscriptionDao = db.subscriptionDao()
        serverDao = db.serverDao()
        policyDao = db.policyDao()
        serverResultDao = db.serverResultDao()
        visibleGroupDao = db.visibleGroupDao()
        dnsProviderDao = db.dnsProviderDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun globalConfigSingleRowCrudAndTargetedUpdates() = runBlocking {
        assertNull(globalConfigDao.get())

        globalConfigDao.upsert(GlobalConfigEntity())
        assertEquals(1, globalConfigDao.get()!!.id)
        assertEquals("10808", globalConfigDao.get()!!.listenPort)

        // upsert 同一主键必须只保留一行，并覆盖内容。
        globalConfigDao.upsert(GlobalConfigEntity(listenPort = "1090"))
        assertEquals("1090", globalConfigDao.get()!!.listenPort)

        globalConfigDao.update(globalConfigDao.get()!!.copy(logLevel = "debug"))
        assertEquals("debug", globalConfigDao.get()!!.logLevel)

        // app 级字段只 UPDATE 对应列，不能影响其它列。
        globalConfigDao.setActiveId("s1")
        globalConfigDao.setRouteMode("app-whitelist")
        globalConfigDao.setDomainResolution("resolve")
        globalConfigDao.setAppWhitelist(listOf("com.a", "com.b"))
        globalConfigDao.setAppBlacklist(listOf("com.c"))

        val reloaded = globalConfigDao.get()!!
        assertEquals("s1", reloaded.activeId)
        assertEquals("app-whitelist", reloaded.routeMode)
        assertEquals("resolve", reloaded.domainResolution)
        assertEquals(listOf("com.a", "com.b"), reloaded.appWhitelist)
        assertEquals(listOf("com.c"), reloaded.appBlacklist)
        assertEquals("debug", reloaded.logLevel)
    }

    @Test
    fun globalConfigFlowEmitsLatestRow() = runBlocking {
        globalConfigDao.upsert(GlobalConfigEntity())

        assertEquals(1, globalConfigDao.observe().first()!!.id)

        globalConfigDao.setRouteMode("dest-blacklist")
        assertEquals("dest-blacklist", globalConfigDao.observe().first()!!.routeMode)
    }

    @Test
    fun subscriptionAndServerCrudUngroupedAndCascade() = runBlocking {
        subscriptionDao.upsert(SubscriptionEntity(id = "sub1", name = "订阅 A", url = "https://x"))

        val s1 = ServerEntity(id = "s1", name = "节点1", subscriptionId = "sub1")
        val s2 = ServerEntity(id = "s2", name = "节点2", subscriptionId = "sub1")
        val ungrouped = ServerEntity(id = "s3", name = "未分组", subscriptionId = null)
        serverDao.upsertAll(listOf(s1, s2, ungrouped))

        assertEquals(3, serverDao.getAll().size)
        assertEquals(2, serverDao.getBySubscription("sub1").size)
        assertEquals(listOf("s3"), serverDao.getBySubscription(null).map { it.id })
        assertEquals("订阅 A", subscriptionDao.getById("sub1")!!.name)

        // 更新分组、按 id 删除。
        serverDao.setSubscription(listOf("s3"), "sub1")
        assertEquals(3, serverDao.getBySubscription("sub1").size)
        serverDao.deleteByIds(listOf("s2"))
        assertEquals(listOf("s1", "s3"), serverDao.getAll().map { it.id }.sorted())

        // 删除订阅 → 外键级联删除其服务器 → 再级联删除测速结果。
        serverResultDao.upsert(ServerResultEntity(serverId = "s1", latencyMs = 10))
        subscriptionDao.deleteById("sub1")

        assertNull(subscriptionDao.getById("sub1"))
        assertTrue(serverDao.getAll().isEmpty())
        assertNull(serverResultDao.getByServerId("s1"))
    }

    @Test
    fun deleteBySubscriptionIdCascadesToResults() = runBlocking {
        subscriptionDao.upsertAll(
            listOf(
                SubscriptionEntity(id = "sub1", name = "A"),
                SubscriptionEntity(id = "sub2", name = "B"),
            ),
        )
        serverDao.upsertAll(
            listOf(
                ServerEntity(id = "s1", subscriptionId = "sub1"),
                ServerEntity(id = "s2", subscriptionId = "sub2"),
            ),
        )
        serverResultDao.upsertAll(
            listOf(
                ServerResultEntity(serverId = "s1", latencyMs = 10),
                ServerResultEntity(serverId = "s2", latencyMs = 20),
            ),
        )

        serverDao.deleteBySubscriptionId("sub1")

        assertEquals(listOf("s2"), serverDao.getAll().map { it.id })
        assertNull(serverResultDao.getByServerId("s1"))
        assertEquals(20, serverResultDao.getByServerId("s2")!!.latencyMs)
    }

    @Test
    fun deletingServerCascadesToItsResult() = runBlocking {
        serverDao.upsert(ServerEntity(id = "s1"))
        serverResultDao.upsert(ServerResultEntity(serverId = "s1", latencyMs = 42))

        serverDao.deleteByIds(listOf("s1"))

        assertTrue(serverDao.getAll().isEmpty())
        assertNull(serverResultDao.getByServerId("s1"))
    }

    @Test
    fun policiesAreOrderedByPositionAndFullyReplaced() = runBlocking {
        policyDao.upsertAll(
            listOf(
                PolicyEntity(position = 2, value = "c"),
                PolicyEntity(position = 0, value = "a"),
                PolicyEntity(position = 1, value = "b"),
            ),
        )
        assertEquals(listOf("a", "b", "c"), policyDao.getAll().map { it.value })
        assertEquals(
            listOf("a", "b", "c"),
            policyDao.observeAll().first().map { it.value },
        )

        policyDao.replaceAll(
            listOf(
                PolicyEntity(position = 0, value = "x", action = "block"),
                PolicyEntity(position = 1, value = "y"),
            ),
        )
        assertEquals(listOf("x", "y"), policyDao.getAll().map { it.value })
        assertEquals("block", policyDao.getAll().first().action)
    }

    @Test
    fun visibleGroupsAreFullyReplaced() = runBlocking {
        visibleGroupDao.replaceAll(listOf("g1", "g2"))
        assertEquals(listOf("g1", "g2"), visibleGroupDao.getAll().sorted())
        assertEquals(listOf("g1", "g2"), visibleGroupDao.observeAll().first().sorted())

        visibleGroupDao.replaceAll(listOf("g2", "g3"))
        assertEquals(listOf("g2", "g3"), visibleGroupDao.getAll().sorted())

        visibleGroupDao.deleteAll()
        assertTrue(visibleGroupDao.getAll().isEmpty())
    }

    @Test
    fun dnsProvidersAreOrderedByPositionWithJsonAddresses() = runBlocking {
        dnsProviderDao.upsertAll(
            listOf(
                DnsProviderEntity(id = "d2", position = 1, name = "B", addresses = listOf("8.8.8.8")),
                DnsProviderEntity(
                    id = "d1",
                    position = 0,
                    name = "A",
                    addresses = listOf("1.1.1.1", "1.0.0.1"),
                ),
            ),
        )

        val all = dnsProviderDao.getAll()
        assertEquals(listOf("A", "B"), all.map { it.name })
        assertEquals(listOf("1.1.1.1", "1.0.0.1"), all.first().addresses)
        assertEquals(listOf("8.8.8.8"), all[1].addresses)
        assertEquals(
            listOf("A", "B"),
            dnsProviderDao.observeAll().first().map { it.name },
        )

        dnsProviderDao.deleteById("d1")
        assertEquals(listOf("B"), dnsProviderDao.getAll().map { it.name })
    }

    @Test
    fun serverResultsAreBatchUpserted() = runBlocking {
        serverDao.upsertAll(
            listOf(
                ServerEntity(id = "s1"),
                ServerEntity(id = "s2"),
                ServerEntity(id = "s3"),
            ),
        )
        serverResultDao.upsertAll(
            listOf(
                ServerResultEntity(serverId = "s1", latencyMs = 10, speedBps = 1.0, testedAt = 100),
                ServerResultEntity(serverId = "s2", latencyMs = 20, speedBps = 2.0, testedAt = 200),
            ),
        )
        assertEquals(2, serverResultDao.getAll().size)

        serverResultDao.upsert(ServerResultEntity(serverId = "s1", latencyMs = 99))
        assertEquals(99, serverResultDao.getByServerId("s1")!!.latencyMs)

        serverResultDao.deleteByIds(listOf("s1", "s2"))
        assertTrue(serverResultDao.getAll().isEmpty())
        assertEquals(3, serverDao.getAll().size)
    }

    @Test
    fun visibleGroupsAreReadFromVisibleGroupsTable() = runBlocking {
        // 生产读取路径是 visible_groups 表；global_config.visibleGroups 是永不写入的冗余列。
        visibleGroupDao.replaceAll(listOf("sub1", "sub2"))

        assertEquals(listOf("sub1", "sub2"), visibleGroupDao.getAll().sorted())
        assertEquals(listOf("sub1", "sub2"), visibleGroupDao.observeAll().first().sorted())

        globalConfigDao.upsert(GlobalConfigEntity())
        assertTrue(globalConfigDao.get()!!.visibleGroups.isEmpty())
    }
}
