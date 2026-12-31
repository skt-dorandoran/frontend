package org.duckdns.dorandoran.callaiassistant.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordWrapTextTest {
    /** 낱말 폭 목록을 띄어쓰기 10을 둔 좌우 위치로 바꾼다. */
    private fun edges(vararg widths: Float): List<Pair<Float, Float>> {
        var x = 0f
        return widths.map { width -> (x to x + width).also { x += width + 10f } }
    }

    @Test
    fun `한 줄에 들어가면 나누지 않는다`() {
        assertEquals(listOf(0), balancedLineStarts(edges(40f, 40f), 100f))
    }

    @Test
    fun `마지막 줄에 짧은 낱말 하나만 남기지 않는다`() {
        assertEquals(listOf(0, 2), balancedLineStarts(edges(40f, 40f, 40f, 20f), 145f))
    }

    @Test
    fun `폭보다 긴 낱말이 있으면 맡기지 않는다`() {
        assertNull(balancedLineStarts(edges(40f, 200f), 100f))
    }
}
