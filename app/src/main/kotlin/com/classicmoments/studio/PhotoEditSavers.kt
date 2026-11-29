package com.classicmoments.studio

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.classicmoments.albums.*

private fun encode(edits: PhotoEdits) = org.json.JSONObject().apply {
    put("turns", edits.quarterTurns); put("crop", edits.crop.name); put("brightness", edits.brightness.toDouble())
    put("contrast", edits.contrast.toDouble()); put("saturation", edits.saturation.toDouble()); put("filter", edits.filter.name)
    put("cropX", edits.cropX.toDouble()); put("cropY", edits.cropY.toDouble()); put("text", edits.overlayText)
    put("textColor", edits.textColor.name); put("textSize", edits.textSize.toDouble()); put("textX", edits.textX.toDouble())
    put("textY", edits.textY.toDouble()); put("backing", edits.textBacking); put("frame", edits.frame.name)
    put("frameWidth", edits.frameWidth.toDouble())
    put("beauty", encodeBeauty(edits.beauty))
    put("blur", edits.blurStrength.toDouble()); put("focus", edits.focusEnabled)
    put("focusX", edits.focusX.toDouble()); put("focusY", edits.focusY.toDouble()); put("focusRadius", edits.focusRadius.toDouble())
}.toString()
private fun decode(value: String): PhotoEdits {
    if (value.startsWith("{")) {
        val json = org.json.JSONObject(value)
        return PhotoEdits(json.getInt("turns"), PhotoCrop.valueOf(json.getString("crop")),
            json.getDouble("brightness").toFloat(), json.getDouble("contrast").toFloat(),
            json.getDouble("saturation").toFloat(), PhotoFilter.valueOf(json.getString("filter")),
            json.getDouble("cropX").toFloat(), json.getDouble("cropY").toFloat(), json.getString("text"),
            PhotoTextColor.valueOf(json.getString("textColor")), json.getDouble("textSize").toFloat(),
            json.getDouble("textX").toFloat(), json.getDouble("textY").toFloat(), json.getBoolean("backing"),
            PhotoFrame.valueOf(json.getString("frame")), json.getDouble("frameWidth").toFloat(),
            json.optDouble("blur", 0.0).toFloat(), json.optBoolean("focus", false),
            json.optDouble("focusX", 0.5).toFloat(), json.optDouble("focusY", 0.5).toFloat(),
            json.optDouble("focusRadius", 0.25).toFloat(), decodeBeauty(json.optJSONArray("beauty")))
    }
    // Preserve older crop/history-only saved drafts.
    val fields = value.split('|')
    return PhotoEdits(fields[0].toInt(), PhotoCrop.valueOf(fields[1]), fields[2].toFloat(),
        fields[3].toFloat(), fields[4].toFloat(), PhotoFilter.valueOf(fields[5]), fields[6].toFloat(), fields[7].toFloat())
}
internal val PhotoEditsSaver = Saver<PhotoEdits, String>(save = { encode(it) }, restore = { decode(it) })
internal val PhotoHistorySaver = listSaver<PhotoEditHistory, String>(
    save = { history ->
        // Bound saved-instance state even when many strokes occur in multiple undo snapshots.
        val current = encode(history.current); var size = current.length
        val before = mutableListOf<String>(); val after = mutableListOf<String>()
        for (i in history.position - 1 downTo 0) {
            val value = encode(history.entries[i]); if (size + value.length > 48000) break
            before.add(0, value); size += value.length
        }
        for (i in history.position + 1..history.entries.lastIndex) {
            val value = encode(history.entries[i]); if (size + value.length > 64000) break
            after += value; size += value.length
        }
        listOf(before.size.toString()) + before + current + after
    },
    restore = { PhotoEditHistory(it.drop(1).map(::decode), it.first().toInt()) })

private fun encodeBeauty(edits: BeautyEdits) = org.json.JSONArray().apply {
    edits.strokes.forEach { stroke -> put(org.json.JSONObject().apply {
        put("tool", stroke.tool.name); put("radius", stroke.radius.toDouble()); put("strength", stroke.strength.toDouble())
        put("light", stroke.lightness.toDouble()); put("warmth", stroke.warmth.toDouble())
        put("points", org.json.JSONArray().apply { stroke.points.forEach { put(it.x); put(it.y) } })
        stroke.sample?.let { put("sampleX", it.x); put("sampleY", it.y) }
    }) }
}
private fun decodeBeauty(values: org.json.JSONArray?): BeautyEdits {
    if (values == null) return BeautyEdits()
    require(values.length() <= BeautyEdits.MAX_STROKES)
    return BeautyEdits((0 until values.length()).map { index ->
        val json = values.getJSONObject(index); val points = json.getJSONArray("points")
        require(points.length() in 2..BeautyStroke.MAX_POINTS*2 && points.length() % 2 == 0)
        BeautyStroke(BeautyTool.valueOf(json.getString("tool")), (0 until points.length() step 2).map { BeautyPoint(points.getInt(it), points.getInt(it+1)) },
            json.getDouble("radius").toFloat(), json.getDouble("strength").toFloat(), json.getDouble("light").toFloat(), json.getDouble("warmth").toFloat(),
            if (json.has("sampleX")) BeautyPoint(json.getInt("sampleX"), json.getInt("sampleY")) else null)
    })
}
