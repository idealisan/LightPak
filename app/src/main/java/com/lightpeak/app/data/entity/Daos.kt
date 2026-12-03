package com.lightpeak.app.data.entity

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface GlobalConfigDao {
    @Query("SELECT * FROM global_config WHERE id = 1")
    fun observe(): Flow<GlobalConfigEntity?>

    @Query("SELECT * FROM global_config WHERE id = 1")
    suspend fun get(): GlobalConfigEntity?

    @Upsert
    suspend fun upsert(value: GlobalConfigEntity)

    @Update
    suspend fun update(value: GlobalConfigEntity)

    @Query("UPDATE global_config SET activeId = :activeId WHERE id = 1")
    suspend fun setActiveId(activeId: String)

    @Query("UPDATE global_config SET routeMode = :routeMode WHERE id = 1")
    suspend fun setRouteMode(routeMode: String)

    @Query("UPDATE global_config SET domainResolution = :value WHERE id = 1")
    suspend fun setDomainResolution(value: String)

    @Query("UPDATE global_config SET appWhitelist = :values WHERE id = 1")
    suspend fun setAppWhitelist(values: List<String>)

    @Query("UPDATE global_config SET appBlacklist = :values WHERE id = 1")
    suspend fun setAppBlacklist(values: List<String>)

    @Query("UPDATE global_config SET visibleGroups = :values WHERE id = 1")
    suspend fun setVisibleGroups(values: List<String>)
}

@Dao
interface SubscriptionDao {
    // Creation order: oldest first, newest last (user requirement).
    @Query("SELECT * FROM subscriptions ORDER BY createdAt ASC, name ASC")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions ORDER BY createdAt ASC, name ASC")
    suspend fun getAll(): List<SubscriptionEntity>

    @Query("SELECT * FROM subscriptions WHERE id = :id")
    suspend fun getById(id: String): SubscriptionEntity?

    @Upsert
    suspend fun upsert(value: SubscriptionEntity)

    @Upsert
    suspend fun upsertAll(values: List<SubscriptionEntity>)

    @Query("DELETE FROM subscriptions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM subscriptions WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM subscriptions")
    suspend fun deleteAll()
}

@Dao
interface ServerDao {
    @Query("SELECT * FROM servers ORDER BY name ASC")
    fun observeAll(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers ORDER BY name ASC")
    suspend fun getAll(): List<ServerEntity>

    @Query("SELECT * FROM servers WHERE id = :id")
    suspend fun getById(id: String): ServerEntity?

    // 用 IS 而非 =，才能匹配 subscriptionId 为 NULL 的未分组节点。
    @Query("SELECT * FROM servers WHERE subscriptionId IS :subscriptionId ORDER BY name ASC")
    suspend fun getBySubscription(subscriptionId: String?): List<ServerEntity>

    @Upsert
    suspend fun upsert(value: ServerEntity)

    @Upsert
    suspend fun upsertAll(values: List<ServerEntity>)

    @Query("DELETE FROM servers WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM servers WHERE subscriptionId = :subscriptionId")
    suspend fun deleteBySubscriptionId(subscriptionId: String)

    @Query("UPDATE servers SET subscriptionId = :subscriptionId WHERE id IN (:ids)")
    suspend fun setSubscription(ids: List<String>, subscriptionId: String)
}

@Dao
interface PolicyDao {
    @Query("SELECT * FROM policies ORDER BY position ASC")
    fun observeAll(): Flow<List<PolicyEntity>>

    @Query("SELECT * FROM policies ORDER BY position ASC")
    suspend fun getAll(): List<PolicyEntity>

    @Upsert
    suspend fun upsertAll(values: List<PolicyEntity>)

    @Query("DELETE FROM policies")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(values: List<PolicyEntity>) {
        deleteAll()
        upsertAll(values.sortedBy { it.position })
    }
}

@Dao
interface ServerResultDao {
    @Query("SELECT * FROM server_results")
    fun observeAll(): Flow<List<ServerResultEntity>>

    @Query("SELECT * FROM server_results")
    suspend fun getAll(): List<ServerResultEntity>

    @Query("SELECT * FROM server_results WHERE serverId = :serverId")
    suspend fun getByServerId(serverId: String): ServerResultEntity?

    @Upsert
    suspend fun upsert(value: ServerResultEntity)

    @Upsert
    suspend fun upsertAll(values: List<ServerResultEntity>)

    @Query("DELETE FROM server_results WHERE serverId IN (:serverIds)")
    suspend fun deleteByIds(serverIds: List<String>)

    @Query("DELETE FROM server_results WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: String)

    @Query("DELETE FROM server_results")
    suspend fun deleteAll()
}

@Dao
interface VisibleGroupDao {
    @Query("SELECT groupId FROM visible_groups")
    fun observeAll(): Flow<List<String>>

    @Query("SELECT groupId FROM visible_groups")
    suspend fun getAll(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(values: List<VisibleGroupEntity>)

    @Query("DELETE FROM visible_groups")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(groupIds: List<String>) {
        deleteAll()
        insertAll(groupIds.map { VisibleGroupEntity(it) })
    }
}

@Dao
interface DnsProviderDao {
    @Query("SELECT * FROM dns_providers ORDER BY position ASC")
    fun observeAll(): Flow<List<DnsProviderEntity>>

    @Query("SELECT * FROM dns_providers ORDER BY position ASC")
    suspend fun getAll(): List<DnsProviderEntity>

    @Upsert
    suspend fun upsert(value: DnsProviderEntity)

    @Upsert
    suspend fun upsertAll(values: List<DnsProviderEntity>)

    @Query("DELETE FROM dns_providers WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM dns_providers WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM dns_providers")
    suspend fun deleteAll()
}
