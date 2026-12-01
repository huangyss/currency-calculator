package com.exchangerate.calculator.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** 数据来源：决定界面要不要提示「离线缓存」 */
enum class RateSource {
    /** 本次刚从网络取回 */
    NETWORK,

    /** 磁盘缓存，且仍属于当前这批汇率（内容与网络一致） */
    CACHE,

    /** 网络失败后的兜底缓存，可能已过期 */
    FALLBACK
}

/** 仓库返回结果：快照 + 来源标记（来源由仓库判定，界面不再自己猜） */
data class RateResult(val snapshot: RateSnapshot, val source: RateSource)

/**
 * 汇率仓库：网络拉取 + 本地缓存（SharedPreferences）
 * 网络不可用时自动回退到最近一次缓存数据
 *
 * 缓存读写与 JSON 解析统一放在 IO 线程：即使是实时汇率，
 * 启动时的缓存解析也不该占用调用方（主线程）的时间。
 */
class RatesRepository(context: Context) : RatesStore {

    private val api = RatesApi()
    private val prefs = context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)

    /**
     * 获取汇率。
     * @param forceRefresh true 时跳过缓存直接请求网络
     * @return 快照与其来源；调用方据此决定是否展示「离线缓存」标识
     */
    override suspend fun getRates(forceRefresh: Boolean): RateResult = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            loadCache()?.let { cached ->
                if (RateFreshness.isFresh(cached.fetchedAt, cached.dataDate)) {
                    return@withContext RateResult(cached, RateSource.CACHE)
                }
            }
        }
        try {
            val fresh = api.fetchUsdRates()
            saveCache(fresh)
            RateResult(fresh, RateSource.NETWORK)
        } catch (e: CancellationException) {
            // 协程取消必须继续往上抛，否则会被当成网络失败而返回缓存
            throw e
        } catch (e: Exception) {
            // 网络失败时兜底返回缓存（即便已过期），由来源标记告知界面
            loadCache()?.let { return@withContext RateResult(it, RateSource.FALLBACK) }
            throw e
        }
    }

    private fun saveCache(snapshot: RateSnapshot) {
        val ratesJson = JSONObject()
        snapshot.rates.forEach { (k, v) -> ratesJson.put(k, v) }
        val body = JSONObject().apply {
            put("base", snapshot.base)
            put("date", snapshot.date)
            put("rates", ratesJson)
        }.toString()
        prefs.edit {
            putString(KEY_BODY, body)
            putLong(KEY_FETCHED_AT, snapshot.fetchedAt)
        }
    }

    private fun loadCache(): RateSnapshot? {
        val body = prefs.getString(KEY_BODY, null) ?: return null
        val fetchedAt = prefs.getLong(KEY_FETCHED_AT, 0L)
        return try {
            RatesApi.parse(body, fetchedAt)
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        private const val CACHE_NAME = "rates_cache"
        private const val KEY_BODY = "body"
        private const val KEY_FETCHED_AT = "fetched_at"
    }
}
