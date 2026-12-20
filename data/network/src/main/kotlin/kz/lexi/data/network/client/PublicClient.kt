package kz.lexi.data.network.client

import java.util.concurrent.TimeUnit.MILLISECONDS
import kz.lexi.data.network.configuration.Timeouts
import kz.lexi.data.network.interceptor.PublicPolicy
import okhttp3.OkHttpClient

fun publicClient(timeouts: Timeouts = Timeouts()): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(timeouts.connectMs.toLong(), MILLISECONDS)
    .readTimeout(timeouts.readMs.toLong(), MILLISECONDS)
    .writeTimeout(timeouts.writeMs.toLong(), MILLISECONDS)
    .callTimeout(timeouts.callMs.toLong(), MILLISECONDS)
    .followRedirects(false)
    .followSslRedirects(false)
    .retryOnConnectionFailure(false)
    .addInterceptor(PublicPolicy)
    .build()
