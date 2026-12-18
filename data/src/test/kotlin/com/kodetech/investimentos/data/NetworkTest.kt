package com.kodetech.investimentos.data

import com.kodetech.investimentos.data.market.AllowListInterceptor
import com.kodetech.investimentos.data.market.marketHttpClient
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NetworkTest {
    @Test fun `INV-T-06-01 other hosts are rejected and requests carry no user data`() {
        assertFailsWith<IOException> {
            marketHttpClient().newCall(Request.Builder().url("https://example.com/").build()).execute()
        }
        assertFailsWith<IOException> {
            marketHttpClient().newCall(Request.Builder().url("http://api.bcb.gov.br/").build()).execute()
        }
        // shortcut: provider requests are checked against MockWebServer once providers exist (P3); here only the client.
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("[]"))
            val client = OkHttpClient.Builder().addInterceptor(AllowListInterceptor(setOf(server.hostName), requireHttps = false)).build()
            client.newCall(Request.Builder().url(server.url("/dados/serie/bcdata.sgs.12/dados")).build()).execute().close()
            val req = server.takeRequest()
            assertEquals(null, req.getHeader("Cookie"))
            assertEquals("/dados/serie/bcdata.sgs.12/dados", req.path)
        }
    }

    @Test fun `INV-T-06-01 a redirect to another host is refused`() {
        MockWebServer().use { other ->
            MockWebServer().use { allowed ->
                other.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
                allowed.start(java.net.InetAddress.getByName("localhost"), 0)
                other.enqueue(MockResponse().setBody("reached"))
                val target = other.url("/x").newBuilder().host("127.0.0.1").build()
                allowed.enqueue(MockResponse().setResponseCode(302).addHeader("Location", target.toString()))
                val client = OkHttpClient.Builder().addNetworkInterceptor(AllowListInterceptor(setOf(allowed.hostName), requireHttps = false)).build()
                assertFailsWith<IOException> { client.newCall(Request.Builder().url(allowed.url("/f")).build()).execute().close() }
                assertEquals(0, other.requestCount)
            }
        }
    }
}
