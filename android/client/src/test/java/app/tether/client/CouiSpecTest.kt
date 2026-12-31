package app.tether.client

import app.tether.client.ui.Coui
import app.tether.client.ui.CouiBlurParams
import app.tether.client.ui.snapBubbleWidth
import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks ColorOS 17 static specification constants and pure geometry/alpha calculations (style.md). */
class CouiSpecTest {
    @Test fun bubbleWidthSnapsUpToTenDpMultiplesAndClamps() {
        assertEquals(0, snapBubbleWidth(0, 200, 30))
        assertEquals(30, snapBubbleWidth(1, 200, 30))
        assertEquals(60, snapBubbleWidth(60, 200, 30))
        assertEquals(90, snapBubbleWidth(61, 200, 30))
        assertEquals(200, snapBubbleWidth(195, 200, 30))
        assertEquals(75, snapBubbleWidth(75, 200, 0))
    }

    @Test fun appBarBlurParamsMatchObservedDefaults() {
        val p = CouiBlurParams()
        assertEquals(30f, p.startBlurRadius, 0f)
        assertEquals(0f, p.endBlurRadius, 0f)
        assertEquals(3f, p.gradientBlurSpeed, 0f)
        assertEquals(50f, p.normalBlurRadiusPx, 0f)
        assertEquals(204, p.normalAlpha(dark = false))
        assertEquals(153, p.normalAlpha(dark = true))
        assertEquals(1f, p.blurFactor(0f), 0f)
        assertEquals(0.6f, p.blurFactor(0.4f), 0.0001f)
        assertEquals(0f, p.blurFactor(1.5f), 0f)
    }

    @Test fun messagesMetricsMatchSpec() {
        assertEquals(80, Coui.CONV_ROW_HEIGHT)
        assertEquals(50, Coui.COMPOSE_HEIGHT)
        assertEquals(24, Coui.COMPOSE_RADIUS)
        assertEquals(10, Coui.BUBBLE_SNAP_DP)
        assertEquals(12, Coui.BUBBLE_PAD_V_DP)
        assertEquals(16, Coui.BUBBLE_PAD_H_DP)
    }
}
