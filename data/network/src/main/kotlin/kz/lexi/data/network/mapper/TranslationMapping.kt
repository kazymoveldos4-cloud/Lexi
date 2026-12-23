package kz.lexi.data.network.mapper

import kotlinx.serialization.json.intOrNull
import kz.lexi.core.common.*
import kz.lexi.core.model.Language
import kz.lexi.data.network.dto.translation.TranslationDto

// A script check catches obvious provider errors, not semantic mistranslations.
private fun String?.candidate(query: String): String? = this?.trim()?.takeIf { text ->
    !text.equals(query, ignoreCase = true) && text.any { it in 'А'..'я' || it in "ЁёӘәҒғҚқҢңӨөҰұҮүҺһІі" } &&
        text.none { it.isLetter() && it !in 'А'..'я' && it !in "ЁёӘәҒғҚқҢңӨөҰұҮүҺһІі" }
}

internal fun TranslationDto.result(query: String, source: Language): AppResult<String> {
    val status = responseStatus.intOrNull
    val details = responseDetails.orEmpty()
    val text = responseData?.translatedText
    if (quotaFinished || status == 429 || details.contains("quota", true) ||
        text.orEmpty().startsWith("MYMEMORY WARNING:", true)
    ) return AppResult.Failure(NetworkError.RateLimited)
    if (status == 204) return AppResult.Failure(NoResult)
    if (status != 200) return AppResult.Failure(classifyHttpError(status ?: 0))
    if (details.isNotBlank()) return AppResult.Failure(UnknownError)
    val best = text.candidate(query) ?: matches.orEmpty().firstNotNullOfOrNull {
        if (it.segment?.trim().equals(query, true) &&
            it.source?.substringBefore('-').equals(source.code, true) &&
            it.target?.substringBefore('-').equals("kk", true)
        ) it.translation.candidate(query) else null
    }
    return best?.let { AppResult.Success(it) } ?: AppResult.Failure(NoResult)
}
