package kz.lexi.data.network.mapper

import java.net.URI
import java.net.URISyntaxException
import kz.lexi.data.network.dto.dictionary.EntryDto

data class WordSense(
    val word: String,
    val transcription: String?,
    val audio: URI?,
    val partOfSpeech: String?,
    val definition: String?,
    val example: String?,
)

private fun String?.clean() = this?.trim()?.takeIf { it.isNotEmpty() }

internal fun audioUri(raw: String?): URI? {
    val value = raw.clean() ?: return null
    val uri = try {
        URI(if (value.startsWith("//")) "https:$value" else value)
    } catch (_: URISyntaxException) {
        return null
    }
    return uri.takeIf {
        it.scheme.equals("https", true) && it.host.equals("api.dictionaryapi.dev", true) &&
            it.userInfo == null && it.port in setOf(-1, 443) && it.fragment == null &&
            it.query == null && it.path.length > 1
    }
}

internal fun EntryDto.senses(): List<WordSense> {
    val sounds = phonetics.orEmpty()
    val text = phonetic.clean() ?: sounds.firstNotNullOfOrNull { it.text.clean() }
    val audio = sounds.firstNotNullOfOrNull { audioUri(it.audio) }
    val base = WordSense(word.trim(), text, audio, null, null, null)
    return meanings.orEmpty().flatMap { meaning ->
        val sense = base.copy(partOfSpeech = meaning.partOfSpeech.clean())
        meaning.definitions.orEmpty().map {
            sense.copy(definition = it.definition.clean(), example = it.example.clean())
        }.ifEmpty { listOf(sense) }
    }.ifEmpty { listOf(base) }
}
