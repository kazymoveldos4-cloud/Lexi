package kz.lexi.data.repository

import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kz.lexi.core.common.*
import kz.lexi.core.model.Language
import kz.lexi.data.network.api.dictionary.DictionaryApi
import kz.lexi.data.network.api.translation.TranslationApi
import kz.lexi.data.network.datasource.*
import kz.lexi.data.network.dto.dictionary.*
import kz.lexi.data.network.dto.translation.*
import kz.lexi.data.network.error.NetworkExecutor
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

class DictionaryRemoteSourceTest {
    private var dictionaryCalls = 0
    private var translationCalls = 0
    private var now = 0L
    private var failure: Exception? = null
    private var status = 200
    private val executor = NetworkExecutor()
    private val translator = TranslationSource(object : TranslationApi {
        override suspend fun translate(query: String, pair: String): Response<TranslationDto> {
            translationCalls++
            return Response.success(TranslationDto(JsonPrimitive(status), TextDto("Су")))
        }
    }, executor)
    private val english = EnglishSource(object : DictionaryApi {
        override suspend fun entries(word: String): Response<List<EntryDto>> {
            dictionaryCalls++
            failure?.let { throw it }
            val meanings = listOf(MeaningDto("noun", listOf(DefinitionDto("liquid", "Drink water."), DefinitionDto("sea"))))
            return Response.success(listOf(EntryDto(word, "/w/", meanings = meanings)))
        }
    }, executor)
    private val remote = DictionaryRemoteSource(translator, english) { now }

    @Test fun definitionsKeepMandatoryTranslation() = runBlocking {
        val entries = (remote.lookup(" water ", Language.ENGLISH, Language.KAZAKH) as AppResult.Success).value
        assertEquals(listOf("liquid", "sea"), entries.map { it.definition })
        assertTrue(entries.all { it.text == "water" && it.translation == "Су" && it.transcription == "/w/" })
    }

    @Test fun cachedSensesKeepExamplesAndRejectUnsupportedTargets() = runBlocking {
        repeat(2) {
            val entries = (remote.lookup("water", Language.ENGLISH, Language.KAZAKH) as AppResult.Success).value
            assertEquals(listOf("noun", "noun"), entries.map { it.partOfSpeech })
            assertEquals(listOf("Drink water.", null), entries.map { it.example })
        }
        val rejected = remote.lookup("water", Language.ENGLISH, Language.FRENCH)
        assertTrue((rejected as AppResult.Failure).error is ValidationError)
        assertEquals(1 to 1, translationCalls to dictionaryCalls)
    }

    @Test fun optionalDictionaryCanFail() = runBlocking {
        failure = UnknownHostException()
        val result = remote.lookup("water", Language.ENGLISH, Language.KAZAKH) as AppResult.Success
        assertEquals("Су", result.value.single().translation)
        assertNull(result.value.single().definition)
        assertEquals(1, dictionaryCalls)
    }

    @Test fun translationFailureWithoutDefinitionsStopsLookup() = runBlocking {
        status = 429
        failure = UnknownHostException()
        assertEquals(AppResult.Failure(NetworkError.RateLimited),
            remote.lookup("water", Language.ENGLISH, Language.KAZAKH))
        assertEquals(AppResult.Failure(NetworkError.RateLimited),
            remote.lookup("agua", Language.SPANISH, Language.KAZAKH))
        assertEquals(1, dictionaryCalls)
    }

    @Test fun definitionsSurviveTranslationFailure() = runBlocking {
        for (code in listOf(204, 429, 500)) {
            status = code
            val entries = (remote.lookup("water", Language.ENGLISH, Language.KAZAKH) as AppResult.Success).value
            assertEquals(listOf("liquid", "sea"), entries.map { it.definition })
            assertTrue(entries.all { it.translation == null && it.transcription == "/w/" })
        }
    }

    @Test fun repeatedLookupDoesNotSpendQuota() = runBlocking {
        val first = remote.lookup("water", Language.ENGLISH, Language.KAZAKH)
        assertEquals(first, remote.lookup(" water ", Language.ENGLISH, Language.KAZAKH))
        assertEquals(1 to 1, translationCalls to dictionaryCalls)
        remote.lookup("water", Language.GERMAN, Language.KAZAKH)
        assertEquals(2, translationCalls)
        now += 30 * 60_000
        remote.lookup("water", Language.ENGLISH, Language.KAZAKH)
        assertEquals(3 to 2, translationCalls to dictionaryCalls)
    }

    @Test fun onlyFailedPartIsRequestedAgain() = runBlocking {
        status = 500
        remote.lookup("water", Language.ENGLISH, Language.KAZAKH)
        status = 200
        val entries = (remote.lookup("water", Language.ENGLISH, Language.KAZAKH) as AppResult.Success).value
        assertTrue(entries.all { it.translation == "Су" && it.definition != null })
        assertEquals(2 to 1, translationCalls to dictionaryCalls)
    }

    @Test fun cacheIsBoundedAndKeepsRecentlyUsed() = runBlocking {
        suspend fun find(text: String) = remote.lookup(text, Language.GERMAN, Language.KAZAKH)
        repeat(50) { find("wort $it") }
        find("wort 0")
        assertEquals(50, translationCalls)
        find("neu")
        find("wort 0")
        assertEquals(51, translationCalls)
        find("wort 1")
        assertEquals(52, translationCalls)
    }

    @Test fun invalidQueryReachesNoService() = runBlocking {
        for (query in listOf("", "a@b.test", "x".repeat(501)))
            assertTrue((remote.lookup(query, Language.ENGLISH, Language.KAZAKH) as AppResult.Failure).error is ValidationError)
        assertTrue(remote.lookup("water", Language.ENGLISH, Language.FRENCH) is AppResult.Failure)
        assertEquals(0, dictionaryCalls)
    }

    @Test fun nonEnglishHasNoInventedDetails() = runBlocking {
        val result = remote.lookup("물", Language.KOREAN, Language.KAZAKH) as AppResult.Success
        val entry = result.value.single()
        assertEquals("Су", entry.translation)
        assertNull(entry.definition)
        assertNull(entry.transcription)
        assertNull(entry.audioUrl)
        assertEquals(0, dictionaryCalls)
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsNotPartialSuccess() {
        failure = CancellationException()
        runBlocking { remote.lookup("water", Language.ENGLISH, Language.KAZAKH) }
    }
}
