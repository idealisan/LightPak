package com.lightpeak.app.data.entity

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        GlobalConfigEntity::class,
        SubscriptionEntity::class,
        ServerEntity::class,
        PolicyEntity::class,
        ServerResultEntity::class,
        VisibleGroupEntity::class,
        DnsProviderEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun globalConfigDao(): GlobalConfigDao
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun serverDao(): ServerDao
    abstract fun policyDao(): PolicyDao
    abstract fun serverResultDao(): ServerResultDao
    abstract fun visibleGroupDao(): VisibleGroupDao
    abstract fun dnsProviderDao(): DnsProviderDao
}
