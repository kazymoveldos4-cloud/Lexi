package kz.lexi.data.network.dto.dictionary

import kotlinx.serialization.Serializable

@Serializable
data class EntryDto(
    val word: String,
    val phonetic: String? = null,
    val phonetics: List<PhoneticDto>? = null,
    val meanings: List<MeaningDto>? = null,
)

@Serializable
data class PhoneticDto(val text: String? = null, val audio: String? = null)

@Serializable
data class MeaningDto(val partOfSpeech: String? = null, val definitions: List<DefinitionDto>? = null)

@Serializable
data class DefinitionDto(val definition: String? = null, val example: String? = null)
