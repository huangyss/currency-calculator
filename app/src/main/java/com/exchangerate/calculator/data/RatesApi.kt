package com.exchangerate.calculator.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 一次汇率快照：以 base 为基准（默认 USD），rates[code] 表示 1 base = rates[code] code
 */
data class RateSnapshot(
    val base: String,
    val date: String,
    val rates: Map<String, Double>,
    val fetchedAt: Long = System.currentTimeMillis()
) {
    /** 数据日期；接口返回空串或非法格式时为 null */
    val dataDate: LocalDate?
        get() = runCatching { LocalDate.parse(date) }.getOrNull()

    /** from -> to 的汇率：1 from = ? to */
    fun rateBetween(from: String, to: String): Double? {
        val rFrom = rates[from] ?: return null
        val rTo = rates[to] ?: return null
        // 两侧都必须为正：除数为 0 会得到 Infinity，被除数异常值会得出负汇率
        if (rFrom <= 0.0 || rTo <= 0.0) return null
        return rTo / rFrom
    }
}

/**
 * 全 App 共用一个 OkHttpClient：连接池与线程池复用，
 * 避免实时汇率和走势各建一套连接池。
 */
internal object SharedHttp {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}

/**
 * 汇率 API：Frankfurter（欧洲央行每日参考汇率，免费无需密钥）
 *
 * 两个域名属于同一服务的新旧地址（旧域名 301 跳转到新域名），
 * 这里依次尝试只是为了避免单一入口故障，不构成互为备份的两套数据源。
 */
class RatesApi(
    private val client: OkHttpClient = SharedHttp.client
) {

    private val hosts = listOf(
        "https://api.frankfurter.dev",
        "https://api.frankfurter.app"
    )

    suspend fun fetchUsdRates(): RateSnapshot = request("/v1/latest?base=USD") { body ->
        parse(body)
    }

    /**
     * 拉取区间走势（欧洲央行只发布工作日数据，区间内的周末与节假日不会返回）
     * @param start 起始日（含）
     * @param end 结束日（含）
     */
    suspend fun fetchTimeSeries(
        base: String,
        quote: String,
        start: LocalDate,
        end: LocalDate
    ): RateSeries = request("/v1/$start..$end?base=$base&symbols=$quote") { body ->
        RateSeriesParser.parse(body, quote)
    }

    /**
     * 依次尝试两个域名：
     * - 仅网络错误（execute 抛 IOException）与 HTTP 5xx 换域名重试；
     * - HTTP 4xx、响应解析失败等换域名结果相同，直接抛出；
     * - 协程取消时真正中断连接，取消异常照常透传。
     */
    private suspend fun <T> request(path: String, parseBody: (String) -> T): T = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        for (host in hosts) {
            val call = client.newCall(
                Request.Builder()
                    .url(host + path)
                    .header("Accept", "application/json")
                    .build()
            )
            try {
                call.await().use { resp ->
                    if (!resp.isSuccessful) {
                        throw RateException(
                            RateErrorKind.SERVER,
                            "HTTP ${resp.code}",
                            retryable = resp.code >= 500
                        )
                    }
                    val body = resp.body?.string()
                        ?: throw RateException(RateErrorKind.PARSE, "empty body")
                    return@withContext parseBody(body)
                }
            } catch (e: CancellationException) {
                // 协程取消不应被当成"换个端点再试一次"的理由
                throw e
            } catch (e: RateException) {
                if (!e.retryable) throw e
                lastError = e
            } catch (e: IOException) {
                // 域名解析、连接重置、超时等网络层失败，换另一个域名还有机会
                lastError = e
            } catch (e: Exception) {
                // 解析失败等其它异常与域名无关，重试没有意义
                throw RateException(kindOf(e), e.message ?: "request failed", e)
            }
        }
        val last = lastError
        val kind = when (last) {
            is RateException -> last.kind
            is IOException -> kindOf(last)
            else -> RateErrorKind.UNKNOWN
        }
        throw RateException(kind, "all hosts failed", last)
    }

    /** 把阻塞的 execute() 包成可取消的挂起调用 */
    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        try {
            val response = execute()
            // 取消发生在响应返回途中：别把连接泄漏掉
            if (cont.isActive) cont.resume(response) else response.close()
        } catch (e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        } catch (e: Throwable) {
            // execute() 的未检查异常同样要恢复 continuation，不能依赖同步抛出
            if (cont.isActive) cont.resumeWithException(e) else throw e
        }
    }

    private fun kindOf(e: Throwable): RateErrorKind = when (e) {
        is UnknownHostException,
        is ConnectException,
        is SocketTimeoutException,
        is NoRouteToHostException,
        is SocketException,
        is SSLException -> RateErrorKind.NETWORK

        is JSONException -> RateErrorKind.PARSE

        else -> RateErrorKind.UNKNOWN
    }

    companion object {
        fun parse(body: String, fetchedAt: Long = System.currentTimeMillis()): RateSnapshot {
            val json = JSONObject(body)
            val base = json.optString("base", "USD")
            val date = json.optString("date", "")
            val ratesJson = json.getJSONObject("rates")
            val rates = HashMap<String, Double>(ratesJson.length() + 1)
            rates[base] = 1.0
            for (key in ratesJson.keys()) {
                // 单个币种为 null 或非数值时跳过：一个坏值不该让其余 29 个币种一起作废
                val value = ratesJson.optDouble(key, Double.NaN)
                if (!value.isFinite() || value <= 0.0) continue
                rates[key] = value
            }
            // 只剩基准自身等于没有任何可用汇率：按解析失败处理，避免界面展示一张空表
            if (rates.size < 2) throw RateException(RateErrorKind.PARSE, "no valid rates in response")
            return RateSnapshot(base, date, rates, fetchedAt)
        }
    }
}
