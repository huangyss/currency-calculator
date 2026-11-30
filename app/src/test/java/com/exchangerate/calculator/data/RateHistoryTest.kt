package com.exchangerate.calculator.data

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 时间序列解析与区间统计：
 * 欧洲央行只在工作日发布数据，解析必须容忍缺失日期、缺失币种与非法键。
 */
class RateHistoryTest {

    private val body = """
        {"amount":1.0,"base":"USD","start_date":"2026-11-02","end_date":"2026-11-20",
         "rates":{
           "2026-11-02":{"CNY":6.6483},
           "2026-11-03":{"CNY":6.6723},
           "2026-11-20":{"CNY":6.6777}
         }}
    """.trimIndent()

    private fun series(vararg pairs: Pair<String, Double>): RateSeries {
        val points = pairs.map { (date, rate) -> RatePoint(LocalDate.parse(date), rate) }
            .sortedBy { it.date }
        return RateSeries("USD", "CNY", points)
    }

    // ---------- 解析 ----------

    @Test
    fun `解析出升序排列的数据点`() {
        val result = RateSeriesParser.parse(body, "CNY")
        assertEquals("USD", result.base)
        assertEquals("CNY", result.quote)
        assertEquals(3, result.points.size)
        assertEquals(LocalDate.parse("2026-11-02"), result.points.first().date)
        assertEquals(LocalDate.parse("2026-11-20"), result.points.last().date)
        assertEquals(6.6777, result.points.last().rate, 1e-9)
    }

    @Test
    fun `日期乱序时按时间重排`() {
        val shuffled = """
            {"base":"USD","rates":{
              "2026-11-20":{"CNY":6.6777},
              "2026-11-02":{"CNY":6.6483},
              "2026-11-10":{"CNY":6.6703}
            }}
        """.trimIndent()
        val result = RateSeriesParser.parse(shuffled, "CNY")
        assertEquals(
            listOf("2026-11-02", "2026-11-10", "2026-11-20"),
            result.points.map { it.date.toString() }
        )
    }

    @Test
    fun `缺少目标币种的日期被跳过`() {
        val mixed = """
            {"base":"USD","rates":{
              "2026-11-02":{"CNY":6.6483},
              "2026-11-03":{"JPY":154.2}
            }}
        """.trimIndent()
        val result = RateSeriesParser.parse(mixed, "CNY")
        assertEquals(1, result.points.size)
        assertEquals(LocalDate.parse("2026-11-02"), result.points.first().date)
    }

    @Test
    fun `非法日期键被跳过而不是整体失败`() {
        val dirty = """
            {"base":"USD","rates":{
              "2026-11-02":{"CNY":6.6483},
              "not-a-date":{"CNY":6.60},
              "2026-13-40":{"CNY":6.61}
            }}
        """.trimIndent()
        val result = RateSeriesParser.parse(dirty, "CNY")
        assertEquals(1, result.points.size)
    }

    @Test
    fun `非正的汇率被忽略`() {
        val zero = """
            {"base":"USD","rates":{
              "2026-11-02":{"CNY":0},
              "2026-11-03":{"CNY":-1.0},
              "2026-11-04":{"CNY":6.66}
            }}
        """.trimIndent()
        val result = RateSeriesParser.parse(zero, "CNY")
        assertEquals(1, result.points.size)
        assertEquals(6.66, result.points.first().rate, 1e-9)
    }

    @Test(expected = JSONException::class)
    fun `缺少rates字段抛出JSON异常`() {
        RateSeriesParser.parse("""{"base":"USD"}""", "CNY")
    }

    // ---------- 统计 ----------

    @Test
    fun `最高最低与均值`() {
        val s = series(
            "2026-11-02" to 6.6483,
            "2026-11-10" to 6.6777,
            "2026-11-20" to 6.6600
        )
        assertEquals(6.6777, s.highest!!.rate, 1e-9)
        assertEquals("2026-11-10", s.highest!!.date.toString())
        assertEquals(6.6483, s.lowest!!.rate, 1e-9)
        assertEquals((6.6483 + 6.6777 + 6.66) / 3, s.average, 1e-9)
    }

    @Test
    fun `最高值并列时取较晚的日期`() {
        val s = series(
            "2026-11-02" to 6.70,
            "2026-11-10" to 6.70,
            "2026-11-20" to 6.65
        )
        assertEquals("2026-11-10", s.highest!!.date.toString())
    }

    @Test
    fun `最低值并列时取较早的日期`() {
        val s = series(
            "2026-11-02" to 6.65,
            "2026-11-10" to 6.65,
            "2026-11-20" to 6.70
        )
        assertEquals("2026-11-02", s.lowest!!.date.toString())
    }

    @Test
    fun `区间变动率相对首个交易日`() {
        val s = series(
            "2026-11-02" to 6.50,
            "2026-11-20" to 6.695
        )
        assertEquals(0.03, s.changeRatio!!, 1e-9)
    }

    @Test
    fun `低于首个交易日时为负值`() {
        val s = series(
            "2026-11-02" to 7.00,
            "2026-11-20" to 6.65
        )
        assertEquals(-0.05, s.changeRatio!!, 1e-9)
    }

    @Test
    fun `单点序列没有变动率`() {
        assertNull(series("2026-11-02" to 6.65).changeRatio)
    }

    @Test
    fun `首点为零时不计算变动率`() {
        val s = RateSeries(
            "USD", "CNY",
            listOf(RatePoint(LocalDate.parse("2026-11-02"), 0.0), RatePoint(LocalDate.parse("2026-11-03"), 6.6))
        )
        assertNull(s.changeRatio)
    }

    @Test
    fun `空序列的统计值安全降级`() {
        val empty = RateSeries("USD", "CNY", emptyList())
        assertTrue(empty.isEmpty)
        assertNull(empty.highest)
        assertNull(empty.lowest)
        assertNull(empty.latest)
        assertTrue(empty.average.isNaN())
    }

    // ---------- 区间 ----------

    @Test
    fun `三十天区间含今天共三十天`() {
        val end = LocalDate.parse("2026-11-30")
        assertEquals(LocalDate.parse("2026-11-01"), TrendRange.MONTH.startFrom(end))
    }

    @Test
    fun `一年区间回退三百六十四天`() {
        val end = LocalDate.parse("2026-11-30")
        assertEquals(LocalDate.parse("2025-12-01"), TrendRange.YEAR.startFrom(end))
    }

    @Test
    fun `五年区间按日历回退`() {
        val end = LocalDate.parse("2026-11-30")
        assertEquals(LocalDate.parse("2021-12-01"), TrendRange.FIVE_YEARS.startFrom(end))
    }

    @Test
    fun `五年区间跨闰年也不偏移`() {
        // 2024-02-29 为闰日，按日历回退应落在 2019-03-01
        val end = LocalDate.parse("2024-02-29")
        assertEquals(LocalDate.parse("2019-03-01"), TrendRange.FIVE_YEARS.startFrom(end))
    }
}
