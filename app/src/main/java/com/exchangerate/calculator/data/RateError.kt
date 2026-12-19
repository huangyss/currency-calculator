package com.exchangerate.calculator.data

/**
 * 请求失败的类型。界面只根据类型挑选文案，不展示底层异常信息，
 * 避免把 "Unable to resolve host" 之类的技术细节漏给用户。
 */
enum class RateErrorKind {
    /** 域名解析、连接、超时等网络问题 */
    NETWORK,

    /** 服务器返回非 2xx */
    SERVER,

    /** 响应不是预期结构 */
    PARSE,

    /** 其余未归类异常 */
    UNKNOWN
}

/** 数据层统一抛出的异常，带上分类供上层映射文案 */
class RateException(
    val kind: RateErrorKind,
    message: String = "rate request failed",
    cause: Throwable? = null,
    /** 换一个端点重试是否有意义；默认不重试 */
    val retryable: Boolean = false
) : Exception(message, cause)
