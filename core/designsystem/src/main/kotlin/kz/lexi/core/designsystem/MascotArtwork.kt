package kz.lexi.core.designsystem

import android.content.res.Resources
import android.graphics.Matrix
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.Xml
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import org.xmlpull.v1.XmlPullParser
import kotlin.math.abs

// Home / V4 Polish exports share a 128-unit crop and six ordered paths.
internal class MascotArtwork(resources: Resources, type: MascotType) {
    private val paths = ArrayList<Path>(6)
    private val body: Brush
    private val ink = Color(0xFF17232D)
    private val stroke = Stroke(4.46667f, cap = StrokeCap.Round)

    init {
        val parser = Xml.newPullParser()
        val stops = mutableListOf<Int>()
        val matrix = Matrix()
        resources.openRawResource(type.artwork).use { stream ->
            parser.setInput(stream, "UTF-8")
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG) continue
                fun attr(key: String) = requireNotNull(parser.getAttributeValue(null, key))
                when (parser.name) {
                    "path" -> paths += PathParser().parsePathString(attr("d")).toPath()
                    "stop" -> stops += android.graphics.Color.parseColor(attr("stop-color"))
                    "radialGradient" -> {
                        val (x, y, rx, ry) = attr("gradientTransform")
                            .removePrefix("translate(").removeSuffix(")")
                            .replace(") scale(", " ").split(" ").map(String::toFloat)
                        matrix.setScale(rx, ry)
                        matrix.postTranslate(x, y)
                    }
                }
            }
        }
        check(paths.size == 6 && stops.size == 2)
        body = ShaderBrush(RadialGradient(0f, 0f, 1f, stops.first(), stops.last(),
            Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) })
    }

    fun draw(scope: DrawScope, blink: Float, gaze: Float, smile: Float) = with(scope) {
        val factor = size.minDimension / 128f
        withTransform({
            translate(center.x, center.y)
            scale(factor, factor, Offset.Zero)
            translate(-196.5f, -121f)
        }) {
            drawPath(paths[0], body)
            for (i in 1..2) {
                // The dark pupil fills the entire aperture in the neutral SVG.
                val pupil = paths[i]
                val pivot = pupil.getBounds().center
                scale(1f, (1f - blink).coerceAtLeast(.10f), pivot) {
                    translate(gaze * 1.8f, -abs(gaze)) {
                        drawPath(pupil, ink)
                        if (blink < .9f) translate(gaze * .65f) {
                            drawPath(paths[i + 2], Color.White, alpha = .65f)
                        }
                    }
                }
            }
            val mouth = paths[5]
            val joy = smile.coerceAtLeast(0f)
            val bend = 1f + .48f * joy + 2f * smile.coerceAtMost(0f)
            scale(1f + .18f * abs(smile), bend, Offset(196.5f, 144.333f)) {
                drawPath(mouth, ink, style = stroke)
            }
        }
    }
}
