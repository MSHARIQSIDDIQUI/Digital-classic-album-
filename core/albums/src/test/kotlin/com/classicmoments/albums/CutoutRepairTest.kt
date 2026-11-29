package com.classicmoments.albums
import org.junit.Assert.*
import org.junit.Test
class CutoutRepairTest {
    @Test fun strokeDraftRoundTripRetainsModeRadiusAndEveryPoint() {
        val strokes = listOf(RepairStroke(RepairMode.RESTORE, .03f, listOf(RepairPoint(0f, 1f), RepairPoint(.5f, .5f))),
            RepairStroke(RepairMode.ERASE, .005f, listOf(RepairPoint(1f, 0f))))
        assertEquals(strokes, CutoutRepair.decode(CutoutRepair.encode(strokes)))
        assertTrue(CutoutRepair.decode(floatArrayOf()).isEmpty())
    }
    @Test fun invalidGeometryAndTruncatedDraftsAreRejected() {
        val invalid = listOf<() -> Unit>({ RepairPoint(Float.NaN, 0f) }, { RepairPoint(1.1f, 0f) },
            { RepairStroke(RepairMode.RESTORE, .5f, listOf(RepairPoint(0f, 0f))) },
            { RepairStroke(RepairMode.ERASE, .02f, emptyList()) }, { CutoutRepair.decode(floatArrayOf(0f, .03f, 1f)) },
            { CutoutRepair.decode(floatArrayOf(3f, .03f, 1f, 0f, 0f)) })
        invalid.forEach { try { it(); fail("Invalid brush geometry accepted") } catch (_: IllegalArgumentException) {} }
    }
    @Test fun boundedStrokeHistoryCannotGrowPastSavedStateBudget() {
        val stroke = RepairStroke(RepairMode.RESTORE, .03f, listOf(RepairPoint(.5f, .5f)))
        assertEquals(40, CutoutRepair.decode(CutoutRepair.encode(List(40) { stroke })).size)
        try { CutoutRepair.encode(List(41) { stroke }); fail("Unbounded history") } catch (_: IllegalArgumentException) {}
    }
}
