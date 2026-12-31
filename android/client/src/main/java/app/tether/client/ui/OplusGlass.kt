package app.tether.client.ui

import android.util.Log
import android.view.View
import java.lang.reflect.Constructor
import java.lang.reflect.Method

/**
 * Best-effort probe for ColorOS 17's verified hardware edge-lighting API in oplus-framework.jar
 * (OplusMaterialUtil.setEdgeParams, confirmed returning true on PLG110 ColorOS 17.0.0 with plain
 * Class.forName reflection and zero hidden-API bypass or signature spoofing).
 *
 * Backdrop blur and blend-mode color grading are handled by Iris's public Android 12+
 * RenderEffect chain in Coui.kt so we do not depend on OplusViewBackgroundRenderEffect.BLUR_ON
 * (which defaults false when an app cannot read persist.sys.oplus.anim_level) or opaque base masks.
 */
internal object OplusGlass {
    private const val TAG = "OplusGlass"
    private var probed = false
    private var setEdgeParams: Method? = null
    private var edgeCtor: Constructor<*>? = null

    private fun ensureProbed() {
        if (probed) return
        probed = true
        runCatching {
            val utilCls = Class.forName("com.oplus.view.material.OplusMaterialUtil")
            val edgeCls = Class.forName("com.oplus.view.material.OplusMaterialEdgeParams")
            edgeCtor = edgeCls.getConstructor(
                Int::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
            )
            setEdgeParams = utilCls.getMethod("setEdgeParams", View::class.java, edgeCls)
            Log.i(TAG, "OplusMaterialUtil.setEdgeParams loaded")
        }.onFailure {
            Log.w(TAG, "OplusMaterialUtil unavailable: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /** Applies subtle ColorOS 17 hardware specular edge lighting to [view], returning true if accepted. */
    fun applyEdge(
        view: View,
        edgeType: Int = 1, // 1 = EDGE_TYPE_RECTANGLE, 2 = EDGE_TYPE_CIRCLE
        edgeWidthDp: Float = 1.6f,
        edgeAlpha: Float = 0.12f,
        edgeAngle: Float = 0f,
    ): Boolean {
        ensureProbed()
        val ctor = edgeCtor ?: return false
        val method = setEdgeParams ?: return false
        return runCatching {
            val params = ctor.newInstance(edgeType, edgeWidthDp, edgeAlpha, edgeAngle)
            val applied = method.invoke(null, view, params) as? Boolean ?: false
            Log.i(TAG, "applyEdge=$applied on ${view.javaClass.simpleName} w=$edgeWidthDp a=$edgeAlpha")
            applied
        }.onFailure {
            Log.w(TAG, "applyEdge denied: ${it.cause?.javaClass?.simpleName ?: it.javaClass.simpleName}")
            false
        }.getOrDefault(false)
    }
}
