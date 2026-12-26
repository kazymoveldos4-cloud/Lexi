package kz.lexi.app.navigation

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.LinkedBlockingQueue
import org.junit.Assert.*
import org.junit.Test

class OfflineVoiceTest {
    @Test fun probeLocalVoices() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val init = CountDownLatch(1)
        var initialized = false
        val engine = TextToSpeech(target) { initialized = it == TextToSpeech.SUCCESS; init.countDown() }
        val events = LinkedBlockingQueue<Pair<String,Boolean>>()
        val report = mutableListOf<String>()
        try {
            assertTrue(init.await(20,TimeUnit.SECONDS))
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) = Unit
                override fun onDone(id: String) { events.offer(id to true) }
                @Deprecated("Android callback")
                override fun onError(id: String) { events.offer(id to false) }
            })
            for ((lang,word) in mapOf("en" to "house","es" to "casa","de" to "Haus","fr" to "maison","tr" to "ev","ko" to "집")) {
                val voice = if(initialized) engine.voices.orEmpty().filter { it.locale.language == lang &&
                    !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty() }.maxByOrNull { it.quality } else null
                val file = File.createTempFile("voice-", ".wav",target.cacheDir)
                try {
                    val result = when {
                        voice == null -> "unavailable"
                        engine.setVoice(voice) != TextToSpeech.SUCCESS -> "unavailable"
                        engine.synthesizeToFile(word,null,file,lang) != TextToSpeech.SUCCESS -> "error"
                        events.poll(10,TimeUnit.SECONDS) == (lang to true) && file.length() > 44 -> "synthesized"
                        else -> "error"
                    }
                    report += lang+" "+result
                } finally { file.delete() }
            }
            InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let {
                File(it,"exercise-voices.txt").writeText(report.joinToString("\n"))
            }
            assertEquals(6,report.size)
        } finally { engine.stop(); engine.shutdown() }
    }
}
