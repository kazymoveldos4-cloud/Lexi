package kz.lexi.data.network

import java.io.IOException
import kz.lexi.data.network.client.*
import kz.lexi.data.network.configuration.networkJson
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test

class SupabaseTransportTest {
    private val origin = "https://${"a".repeat(20)}.supabase.co/".toHttpUrl()
    private val key = "sb_publishable_" + "x".repeat(24)
    private val json = networkJson()

    @Test fun offlineBuildNeedsNoProject() {
        assertNull(SupabaseTransport("", "", json).rest)
        assertEquals("${origin}rest/v1/", SupabaseTransport(origin.toString(), key, json).rest!!.baseUrl().toString())
    }

    @Test fun rejectsPrivilegedOrIncompleteConfiguration() {
        for (bad in listOf("", "sb_secret_" + "x".repeat(28), "header.payload.signature")) {
            assertThrows(IllegalArgumentException::class.java) { SupabaseTransport(origin.toString(), bad, json) }
        }
        assertThrows(IllegalArgumentException::class.java) { SupabaseTransport("${origin}other", key, json) }
    }

    @Test fun keyOnlyOnOwnedRestRequests() {
        val base = Request.Builder().url("${origin}rest/v1/words").build()
        assertEquals(key, base.forSupabase(origin, key).header("apikey"))
        assertNull(base.header("apikey"))
        for (bad in listOf(
            base.newBuilder().url("https://api.dictionaryapi.dev/rest/v1/words"),
            base.newBuilder().url("https://api.mymemory.translated.net/rest/v1/words"),
            base.newBuilder().url("${origin}auth/v1/"),
            base.newBuilder().url(origin.newBuilder().port(8443).build()),
            base.newBuilder().header("Host", "other.invalid"),
            base.newBuilder().header("Authorization", "unexpected"),
            base.newBuilder().delete(),
        )) assertThrows(IOException::class.java) { bad.build().forSupabase(origin, key) }
    }
}
