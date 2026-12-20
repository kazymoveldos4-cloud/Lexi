package kz.lexi.data.network.configuration

import kotlinx.serialization.json.Json

data class Timeouts(
    val connectMs: Int = 10_000,
    val readMs: Int = 15_000,
    val writeMs: Int = 15_000,
    val callMs: Int = 25_000,
) {
    init { require(minOf(connectMs, readMs, writeMs, callMs) > 0) }
}

fun networkJson() = Json {
    ignoreUnknownKeys = true
    isLenient = false
    coerceInputValues = false
    explicitNulls = true
}
