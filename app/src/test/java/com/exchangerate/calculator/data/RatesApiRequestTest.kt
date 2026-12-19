package com.exchangerate.calculator.data

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * 请求层：重试边界（只对网络错误与 HTTP 5xx 换域名）与失败路径的协程恢复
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

    @Test
    fun `成功响应正常解析且只请求一次`() = runBlocking {
        val (api, calls) = api { respond(it, 200) }

        val snapshot = api.fetchUsdRates()

        assertEquals("USD", snapshot.base)
        assertEquals(7.1, snapshot.rates["CNY"]!!, 1e-12)
        assertEquals(listOf("api.frankfurter.dev"), calls)
    }

    @Test
    fun `HTTP 4xx 直接失败不切换域名`() = runBlocking {
        val (api, calls) = api { respond(it, 404, """{"message":"not found"}""") }

        val e = try {
            api.fetchUsdRates()
            null
        } catch (e: RateException) {
            e
        }

        assertNotNull(e)
        assertEquals(RateErrorKind.SERVER, e!!.kind)
        assertFalse(e.retryable)
        assertEquals(listOf("api.frankfurter.dev"), calls)
    }

    @Test
    fun `HTTP 5xx 会切换域名重试`() = runBlocking {
        val (api, calls) = api { respond(it, 502, "bad gateway") }

        val e = try {
            api.fetchUsdRates()
            null
        } catch (e: RateException) {
            e
        }

        assertNotNull(e)
        assertEquals(RateErrorKind.SERVER, e!!.kind)
        assertEquals("all hosts failed", e.message)
        assertEquals(listOf("api.frankfurter.dev", "api.frankfurter.app"), calls)
    }

    @Test
    fun `网络错误切换下一个域名并成功`() = runBlocking {
        val (api, calls) = api { request ->
            if (request.url.host == "api.frankfurter.dev") throw IOException("connection reset")
            respond(request, 200)
        }

        val snapshot = api.fetchUsdRates()

        assertEquals("USD", snapshot.base)
        assertEquals(listOf("api.frankfurter.dev", "api.frankfurter.app"), calls)
    }

    @Test
    fun `响应解析失败不切换域名`() = runBlocking {
        val (api, calls) = api { respond(it, 200, "<html>oops</html>") }

        val e = try {
            api.fetchUsdRates()
            null
        } catch (e: RateException) {
            e
        }

        assertNotNull(e)
        assertEquals(RateErrorKind.PARSE, e!!.kind)
        assertEquals(listOf("api.frankfurter.dev"), calls)
    }

    @Test(timeout = 5_000)
    fun `未检查异常也恢复调用方而不挂起`() = runBlocking {
        val (api, calls) = api { throw IllegalStateException("boom") }

        val e = try {
            api.fetchUsdRates()
            null
        } catch (e: RateException) {
            e
        }

        assertNotNull(e)
        assertEquals(RateErrorKind.UNKNOWN, e!!.kind)
        assertTrue(calls.size == 1)
    }
}
