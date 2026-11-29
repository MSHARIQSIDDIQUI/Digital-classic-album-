package com.classicmoments.albums

enum class RepairMode { RESTORE, ERASE }
data class RepairPoint(val x: Float, val y: Float) {
    init { require(x.isFinite() && y.isFinite() && x in 0f..1f && y in 0f..1f) }
}
data class RepairStroke(val mode: RepairMode, val radius: Float, val points: List<RepairPoint>) {
    init { require(radius.isFinite() && radius in .005f.. .12f && points.size in 1..128) }
}
object CutoutRepair {
    const val MAX_STROKES = 40
    fun encode(strokes: List<RepairStroke>): FloatArray {
        require(strokes.size <= MAX_STROKES)
        return buildList { for (stroke in strokes) {
            add(stroke.mode.ordinal.toFloat()); add(stroke.radius); add(stroke.points.size.toFloat())
            stroke.points.forEach { add(it.x); add(it.y) }
        } }.toFloatArray()
    }
    fun decode(values: FloatArray): List<RepairStroke> {
        val strokes = mutableListOf<RepairStroke>(); var index = 0
        while (index < values.size) {
            require(index + 3 <= values.size && strokes.size < MAX_STROKES)
            val mode = values[index++]; val radius = values[index++]; val count = values[index++]
            require(mode == 0f || mode == 1f)
            require(count.isFinite() && count in 1f..128f && count == count.toInt().toFloat() && index + count.toInt() * 2 <= values.size)
            val points = List(count.toInt()) { RepairPoint(values[index++], values[index++]) }
            strokes += RepairStroke(RepairMode.entries[mode.toInt()], radius, points)
        }
        return strokes
    }
}
