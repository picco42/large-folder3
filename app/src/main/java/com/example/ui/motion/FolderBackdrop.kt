package com.example.ui.motion

import android.app.Activity
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import java.lang.reflect.Method
import kotlin.math.roundToInt

/** How the home screen behind an open folder is softened, best option first. */
enum class FolderBackdropMode {
    /** Android 12+ cross-window blur (`FLAG_BLUR_BEHIND`). */
    SYSTEM_BLUR,

    /** Samsung's own live blur, for One UI phones that report the Android one as unavailable. */
    SAMSUNG_BLUR,

    /** No live blur available: a strong dim separates the folder from the home screen. */
    DIM_ONLY;

    val hasBlur: Boolean get() = this != DIM_ONLY
}

/**
 * Reflection bridge to `android.view.SemBlurInfo`, the blur Samsung's own UI uses.
 *
 * This is not a public API and Samsung may change or restrict it, so every step is guarded and a
 * `false` result always means "dim instead".
 */
internal object SamsungWindowBlur {
    private const val TAG = "SamsungWindowBlur"

    private class Api(
        val builderClass: Class<*>,
        val windowMode: Int,
        val setBlurInfo: Method
    )

    private val api: Api? by lazy { resolveApi() }

    val isAvailable: Boolean get() = api != null

    private fun resolveApi(): Api? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !Build.MANUFACTURER.equals("samsung", ignoreCase = true)
        ) {
            return null
        }
        return try {
            val infoClass = Class.forName("android.view.SemBlurInfo")
            Api(
                builderClass = Class.forName("android.view.SemBlurInfo\$Builder"),
                windowMode = infoClass.getField("BLUR_MODE_WINDOW").getInt(null),
                setBlurInfo = View::class.java.getMethod("semSetBlurInfo", infoClass)
            )
        } catch (t: Throwable) {
            Log.i(TAG, "Samsung blur unavailable: $t")
            null
        }
    }

    fun apply(view: View, radiusPx: Int): Boolean {
        val api = api ?: return false
        return try {
            val builder = newBuilder(api)
            callIntSetter(builder, radiusPx, "setRadius", "setBlurRadius")
            val info = api.builderClass.getMethod("build").invoke(builder)
            api.setBlurInfo.invoke(view, info)
            true
        } catch (t: Throwable) {
            Log.i(TAG, "Samsung blur could not be applied: $t")
            false
        }
    }

    /** Window-mode blur works by installing a blur drawable as the view background. */
    fun isInstalledOn(view: View): Boolean =
        view.background?.javaClass?.name?.contains("Blur", ignoreCase = true) == true

    fun clear(view: View) {
        val api = api ?: return
        try {
            api.setBlurInfo.invoke(view, null)
        } catch (t: Throwable) {
            Log.i(TAG, "Samsung blur could not be cleared: $t")
        }
        view.background = null
    }

    private fun newBuilder(api: Api): Any = try {
        api.builderClass.getConstructor(Int::class.javaPrimitiveType).newInstance(api.windowMode)
    } catch (_: NoSuchMethodException) {
        val builder = api.builderClass.getConstructor().newInstance()
        callIntSetter(builder, api.windowMode, "setBlurMode")
        builder
    }

    private fun callIntSetter(target: Any, value: Int, vararg names: String) {
        for (name in names) {
            val method = try {
                target.javaClass.getMethod(name, Int::class.javaPrimitiveType)
            } catch (_: NoSuchMethodException) {
                continue
            }
            method.invoke(target, value)
            return
        }
        throw NoSuchMethodException(names.joinToString())
    }
}

/**
 * A plain full-screen view placed behind the popup's Compose content that carries Samsung's blur.
 *
 * The blur is applied once at full strength and then faded through the blur drawable's alpha, because
 * fading the view (or a parent) does not fade the blurred region.
 */
internal class SamsungBlurLayer(
    activity: Activity,
    private val radiusPx: Int
) {
    private val view = View(activity).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private var progress = 0f
    private var isReleased = false

    /** Adds the layer underneath everything in [content]. Calls [onFailed] if the blur never takes. */
    fun attach(content: ViewGroup, onFailed: () -> Unit) {
        content.addView(
            view,
            0,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        view.post {
            if (isReleased) return@post
            if (!SamsungWindowBlur.apply(view, radiusPx)) {
                onFailed()
                return@post
            }
            render()
            // An apply can be silently ignored, so check one frame later.
            view.post {
                if (isReleased) return@post
                if (SamsungWindowBlur.isInstalledOn(view)) render() else onFailed()
            }
        }
    }

    fun setProgress(value: Float) {
        progress = value.coerceIn(0f, 1f)
        render()
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        SamsungWindowBlur.clear(view)
        (view.parent as? ViewGroup)?.removeView(view)
    }

    private fun render() {
        if (isReleased) return
        view.background?.alpha = (progress * 255f).roundToInt()
        view.invalidate()
    }
}
