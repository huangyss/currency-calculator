package com.exchangerate.calculator.data

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.net.ConnectException

/**
 * 请求层：单域名请求、错误分类（网络 / 服务端 / 解析 / 未知）与失败路径的协程恢复
 */
class RatesApiRequestTest {

    private val okJson = """{"base":"USD","date":"2026-12-18","rates":{"CNY":7.1}}"""

    private fun respond(request: Request, code: Int, body: String = okJson): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("status $code")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()

    /** 用拦截器伪造响应，并记录每次实际请求的域名 */
    private fun api(block: (Request) -> Response): Pair<RatesApi, List<String>> {
        val calls = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                calls += request.url.host
                block(request)
            }
            .build()
        return RatesApi(client) to calls
    }

    private suspend fun rateError(api: RatesApi): RateException {
        val e = try {
            api.fetchUsdRates()
            null
        } catch (e: RateException) {
            e
        }
        assertNotNull(e)
        return e!!
    }

    @Test
    fun `成功响应正常解析且只请求一次`() = runBlocking {
        val (api, calls) = api { respond(it, 200) }

        val snapshot = api.fetchUsdRates()

        assertEquals("USD", snapshot.base)
        assertEquals(7.1, snapshot.rates["CNY"]!!, 1e-12)
        assertEquals(listOf("api.frankfurter.dev"), calls)
    }

    @Test
    fun `HTTP 4xx 直接失败且不重试`() = runBlocking {
        val (api, calls) = api { respond(it, 404, """{"message":"not found"}""") }

        val e = rateError(api)

        assertEquals(RateErrorKind.SERVER, e.kind)
        assertEquals("HTTP 404", e.message)
        assertEquals(listOf("api.frankfurter.dev"), calls)
    }

    @Test
    fun `HTTP 5xx 直接失败且不重试`() = runBlocking {
        val (api, calls) = api { respond(it, 502, "bad gateway") }

        val e = rateError(api)

        assertEquals(RateErrorKind.SERVER, e.kind)
        assertEquals("HTTP 502", e.message)
        assertEquals(listOf("api.frankfurter.dev"), calls)
    }

    @Test
    fun `网络错误归为网络问题且不重试`() = runBlocking {
        val (api, calls) = api { throw ConnectException("connection refused") }

        val e = rateError(api)

        assertEquals(RateErrorKind.NETWORK, e.kind)
        assertEquals(listOf("api.frankfurter.dev"), calls)
    }

    @Test
    fun `响应解析失败归为解析错误`() = runBlocking {
        val (api, calls) = api { respond(it, 200, "<html>oops</html>") }

        val e = rateError(api)

        assertEquals(RateErrorKind.PARSE, e.kind)
        assertEquals(listOf("api.frankfurter.dev"), calls)
    }

    @Test(timeout = 5_000)
    fun `未检查异常也恢复调用方而不挂起`() = runBlocking {
        val (api, calls) = api { throw IllegalStateException("boom") }

        val e = rateError(api)

        assertEquals(RateErrorKind.UNKNOWN, e.kind)
        assertEquals(listOf("api.frankfurter.dev"), calls)
    }
}
