package com.kodetech.investimentos.data.market

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/** INV-BR-06: the only hosts the app may talk to, HTTPS only. */
val ALLOWED_HOSTS = setOf("bvmf.bmfbovespa.com.br", "api.bcb.gov.br", "dados.cvm.gov.br", "api.mercadobitcoin.net")

class AllowListInterceptor(private val hosts: Set<String> = ALLOWED_HOSTS, private val requireHttps: Boolean = true) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        if (url.host !in hosts || (requireHttps && !url.isHttps)) throw IOException("Host não permitido")
        return chain.proceed(chain.request())
    }
}

fun marketHttpClient(): OkHttpClient = OkHttpClient.Builder()
    // network interceptor: runs on every hop, so a redirect to another host is refused too
    .addNetworkInterceptor(AllowListInterceptor())
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .build()
