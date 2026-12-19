package com.kodetech.investimentos

import com.kodetech.investimentos.ui.charts.lineTapIndex
import org.junit.Test
import kotlin.test.assertEquals

class ChartTapTest {
    // 360 px wide, 78 px of axis labels, 31 points: the first point is at 78, the last at 360
    @Test fun `a tap on a line chart picks the point under the finger, not one shifted by the axis labels`() {
        assertEquals(0, lineTapIndex(78f, 360f, 78f, 31))
        assertEquals(15, lineTapIndex(78f + 282f / 2, 360f, 78f, 31))
        assertEquals(30, lineTapIndex(360f, 360f, 78f, 31))
        assertEquals(0, lineTapIndex(10f, 360f, 78f, 31)) // on the labels: the first point
    }
}
