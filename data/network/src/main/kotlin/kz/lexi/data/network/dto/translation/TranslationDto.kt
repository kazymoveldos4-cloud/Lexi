package kz.lexi.data.network.dto.translation

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class TranslationDto(
    val responseStatus: JsonPrimitive,
    val responseData: TextDto? = null,
    val quotaFinished: Boolean = false,
    val responseDetails: String? = null,
    val matches: List<MatchDto>? = null,
)

@Serializable
data class TextDto(val translatedText: String? = null)

@Serializable
data class MatchDto(
    val segment: String? = null,
    val source: String? = null,
    val target: String? = null,
    val translation: String? = null,
)
