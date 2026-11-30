package com.exchangerate.calculator.data

import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** 走势区间：30 天 / 90 天 / 1 年 / 5 年 */
enum class TrendRange {
    MONTH,
    QUARTER,
    YEAR,
    FIVE_YEARS;

    /**
     * 区间起始日（含端点）：30 天即今天往前推 29 天；
     * 年区间按日历回退，闰年不会少算一天。
     */
    fun startFrom(end: LocalDate): LocalDate = when (this) {
        MONTH -> end.minusDays(29)
        QUARTER -> end.minusDays(89)
        YEAR -> end.minusYears(1).plusDays(1)
        FIVE_YEARS -> end.minusYears(5).plusDays(1)
    }
}

/** 单个交易日的数据点 */
data class RatePoint(val date: LocalDate, val rate: Double)

/**
 * 一段区间的汇率序列（按日期升序）
 * @param base 基准币种，1 base = rate quote
 */
data class RateSeries(
    val base: String,
    val quote: String,
    val points: List<RatePoint>
) {
    val first: RatePoint? get() = points.firstOrNull()

    val latest: RatePoint? get() = points.lastOrNull()

    /** 区间最高点；并列时取日期较晚的一个 */
    val highest: RatePoint?
        get() = points.maxWithOrNull(compareBy({ it.rate }, { it.date }))

    /** 区间最低点；并列时取日期较早的一个 */
    val lowest: RatePoint?
        get() = points.minWithOrNull(compareBy<RatePoint> { it.rate }.thenBy { it.date })

    val average: Double
        get() = if (points.isEmpty()) Double.NaN else points.sumOf { it.rate } / points.size

    /**
     * 相对区间首点的变动率（0.0123 表示 +1.23%）。
     * 数据不足两个点，或首点非正数时返回 null，避免除零与无意义的百分比。
     */
    val changeRatio: Double?
        get() {
            if (points.size < 2) return null
            val start = first?.rate ?: return null
            val end = latest?.rate ?: return null
            if (start <= 0.0) return null
            return (end - start) / start
        }

    val isEmpty: Boolean get() = points.isEmpty()
}

/**
 * Frankfurter 时间序列响应解析。
 *
 * 响应形如：
 * {"amount":1.0,"base":"USD","start_date":"2026-10-28","end_date":"2026-11-27",
 *  "rates":{"2026-11-02":{"CNY":6.6483}, ...}}
 *
 * 欧洲央行只在工作日发布，因此周末与节假日不会出现在 rates 中；
 * 个别日期若缺少目标币种，直接跳过该天而不是让整段序列失败。
 */
object RateSeriesParser {

    fun parse(body: String, quote: String): RateSeries {
        val json = JSONObject(body)
        val base = json.optString("base", "")
        val rates = json.getJSONObject("rates")

        val points = ArrayList<RatePoint>(rates.length())
        for (dateKey in rates.keys()) {
            val date = try {
                LocalDate.parse(dateKey)
            } catch (e: DateTimeParseException) {
                continue
            }
            val item = rates.optJSONObject(dateKey) ?: continue
            val rate = item.optDouble(quote, Double.NaN)
            if (!rate.isFinite() || rate <= 0.0) continue
            points += RatePoint(date, rate)
        }
        points.sortBy { it.date }
        return RateSeries(base, quote, points)
    }
}
