package kz.lexi.data.network

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kz.lexi.core.common.*
import kz.lexi.core.model.Language
import kz.lexi.data.network.api.dictionary.DictionaryApi
import kz.lexi.data.network.api.translation.TranslationApi
import kz.lexi.data.network.client.RetrofitFactory
import kz.lexi.data.network.configuration.Timeouts
import kz.lexi.data.network.configuration.networkJson
import kz.lexi.data.network.datasource.EnglishSource
import kz.lexi.data.network.datasource.TranslationSource
import kz.lexi.data.network.mapper.audioUri
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Test

class DictionaryTest : LocalHttpsTest() {
    private val english by lazy { EnglishSource(factory.create(origin).create(DictionaryApi::class.java), executor) }
    private val translation by lazy { source(factory) }
    private fun source(f: RetrofitFactory) =
        TranslationSource(f.create(origin).create(TranslationApi::class.java), executor)

    private suspend fun translate(q: String = "water", lang: Language = Language.ENGLISH) =
        translation.translate(q, lang, Language.KAZAKH)

    private fun reply(body: String) = server.enqueue(json(body))
    private val ok = """{"responseStatus":200,"responseData":{"translatedText":"Су"}}"""

    @Test fun dictionaryDecodesSensesAndPhonetics() = runBlocking {
        reply("""[{"word":"water","phonetics":[{"audio":""},{"text":"/w/","audio":"//api.dictionaryapi.dev/media/w.mp3"}],
          "meanings":[{"partOfSpeech":"noun","definitions":[{"definition":"liquid","example":"hot water"},{"definition":"sea"}]},
          {"partOfSpeech":"verb","definitions":[{"definition":"irrigate"}]}]}]""")
        val senses = (english.lookup("water") as AppResult.Success).value
        assertEquals(listOf("liquid", "sea", "irrigate"), senses.map { it.definition })
        assertEquals("verb", senses.last().partOfSpeech)
        assertEquals("hot water", senses.first().example)
        assertEquals("/w/", senses.first().transcription)
        assertEquals("https://api.dictionaryapi.dev/media/w.mp3", senses.first().audio.toString())
        assertEquals("/api/v2/entries/en/water", server.takeRequest().path)
        assertEquals(1, server.requestCount)
    }

    @Test fun absentFieldsStayNull() = runBlocking {
        reply("""[{"word":"water","meanings":[{"partOfSpeech":"noun"}]}]""")
        val sense = (english.lookup("water") as AppResult.Success).value.single()
        assertNull(sense.definition)
        assertNull(sense.transcription)
        assertNull(sense.audio)
    }

    @Test fun invalidAudioIsDiscarded() {
        for (url in listOf("http://api.dictionaryapi.dev/w", "//evil.example/w", "javascript:x",
            "https://user@api.dictionaryapi.dev/w", "https://api.dictionaryapi.dev:444/w", "//bad host")) {
            assertNull(audioUri(url))
        }
    }

    @Test fun noMatchIsNotHttpFailure() = runBlocking {
        for (body in listOf("[]", """[{"word":"other"}]""")) {
            reply(body)
            assertEquals(AppResult.Failure(NoResult), english.lookup("water"))
        }
    }

    @Test fun httpStatusesPreserved() = runBlocking {
        for (status in listOf(404, 429, 500)) {
            server.enqueue(MockResponse().setResponseCode(status))
            assertEquals(AppResult.Failure(classifyHttpError(status)), english.lookup("water"))
        }
    }

    @Test fun allSixLanguagePairsUseOnlyPublicParameters() = runBlocking {
        for (language in Language.studyLanguages) {
            reply(ok)
            assertEquals(AppResult.Success("Су"), translate("water", language))
            val request = server.takeRequest()
            val url = request.requestUrl!!
            assertEquals("/get", url.encodedPath)
            assertEquals(setOf("langpair", "q"), url.queryParameterNames)
            assertEquals(language.code + "|kk", url.queryParameter("langpair"))
            for (name in listOf("Authorization", "Cookie", "X-Api-Key")) assertNull(request.getHeader(name))
        }
    }

    @Test fun unicodeAndDelimitersRoundTrip() = runBlocking {
        val q = "물 + 빵 & 50% / ?#"
        reply("""{"responseStatus":"200","responseData":{"translatedText":"Су мен нан"}}""")
        assertEquals(AppResult.Success("Су мен нан"), translate(q, Language.KOREAN))
        assertEquals(q, server.takeRequest().requestUrl!!.queryParameter("q"))
    }

    @Test fun invalidInputNeverReachesTransport() = runBlocking {
        for (q in listOf("", " ", "..", "a@b.test", "Bearer abc", "물".repeat(167),
            "01234567-1234-1234-1234-123456789abc", "a\nb")) {
            assertTrue((translate(q) as AppResult.Failure).error is ValidationError)
            assertTrue((english.lookup(q) as AppResult.Failure).error is ValidationError)
        }
        assertTrue(translate("x", Language.KAZAKH) is AppResult.Failure)
        assertTrue(translation.translate("x", Language.ENGLISH, Language.FRENCH) is AppResult.Failure)
        assertEquals(0, server.requestCount)
    }

    @Test fun exactlyFiveHundredBytesAccepted() = runBlocking {
        reply(ok)
        assertEquals(AppResult.Success("Су"), translate("물".repeat(166) + "ab", Language.KOREAN))
    }

    @Test fun quotaInsideSuccessIsNotTranslation() = runBlocking {
        for (body in listOf("""{"responseStatus":200,"quotaFinished":true}""",
            """{"responseStatus":429}""", """{"responseStatus":200,"responseData":{"translatedText":"MYMEMORY WARNING: quota"}}""")) {
            reply(body)
            assertEquals(AppResult.Failure(NetworkError.RateLimited), translate())
        }
    }

    @Test fun providerErrorsOverrideText() = runBlocking {
        reply("""{"responseStatus":500,"responseData":{"translatedText":"Су"}}""")
        assertEquals(AppResult.Failure(NetworkError.Server(500)), translate())
        reply("""{"responseStatus":200,"responseDetails":"provider error"}""")
        assertEquals(AppResult.Failure(UnknownError), translate())
    }

    @Test fun emptyAndEchoAreNotTranslations() = runBlocking {
        for (body in listOf("""{"responseStatus":200}""", """{"responseStatus":200,"responseData":{"translatedText":" "}}""",
            """{"responseStatus":200,"responseData":{"translatedText":"water"}}""")) {
            reply(body)
            assertEquals(AppResult.Failure(NoResult), translate())
        }
    }

    @Test fun badPrimaryRequiresMatchingSourceSegmentAndTarget() = runBlocking {
        reply("""{"responseStatus":200,"responseData":{"translatedText":"zodiac symbol for Pices"},"matches":[
          {"source":"en","target":"kk","segment":"rain","translation":"Жаңбыр"},
          {"source":"en","target":"ru","segment":"water","translation":"Вода"},
          {"source":"de","target":"kk","segment":"water","translation":"Қате"},
          {"source":"en-US","target":"kk-KZ","segment":"Water","translation":"су"}]}""")
        assertEquals(AppResult.Success("су"), translate())
    }

    @Test fun malformedIsDifferentFromNoResult() = runBlocking {
        reply("{")
        assertEquals(invalid, translate())
        reply("{}")
        assertEquals(invalid, translate())
    }

    @Test fun timeoutIsNotNoResult() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val fast = source(RetrofitFactory(client(Timeouts(readMs = 500)), networkJson()))
        assertEquals(AppResult.Failure(NetworkError.Timeout),
            fast.translate("water", Language.ENGLISH, Language.KAZAKH))
    }

    @Test fun cancellationStopsTranslation() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val task = async(start = CoroutineStart.UNDISPATCHED) { translate() }
        assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        task.cancelAndJoin()
        assertTrue(task.isCancelled)
    }

    @Test fun bothServicesClassifyHttpFailures() = runBlocking {
        val expected = mapOf(400 to NetworkError.OtherHttp(400), 404 to NetworkError.NotFound,
            408 to NetworkError.Timeout, 429 to NetworkError.RateLimited, 500 to NetworkError.Server(500),
            502 to NetworkError.Server(502), 503 to NetworkError.Server(503), 504 to NetworkError.Server(504))
        for ((status, error) in expected) {
            server.enqueue(MockResponse().setResponseCode(status))
            assertEquals("translation $status", AppResult.Failure(error), translate())
            server.enqueue(MockResponse().setResponseCode(status))
            assertEquals("dictionary $status", AppResult.Failure(error), english.lookup("water"))
        }
        assertEquals(expected.size * 2, server.requestCount)
    }

    @Test fun everyLanguageHandlesEmptyBrokenAndRefusedReplies() = runBlocking {
        for (language in Language.studyLanguages) {
            reply("""{"responseStatus":200,"responseData":{"translatedText":""}}""")
            assertEquals(AppResult.Failure(NoResult), translate("su", language))
            reply("<html>")
            assertEquals(invalid, translate("su", language))
            server.enqueue(MockResponse().setResponseCode(503))
            assertEquals(AppResult.Failure(NetworkError.Server(503)), translate("su", language))
        }
    }

    @Test fun droppedConnectionIsReported() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        val result = english.lookup("water") as AppResult.Failure
        assertTrue("${result.error}", result.error is NetworkError)
    }
}
