package org.duckdns.dorandoran.callaiassistant.ui.theme

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ReferenceScaleTest {
    @Test
    fun `기준 화면과 작은 태블릿은 그대로 둔다`() {
        assertEquals(1f, referenceScale(412.dp, 915.dp))
        assertEquals(1f, referenceScale(411.4.dp, 914.3.dp))
        assertEquals(1f, referenceScale(600.dp, 960.dp))
        assertEquals(1f, referenceScale(673.dp, 841.dp))
        assertEquals(1f, referenceScale(960.dp, 600.dp))
        val base = Density(2.625f, 1.3f)
        assertSame(base, referenceDensity(base, 1f))
    }

    @Test
    fun `큰 태블릿은 방향과 관계없이 같은 배율로 키운다`() {
        assertEquals(1.3f, referenceScale(1280.dp, 800.dp), 0.001f)
        assertEquals(1.3f, referenceScale(800.dp, 1280.dp), 0.001f)
        assertEquals(1.15f, referenceScale(800.dp, 1280.dp, fontScale = 2f), 0.001f)
    }

    @Test
    fun `폭과 높이 중 더 모자란 쪽에 맞춘다`() {
        assertEquals(360f / 412f, referenceScale(360.dp, 780.dp), 0.001f)
        assertEquals(0.8f, referenceScale(360.dp, 640.dp), 0.001f)
        assertEquals(480f / 412f, referenceScale(480.dp, 1067.dp), 0.001f)
        assertEquals(0.7f, referenceScale(412.dp, 400.dp), 0.001f)
    }

    @Test
    fun `글자는 기준의 90퍼센트보다 작아지지 않고 사용자가 키운 만큼 커진다`() {
        val scale = referenceScale(320.dp, 640.dp)
        val sizes = listOf(1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f).map { referenceDensity(Density(3f, it), scale).fontScale * scale }
        assertEquals(0.9f, sizes.first(), 0.001f)
        assertTrue(sizes.zipWithNext().all { (small, large) -> small < large })
        assertEquals(2f * scale, sizes.last(), 0.001f)
    }
}
