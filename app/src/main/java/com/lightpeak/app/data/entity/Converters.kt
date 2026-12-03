package com.lightpeak.app.data.entity

import androidx.room.TypeConverter
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.logging.Logger

/**
 * List<String> 以 JSON 数组存入单列：DNS 地址、app 白/黑名单、可见分组。
 * 这些数组不作为查询条件，TypeConverter 足够，无需额外从表。
 */
class Converters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun stringListToString(value: List<String>): String = json.encodeToString(value)

    @TypeConverter
    fun stringToStringList(value: String): List<String> {
        // 空串是正常落库值（DAO 从未写过 null），不当作损坏数据。
        if (value.isEmpty()) return emptyList()
        return try {
            val decoded = json.decodeFromString<List<String>?>(value)
            decoded ?: emptyList()
        } catch (e: Exception) {
            LOG.warning("非法 JSON 列表列，回退为空列表：$value，原因：${e.message}")
            emptyList()
        }
    }

    companion object {
        private val LOG: Logger = Logger.getLogger(Converters::class.java.name)
    }
}
