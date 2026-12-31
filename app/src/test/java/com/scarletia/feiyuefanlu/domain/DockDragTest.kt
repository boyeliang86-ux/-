package com.scarletia.feiyuefanlu.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DockDragTest {
    @Test
    fun dockPhysicsMatchV111() {
        assertTrue(DockDrag.isClick(4f, 3f, 8f))
        assertTrue(DockDrag.isHorizontalDrag(20f, 4f, 8f))
        assertTrue(DockDrag.isVerticalGesture(3f, 20f, 8f))
        assertFalse(DockDrag.isHorizontalDrag(3f, 20f, 8f))
        assertEquals(50f, DockDrag.resistedFingerX(50f, 400f, 4))
        assertTrue(DockDrag.resistedFingerX(-40f, 400f, 4) > -40f)
        assertTrue(DockDrag.resistedFingerX(-40f, 400f, 4) < 50f)
        assertTrue(DockDrag.resistedFingerX(460f, 400f, 4) < 460f)
        assertTrue(DockDrag.resistedFingerX(460f, 400f, 4) > 350f)
        assertEquals(
            0,
            DockDrag.snapIndexFromHighlight(
                DockDrag.highlightOffset(DockDrag.resistedFingerX(-80f, 400f, 4), 400f, 4),
                400f,
                4,
            ),
        )
        assertEquals(
            3,
            DockDrag.snapIndexFromHighlight(
                DockDrag.highlightOffset(DockDrag.resistedFingerX(520f, 400f, 4), 400f, 4),
                400f,
                4,
            ),
        )
        assertTrue(DockDrag.stretchPx(100f, 40f) > 0f)
        assertEquals(0f, DockDrag.stretchPx(100f, 0f))
    }
}
