package com.aitorgf.threekt.loaders.fonts

import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.json.JsonSerializer
import kotlin.js.JsExport

/**
 * Parses typefaces in the Three.js JSON format, as produced by facetype.js, into [Font]s, as the Three.js
 * addon `FontLoader`. Like the other Threekt loaders it parses text that the platform has already read;
 * Three.js also fetches the file. The JSON is read with `JsonSerializer`, which returns the typeface as a
 * tree of serialized nodes.
 */
@JsExport
class FontLoader {
    /** Parses the JSON [text] of a typeface. Throws [IllegalArgumentException] if it is not one. */
    fun parse(text: String): Font {
        val json = JsonSerializer().parse(text) as? ObjectNode
            ?: throw IllegalArgumentException("A typeface must be a JSON object.")
        val boundingBox = property(json, "boundingBox")
        val table = property(json, "glyphs")
        val glyphs = table.children.associate { entry ->
            val glyph = property(table, entry.name)
            entry.name to Font.Glyph(number(glyph, "ha"), glyph.value("o") as? String)
        }
        return Font(
            Font.Data(
                familyName = json.value("familyName") as? String ?: "",
                resolution = number(json, "resolution"),
                ascender = number(json, "ascender"),
                underlineThickness = number(json, "underlineThickness"),
                boundingBoxYMin = number(boundingBox, "yMin"),
                boundingBoxYMax = number(boundingBox, "yMax"),
                glyphs = glyphs,
            ),
        )
    }

    private fun number(node: ObjectNode, key: String): Double =
        (node.value(key) as? Number)?.toDouble() ?: throw IllegalArgumentException("Missing '$key'.")

    private fun property(node: ObjectNode, key: String): ObjectNode =
        node.objects(key).singleOrNull() ?: throw IllegalArgumentException("Missing '$key'.")
}
