package com.exchangerate.calculator.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * 缓存新鲜度判定。
 *
 * 汇率数据是欧洲央行参考汇率，每个工作日约 16:00（CET/CEST）发布一次，
 * 一天之内不会变化。因此用「挂钟 TTL」判断新旧没有意义——30 分钟前抓的数据
 * 和刚抓的数据在内容上完全一样。这里改为以**最近一次发布时刻**为界：
 * 抓取时间晚于该时刻，说明缓存已经是当前这批汇率，无需重新请求；
 * 早于该时刻，说明央行已发布新数据，应当刷新。
 *
 * 发布时刻只是「应该有新数据」的时间点，接口本身可能滞后几分钟。
 * 因此还要交叉校验**数据自身的日期**：抓取时间在发布之后、但数据日期仍是
 * 上一交易日的，说明拿到的是发布前的旧值。这类缓存在宽限期（[GRACE_MINUTES]）
 * 内先沿用，避免刚过 16:00 就反复请求；超过宽限期仍然落后，则判定过期并重新拉取。
 *
 * 说明：本实现只跳过周末，不含欧洲央行节假日日历。节假日会多一次网络请求，
 * 返回的数据仍与缓存同日期，属于可接受的代价。
 */
object RateFreshness {

    private val ECB_ZONE: ZoneId = ZoneId.of("Europe/Berlin")

    /** 欧洲央行发布参考汇率的时间点（当地时间 16:00） */
    private const val PUBLISH_HOUR = 16

    /** 发布后接口更新的宽限期：这段时间内不因数据日期落后而重复请求 */
    private const val GRACE_MINUTES = 20L

    /**
     * 当前日期，统一按欧洲央行所在时区（Europe/Berlin）计算。
     * 走势查询的区间端点也应用它，避免与 [isFresh] 的发布时刻判定口径不一致。
     */
    fun today(now: ZonedDateTime = ZonedDateTime.now(ECB_ZONE)): LocalDate =
        now.withZoneSameInstant(ECB_ZONE).toLocalDate()

    /**
     * 最近一次已经发生的发布时刻。
     * 例：周一 10:00 → 上周五 16:00；周一 17:00 → 本周一 16:00；周六任意时刻 → 周五 16:00。
     */
    fun lastPublishInstant(now: ZonedDateTime = ZonedDateTime.now(ECB_ZONE)): ZonedDateTime {
        var candidate = now
            .withHour(PUBLISH_HOUR)
            .withMinute(0)
            .withSecond(0)
            .withNano(0)
        if (now.isBefore(candidate)) {
            candidate = candidate.minusDays(1)
        }
        while (candidate.dayOfWeek == DayOfWeek.SATURDAY || candidate.dayOfWeek == DayOfWeek.SUNDAY) {
            candidate = candidate.minusDays(1)
        }
        return candidate
    }

    /**
     * 抓取时刻是否仍属于当前这批汇率。
     * @param dataDate 快照/序列自带的数据日期；传入时用于识别「接口尚未更新」的旧数据，
     *   为 null 时退化为只看抓取时刻
     */
    fun isFresh(
        fetchedAt: Long,
        dataDate: LocalDate? = null,
        now: ZonedDateTime = ZonedDateTime.now(ECB_ZONE)
    ): Boolean {
        val publish = lastPublishInstant(now)
        if (fetchedAt < publish.toInstant().toEpochMilli()) return false
        if (dataDate == null || !dataDate.isBefore(publish.toLocalDate())) return true
        // 数据日期仍早于最近发布日：接口可能还没更新，宽限期内先沿用缓存
        return now.isBefore(publish.plusMinutes(GRACE_MINUTES))
    }
}
