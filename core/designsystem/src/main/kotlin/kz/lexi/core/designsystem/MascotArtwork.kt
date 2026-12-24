package kz.lexi.core.designsystem

import android.content.res.Resources
import android.util.Xml
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import org.xmlpull.v1.XmlPullParser

// Only the five bundled Figma exports use this fixed layer contract.
internal class MascotArtwork(resources: Resources, type: MascotType) {
    private val parts = mutableMapOf<String, Path>()
    private val paints = mutableMapOf<String, Color>()
    private val body: Brush
    private val halo: Brush
    private val width: Float
    private val stroke: Stroke

    init {
        val parser = Xml.newPullParser()
        fun attr(name: String) = parser.getAttributeValue(null, name)
        fun number(name: String) = attr(name).toFloat()
        fun color(value: String) = Color(android.graphics.Color.parseColor(value))
        val stops = mutableListOf<Pair<Float, Color>>()
        var start = Offset.Zero
        var end = Offset.Zero
        var view = 0f
        var line = 0f
        resources.openRawResource(type.artwork).use { stream ->
            parser.setInput(stream, "UTF-8")
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG) continue
                when (parser.name) {
                    "svg" -> view = number("width")
                    "path" -> {
                        val id = attr("id")
                        parts[id] = PathParser().parsePathString(attr("d")).toPath()
                        val paint = attr("fill") ?: attr("stroke")
                        if (!paint.startsWith("url")) paints[id] = color(paint)
                        if (id == "Smile") line = number("stroke-width")
                    }
                    "linearGradient" -> {
                        start = Offset(number("x1"), number("y1"))
                        end = Offset(number("x2"), number("y2"))
                    }
                    "stop" -> stops += (attr("offset")?.toFloat() ?: 0f) to
                        color(attr("stop-color")).copy(alpha = attr("stop-opacity")?.toFloat() ?: 1f)
                }
            }
        }
        width = view
        stroke = Stroke(line, cap = StrokeCap.Round)
        val glow = parts.getValue("Vector").getBounds()
        halo = Brush.radialGradient(*stops.take(2).toTypedArray(), center = glow.center, radius = glow.width / 2)
        body = Brush.linearGradient(*stops.drop(2).toTypedArray(), start = start, end = end)
    }

    fun draw(scope: DrawScope, blink: Float, gaze: Float, smile: Float, glow: Float) = with(scope) {
        val scale = size.minDimension / width
        withTransform({
            translate((size.width - size.minDimension) / 2, (size.height - size.minDimension) / 2)
            scale(scale, scale, Offset.Zero)
        }) {
            drawPath(parts.getValue("Vector"), halo, alpha = glow)
            drawPath(parts.getValue("Body"), body)
            fun eye(white: String, pupil: String, glint: String) {
                val path = parts.getValue(white)
                val bounds = path.getBounds()
                val ink = paints.getValue(pupil)
                if (blink >= .93f) {
                    val lid = bounds.size.copy(height = bounds.height * .52f)
                    drawArc(ink, 15f, 150f, false, bounds.topLeft + Offset(0f, bounds.height * .12f),
                        lid, style = stroke)
                } else {
                    scale(1f, 1f - blink, bounds.center) {
                        drawPath(path, paints.getValue(white))
                        clipPath(path) {
                            translate(gaze * bounds.width * .17f, -kotlin.math.abs(gaze) * .5f) {
                                drawPath(parts.getValue(pupil), ink)
                                drawPath(parts.getValue(glint), paints.getValue(glint))
                            }
                        }
                    }
                }
            }
            eye("EyeLeft", "PupilLeft", "Vector_2")
            eye("EyeRight", "PupilRight", "Vector_3")
            val mouth = parts.getValue("Smile")
            // Reflect just the mouth for a frown.
            val pivot = mouth.getBounds().center
            val joy = smile.coerceAtLeast(0f)
            val bend = 1f + .85f * joy + 2.2f * smile.coerceAtMost(0f)
            withTransform({
                translate(0f, stroke.width * joy)
                scale(1f + .28f * kotlin.math.abs(smile), bend, pivot)
            }) {
                drawPath(mouth, paints.getValue("Smile"), style = stroke)
            }
        }
    }
}
