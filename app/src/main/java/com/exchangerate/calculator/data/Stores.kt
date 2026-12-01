package com.exchangerate.calculator.data

/**
 * 汇率数据源接口：让 ViewModel 不直接依赖 Android 的 Context 与网络实现，
 * 单元测试可用内存假实现替换。
 */
interface RatesStore {
    suspend fun getRates(forceRefresh: Boolean = false): RateResult
}

/** 走势数据源接口，含义同上 */
interface HistoryStore {
    suspend fun getSeries(
        base: String,
        quote: String,
        range: TrendRange,
        forceRefresh: Boolean = false
    ): HistoryResult
}
