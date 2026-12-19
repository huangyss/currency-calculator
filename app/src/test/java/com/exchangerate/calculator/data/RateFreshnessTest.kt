package com.exchangerate.calculator.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * 缓存新鲜度：以欧洲央行发布时刻（工作日 16:00 欧洲时间）为界，
 * 并在发布后用数据日期交叉校验接口是否已经更新
 */
class RateFreshnessTest {

    private val berlin = ZoneId.of("Europe/Berlin")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): ZonedDateTime =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, berlin)

    /** 2026-11-23 是周一 */
    private val monday = at(2026, 11, 23, 0)

    @Test
    fun `发布时刻取当天16点`() {
        val last = RateFreshness.lastPublishInstant(at(2026, 11, 23, 17))
        assertEquals(at(2026, 11, 23, 16), last)
    }

    @Test
    fun `16点之前仍以上一个工作日的发布为准`() {
        val last = RateFreshness.lastPublishInstant(at(2026, 11, 23, 15, 59))
        assertEquals(at(2026, 11, 20, 16), last) // 上周五
    }

    @Test
    fun `周末回退到周五16点`() {
        assertEquals(at(2026, 11, 20, 16), RateFreshness.lastPublishInstant(at(2026, 11, 21, 10))) // 周六上午
        assertEquals(at(2026, 11, 20, 16), RateFreshness.lastPublishInstant(at(2026, 11, 22, 20))) // 周日晚上
    }

    @Test
    fun `周一上午周五收盘后抓的缓存仍然新鲜`() {
        val fetchedAt = at(2026, 11, 20, 17).toInstant().toEpochMilli()
        assertTrue(RateFreshness.isFresh(fetchedAt, null, at(2026, 11, 23, 10)))
    }

    @Test
    fun `周一下午16点后周五的缓存已过期`() {
        val fetchedAt = at(2026, 11, 20, 17).toInstant().toEpochMilli()
        assertFalse(RateFreshness.isFresh(fetchedAt, null, at(2026, 11, 23, 17)))
    }

    @Test
    fun `发布时刻整点视为已发布`() {
        val fetchedAt = at(2026, 11, 23, 16).toInstant().toEpochMilli()
        assertTrue(RateFreshness.isFresh(fetchedAt, null, at(2026, 11, 23, 16)))
    }

    @Test
    fun `周一零点等于上周五的发布窗口`() {
        assertEquals(at(2026, 11, 20, 16), RateFreshness.lastPublishInstant(monday))
    }

    @Test
    fun `走势端点日期统一按欧洲时区`() {
        // 北京 12-19 00:00 时柏林仍是 12-18 17:00，端点应取 12-18
        val shanghai = ZonedDateTime.of(2026, 12, 19, 0, 0, 0, 0, ZoneId.of("Asia/Shanghai"))
        assertEquals(LocalDate.parse("2026-12-18"), RateFreshness.today(shanghai))
        // 柏林当地 12-19 00:00 返回 12-19
        assertEquals(LocalDate.parse("2026-12-19"), RateFreshness.today(at(2026, 12, 19, 0)))
    }

    // ---------- 数据日期交叉校验 ----------

    @Test
    fun `发布后拿到旧数据 宽限期内先沿用`() {
        // 周一 16:05 抓到的仍是上周五的汇率：接口还没更新
        val fetchedAt = at(2026, 11, 23, 16, 5).toInstant().toEpochMilli()
        val dataDate = LocalDate.parse("2026-11-20")
        assertTrue(RateFreshness.isFresh(fetchedAt, dataDate, at(2026, 11, 23, 16, 10)))
    }

    @Test
    fun `超过宽限期数据仍落后则判定过期`() {
        val fetchedAt = at(2026, 11, 23, 16, 5).toInstant().toEpochMilli()
        val dataDate = LocalDate.parse("2026-11-20")
        assertFalse(RateFreshness.isFresh(fetchedAt, dataDate, at(2026, 11, 23, 16, 30)))
    }

    @Test
    fun `数据日期已跟上发布日则视为新鲜`() {
        val fetchedAt = at(2026, 11, 23, 16, 2).toInstant().toEpochMilli()
        assertTrue(RateFreshness.isFresh(fetchedAt, LocalDate.parse("2026-11-23"), at(2026, 11, 23, 23)))
    }

    @Test
    fun `未传数据日期时只按抓取时刻判断`() {
        val fetchedAt = at(2026, 11, 23, 16, 5).toInstant().toEpochMilli()
        assertTrue(RateFreshness.isFresh(fetchedAt, null, at(2026, 11, 23, 23)))
    }

    @Test
    fun `数据日期长期落后 跨天后仍判过期`() {
        // 节假日没有发布，缓存日期停在周五；第二天再打开应当重新请求一次
        val fetchedAt = at(2026, 11, 23, 16, 5).toInstant().toEpochMilli()
        val dataDate = LocalDate.parse("2026-11-20")
        assertFalse(RateFreshness.isFresh(fetchedAt, dataDate, at(2026, 11, 24, 9)))
    }
}
