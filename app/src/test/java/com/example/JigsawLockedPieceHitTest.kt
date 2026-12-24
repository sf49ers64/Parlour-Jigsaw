package com.example

import com.example.ui.boards.computeBoardMaxPan
import org.junit.Assert.assertEquals
import org.junit.Test

class JigsawLockedPieceHitTest {

    @Test
    fun `board pan bounds stay flush to viewport edges with zero gap`() {
        val viewportW = 1000f
        val viewportH = 1400f
        val matW = 980f
        val matH = 980f

        // At 1x zoom, no panning
        val pan1x = computeBoardMaxPan(viewportW, viewportH, matW, matH, zoom = 1f)
        assertEquals(0f, pan1x.x, 1e-4f)
        assertEquals(0f, pan1x.y, 1e-4f)

        // At 1.2x zoom on a tall portrait viewport, mat is wider than viewport but still shorter than height
        val pan12x = computeBoardMaxPan(viewportW, viewportH, matW, matH, zoom = 1.2f)
        assertEquals((980f * 1.2f - 1000f) * 0.5f, pan12x.x, 1e-4f)
        assertEquals(0f, pan12x.y, 1e-4f)

        // At 2.8x zoom, mat edges stop flush against viewport border (rendered top/left == 0f)
        val pan28x = computeBoardMaxPan(viewportW, viewportH, matW, matH, zoom = 2.8f)
        val renderedLeft = viewportW * 0.5f - (matW * 2.8f) * 0.5f + pan28x.x
        val renderedTop = viewportH * 0.5f - (matH * 2.8f) * 0.5f + pan28x.y
        assertEquals(0f, renderedLeft, 1e-4f)
        assertEquals(0f, renderedTop, 1e-4f)
    }
}
