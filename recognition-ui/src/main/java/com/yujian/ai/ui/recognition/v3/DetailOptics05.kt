package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.yujian.ai.recognition.ui.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlin.math.abs

/** A detail owns only the two optical plates. The archive and photo keep their own leases. */
class DetailOptics05 internal constructor(
    private val front: WaterSheet04,
    private val back: WaterSheet04,
) {
    fun draw(canvas: Canvas, realm: Boolean, opacity: Float) {
        if (opacity > 0f) (if (realm) back else front).draw(canvas, opacity)
    }
}

@Composable
fun rememberDetailOptics05(
    identity: Any,
    plan: PhotoDisplayPlan?,
    photo: Bitmap?,
    verified: RealmMaster?,
    height: Int,
): DetailOptics05? {
    val window = plan?.immersive ?: return null
    val assets = LocalContext.current.assets
    val mask = verified?.raw
    val size = height.coerceAtLeast(1)
    // A trusted envelope arriving later can change planId without changing a saved projection.
    val input = listOf(identity, window, plan.imageDrawRect, plan.exifOrientation, size,
        photo?.generationId, verified?.spec?.maskSha, mask?.generationId)
    var ready by remember(input) { mutableStateOf<DetailOptics05?>(null) }
    LaunchedEffect(input) {
        withContext(Dispatchers.Default) {
            // The persisted plan is keyed by record; only the restored archive supplies image identity.
            val roi = verified?.spec?.takeIf {
                it.uprightWidth == plan.uprightWidthPx && it.uprightHeight == plan.uprightHeightPx
            }?.let {
                val d = plan.imageDrawRect
                // RealmMaster.restore verified owner, record/client, source, and original M0.
                val sx = d.width / it.uprightWidth
                val sy = d.height / it.uprightHeight
                androidx.compose.ui.geometry.Rect(d.left + it.cut.left*sx, d.top + it.cut.top*sy,
                    d.left + it.cut.right*sx, d.top + it.cut.bottom*sy)
            }
            val usable = mask?.takeIf { !it.isRecycled && it.hasAlpha() && roi != null &&
                roi.width > 0 && roi.height > 0 && it.width > 1 && it.height > 1 &&
                abs(it.width * roi.height / (it.height * roi.width) - 1f) < .025f }
            val original = photo?.takeUnless { it.isRecycled }
            val blank = if (original == null) Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888) else null
            val fallback = WaterSheet04.fallback(window,plan.viewportWidthPx,size)
            try {
                val source = original ?: requireNotNull(blank)
                val surface = WaterSheet04.create(assets,plan,source,usable,roi,size)
                currentCoroutineContext().ensureActive()
                // Publish A without waiting for the independently protected B plate.
                withContext(Dispatchers.Main.immediate) {
                    ready = DetailOptics05(surface,if (usable == null) surface else fallback)
                }
                // Never cut the stationary original alpha out of the moving realm.
                val realm = if (usable == null) surface else
                    WaterSheet04.create(assets,plan,source,null,null,size)
                if (BuildConfig.DEBUG) android.util.Log.d("Detail05",
                    "plate plan=${plan.planId} precise=${surface.precise} source=${original!=null} roi=$roi")
                if (usable != null) withContext(Dispatchers.Main.immediate) {
                    ready = DetailOptics05(surface,realm)
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (e: RuntimeException) {
                android.util.Log.w("Detail05","plate unavailable ${e.javaClass.simpleName}")
            } catch (_: OutOfMemoryError) {
                android.util.Log.w("Detail05","plate memory fallback")
            } finally {
                blank?.recycle()
            }
            withContext(Dispatchers.Main.immediate) {
                if (ready == null) ready = DetailOptics05(fallback,fallback)
            }
        }
    }
    return ready
}
