package kz.lexi.data.network.datasource

import kz.lexi.core.common.*
import kz.lexi.core.model.Language
import kz.lexi.data.network.api.dictionary.DictionaryApi
import kz.lexi.data.network.api.translation.TranslationApi
import kz.lexi.data.network.error.NetworkExecutor
import kz.lexi.data.network.mapper.*

private val privateInput = Regex(
    """(?i)@|https?://|[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}|(?:bearer\s|(?:token|password|api[_-]?key)\s*[:=])|(?:\d[\s()+-]*){7}""",
)

private fun validate(query: String): AppResult.Failure? {
    val reason = when {
        query.isBlank() -> ValidationError.Reason.REQUIRED
        query.length > 500 || query.toByteArray().size > 500 -> ValidationError.Reason.OUT_OF_RANGE
        query == "." || query == ".." || query.none(Char::isLetter) ||
            query.any(Char::isISOControl) || privateInput.containsMatchIn(query) -> ValidationError.Reason.INVALID_FORMAT
        else -> return null
    }
    return AppResult.Failure(ValidationError("query", reason))
}

class TranslationSource(private val api: TranslationApi, private val executor: NetworkExecutor) {
    suspend fun translate(raw: String, source: Language, target: Language): AppResult<String> {
        if (source !in Language.studyLanguages || target != Language.KAZAKH) {
            return AppResult.Failure(ValidationError("language", ValidationError.Reason.INVALID_FORMAT))
        }
        val query = raw.trim()
        validate(query)?.let { return it }
        return when (val reply = executor.execute { api.translate(query, "${source.code}|${target.code}") }) {
            is AppResult.Failure -> reply
            is AppResult.Success -> reply.value.result(query, source)
        }
    }
}

class EnglishSource(private val api: DictionaryApi, private val executor: NetworkExecutor) {
    suspend fun lookup(raw: String): AppResult<List<WordSense>> {
        val query = raw.trim()
        validate(query)?.let { return it }
        return when (val reply = executor.execute { api.entries(query) }) {
            is AppResult.Failure -> reply
            is AppResult.Success -> {
                val senses = reply.value.filter { it.word.trim().equals(query, true) }
                    .flatMap { it.senses() }.distinct()
                if (senses.isEmpty()) AppResult.Failure(NoResult) else AppResult.Success(senses)
            }
        }
    }
}
