package pl.msphotodesign.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.msphotodesign.studio.imaging.Retouch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class RetouchTest {

    @Test fun straightenScaleIsIdentityAtZero() {
        assertEquals(1f, Retouch.straightenScale(300f, 200f, 0f), 1e-6f)
    }

    @Test fun straightenScaleCoversTheFrameWithoutEmptyCorners() {
        for (deg in listOf(-10f, -3.5f, 0.5f, 7f, 10f)) {
            for ((w, h) in listOf(300f to 200f, 200f to 300f, 100f to 100f)) {
                val k = Retouch.straightenScale(w, h, deg)
                val a = Math.toRadians(deg.toDouble())
                var tight = false
                for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) {
                    // róg prostokąta wyjściowego -> współrzędne obrazu (odwrotność: obrót, potem skala)
                    val x = sx * w / 2; val y = sy * h / 2
                    val cx = (x * cos(a) + y * sin(a)) / k
                    val cy = (-x * sin(a) + y * cos(a)) / k
                    assertTrue("deg=$deg", abs(cx) <= w / 2 + 1e-2 && abs(cy) <= h / 2 + 1e-2)
                    if (abs(cx) > w / 2 - 1e-2 || abs(cy) > h / 2 - 1e-2) tight = true
                }
                assertTrue("skala nie jest minimalna deg=$deg", tight)
            }
        }
    }

    @Test fun skinWeightDetectsSkinToneButNotOtherColors() {
        assertTrue(Retouch.skinWeight(224, 172, 150) > 0.9f)  // jasna skóra
        assertTrue(Retouch.skinWeight(150, 100, 75) > 0.9f)   // ciemniejsza skóra
        assertEquals(0f, Retouch.skinWeight(60, 120, 200), 1e-6f)  // niebo
        assertEquals(0f, Retouch.skinWeight(30, 160, 40), 1e-6f)   // zieleń
        assertEquals(0f, Retouch.skinWeight(128, 128, 128), 1e-6f) // szarość
        assertEquals(0f, Retouch.skinWeight(10, 5, 5), 1e-6f)      // czerń
    }

    private fun px(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test fun bilateralSmoothsNoiseButKeepsEdges() {
        val w = 16; val h = 16
        val img = IntArray(w * h) { i ->
            val x = i % w
            val noise = if ((i + i / w) % 2 == 0) 6 else -6
            if (x < 8) px(60 + noise, 60 + noise, 60 + noise) else px(200 + noise, 200 + noise, 200 + noise)
        }
        val out = Retouch.bilateral(img, w, h, 3, 22f)
        fun r(x: Int, y: Int) = out[y * w + x] shr 16 and 255
        // szum w płaskim obszarze zmalał (z +-6 do poniżej 3)
        assertTrue(abs(r(3, 8) - 60) < 3)
        assertTrue(abs(r(12, 8) - 200) < 3)
        // krawędź zachowana: po obu stronach nadal blisko pierwotnych poziomów
        assertTrue(r(7, 8) < 80)
        assertTrue(r(8, 8) > 180)
    }

    @Test fun faceMaskIsSoftEllipse() {
        assertNull(Retouch.faceMask(20, 20, emptyList()))
        val m = Retouch.faceMask(40, 40, listOf(floatArrayOf(20f, 20f, 8f, 10f)))!!
        assertEquals(1f, m[20 * 40 + 20], 1e-6f)
        assertEquals(0f, m[0], 1e-6f)
        assertTrue(m[20 * 40 + 27] > 0f && m[20 * 40 + 27] <= 1f)
    }

    @Test fun skinMaskKeepsSkinAndDropsBackground() {
        val w = 32; val h = 32
        val img = IntArray(w * h) { i -> if (i % w < 16) px(224, 172, 150) else px(60, 120, 200) }
        val m = Retouch.skinMask(img, w, h, null)
        assertTrue(m[16 * w + 3] > 0.9f)
        assertTrue(m[16 * w + 28] < 0.05f)
        val faces = Retouch.faceMask(w, h, listOf(floatArrayOf(4f, 16f, 3f, 3f)))
        val limited = Retouch.skinMask(img, w, h, faces)
        assertNotNull(limited)
        assertTrue(limited[16 * w + 12] < 0.05f) // skóra poza twarzą jest odcięta
    }
}
