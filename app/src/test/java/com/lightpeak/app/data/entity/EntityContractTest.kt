package com.lightpeak.app.data.entity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Entity 默认值与字段完整性契约：Repository 组装 AppConfig 时依赖这些默认值。
 * 纯 JVM 测试，不依赖 Android / Room。
 */
class EntityContractTest {
    @Test
    fun globalConfigIsSingleRowWithExpectedDefaults() {
        val entity = GlobalConfigEntity()

        assertEquals(1, entity.id)
        assertEquals("10808", entity.listenPort)
        assertEquals("info", entity.logLevel)
        assertEquals("manual", entity.proxyMode)
        assertEquals("system", entity.dnsPreset)
        assertEquals("asis", entity.domainStrategy)
        assertEquals(1500.0, entity.tunMtu, 0.0)
        assertTrue(entity.tunEnabled)
        assertTrue(entity.softRender)
    }

    @Test
    fun appLevelFieldsLiveOnGlobalRow() {
        val entity = GlobalConfigEntity()

        assertEquals("", entity.activeId)
        assertEquals("dest-whitelist", entity.routeMode)
        assertEquals("none", entity.domainResolution)
        assertTrue(entity.appWhitelist.isEmpty())
        assertTrue(entity.appBlacklist.isEmpty())
        assertTrue(entity.visibleGroups.isEmpty())
    }

    @Test
    fun serverDefaultsToUngrouped() {
        val entity = ServerEntity(id = "s1", name = "直连", protocol = "freedom")

        assertNull(entity.subscriptionId)
        assertEquals("vless", ServerEntity(id = "s2").protocol)
        assertEquals("443", entity.port)
    }

    @Test
    fun orderedEntitiesCarryPosition() {
        assertEquals(0, PolicyEntity(position = 0).position)
        assertEquals("domain", PolicyEntity().type)
        assertEquals("direct", PolicyEntity().action)

        assertEquals(0, DnsProviderEntity(id = "d1", position = 0).position)
        assertEquals("normal", DnsProviderEntity(id = "d1").type)
    }

    @Test
    fun serverResultIsKeyedByServerId() {
        val entity = ServerResultEntity(serverId = "s1", latencyMs = 12)

        assertEquals("s1", entity.serverId)
        assertEquals(0.0, entity.speedBps, 0.0)
        assertEquals(0L, entity.testedAt)
    }
}
