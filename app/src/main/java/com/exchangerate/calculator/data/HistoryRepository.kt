package com.exchangerate.calculator.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** 走势查询结果：序列 + 数据来源（网络 / 缓存 / 网络失败后的兜底缓存） */
data class HistoryResult(val series: RateSeries, val source: RateSource)

/**
 * 走势仓库：按「基准币种 + 目标币种 + 区间」缓存时间序列。
 *
 * 缓存新鲜度沿用与实时汇率相同的判定（[RateFreshness]）：以欧洲央行发布时刻为界，
 * 而不是固定 TTL——同一发布周期内的数据本来就不会变；同时校验序列最后一天的日期，
 * 识别「发布时刻已过、接口尚未更新」的情况。
 *
 * 5 年区间约 1300 个点，序列的序列化与反序列化都在 IO 线程完成。
 */
class HistoryRepository(context: Context) : HistoryStore {

    private val api = RatesApi()
    private val prefs = context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)

    override suspend fun getSeries(
        base: String,
        quote: String,
        range: TrendRange,
        forceRefresh: Boolean
    ): HistoryResult = withContext(Dispatchers.IO) {
        val key = cacheKey(base, quote, range)
        if (!forceRefresh) {
            cached(key)?.let { (series, fetchedAt) ->
                if (RateFreshness.isFresh(fetchedAt, series.latest?.date)) {
                    return@withContext HistoryResult(series, RateSource.CACHE)
                }
            }
        }
        try {
            val end = RateFreshness.today()
            val series = api.fetchTimeSeries(base, quote, range.startFrom(end), end)
            save(key, series)
            HistoryResult(series, RateSource.NETWORK)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 断网时仍可查看上一次的结果，由来源标记告知界面
            cached(key)?.let { (series, _) ->
                return@withContext HistoryResult(series, RateSource.FALLBACK)
            }
            throw e
        }
    }

    private fun cached(key: String): Pair<RateSeries, Long>? {
        val body = prefs.getString(key, null) ?: return null
        val fetchedAt = prefs.getLong("${key}_at", 0L)
        return try {
            val json = JSONObject(body)
            val array = json.getJSONArray("points")
            val points = ArrayList<RatePoint>(array.length())
            for (i in 0 until array.length()) {
                val pair = array.getJSONArray(i)
                val date = LocalDate.parse(pair.getString(0))
                val rate = pair.getDouble(1)
                if (rate.isFinite() && rate > 0.0) points += RatePoint(date, rate)
            }
            RateSeries(json.optString("base"), json.optString("quote"), points) to fetchedAt
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 索引是「读出来—改—写回」的复合操作，必须串行化：
     * 两次保存交错会让后写者覆盖前者的索引项，留下永远不会被淘汰的孤儿缓存。
     */
    @Synchronized
    private fun save(key: String, series: RateSeries) {
        val points = JSONArray()
        series.points.forEach { point ->
            points.put(JSONArray().put(point.date.toString()).put(point.rate))
        }
        val body = JSONObject().apply {
            put("base", series.base)
            put("quote", series.quote)
            put("points", points)
        }

        // 组合会随用户切换不断累积，这里按写入顺序保留最近若干条，其余直接淘汰
        val index = prefs.getString(KEY_INDEX, null)
            ?.split(',')
            ?.filter { it.isNotBlank() }
            ?.toMutableList()
            ?: mutableListOf()
        index.remove(key)
        index.add(key)
        prefs.edit {
            while (index.size > MAX_ENTRIES) {
                val evicted = index.removeAt(0)
                remove(evicted)
                remove("${evicted}_at")
            }
            putString(key, body.toString())
            putLong("${key}_at", System.currentTimeMillis())
            putString(KEY_INDEX, index.joinToString(","))
        }
    }

    private fun cacheKey(base: String, quote: String, range: TrendRange): String =
        "${base}_${quote}_${range.name}"

    companion object {
        private const val CACHE_NAME = "history_cache"
        private const val KEY_INDEX = "keys"
        private const val MAX_ENTRIES = 8
    }
}
