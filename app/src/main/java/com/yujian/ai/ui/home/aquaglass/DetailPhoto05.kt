package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import com.yujian.ai.ui.recognition.v3.EdgePlate
import com.yujian.ai.ui.recognition.v3.PhotoDisplayPlan
import com.yujian.ai.ui.recognition.v3.drawImmersiveOriginal

/** Keep a source-space landmark on the line between its two measured projections. */
internal fun detailPose05(from: PhotoEndpoint, to: PhotoEndpoint, t: Float, anchor: Offset): PhotoEndpoint {
    val u = t.coerceIn(0f,1f)
    if (u == 0f) return from
    if (u == 1f) return to
    val pose = from.toward(to,u)
    val a = from.image
    val b = to.image
    if (a.isEmpty || b.isEmpty) return pose
    fun lerp(x: Float,y: Float) = x+(y-x)*u
    val w = lerp(a.width,b.width)
    val h = w*b.height/b.width
    val x = lerp(a.left+a.width*anchor.x,b.left+b.width*anchor.x)-w*anchor.x
    val y = lerp(a.top+a.height*anchor.y,b.top+b.height*anchor.y)-h*anchor.y
    return pose.copy(image=Rect(x,y,x+w,y+h))
}

/** Only detail uses this edge field. Never stretch a one-pixel strip into the moving gaps. */
internal fun DrawScope.detailPhoto05(
    photo: Bitmap, pose: PhotoEndpoint, plan: PhotoDisplayPlan?, edge: EdgePlate?, progress: Float,
    sourceClip: Rect,
): Boolean {
    val box = pose.box
    val image = pose.image
    if (photo.isRecycled || !box.isFinite || !image.isFinite || box.isEmpty || image.isEmpty ||
        !box.overlaps(image)) return false
    val canvas = drawContext.canvas.nativeCanvas
    val top = CornerRadius(pose.top)
    val bottom = CornerRadius(pose.bottom)
    val path = Path().apply { addRoundRect(RoundRect(box,top,top,bottom,bottom)) }
    clipPath(path) {
        val save = canvas.save()
        try {
            val clip = androidx.compose.ui.geometry.lerp(sourceClip, box, progress)
            canvas.clipRect(clip.left,clip.top,clip.right,clip.bottom)
            if (plan != null && edge != null) {
                // Express the cached detail plate in moving photo coordinates. Its endpoint
                // uses the very same original, feather and subpixel origin as the receiver.
                val scale = image.width / plan.imageDrawRect.width
                val x = image.left - plan.imageDrawRect.left * scale
                val y = image.top - plan.imageDrawRect.top * scale
                edge.backdrop?.let {
                    if (progress < 1f) canvas.drawBitmap(it,null,RectF(box.left,box.top,box.right,box.bottom),edge.paint)
                }
                canvas.translate(x,y)
                canvas.scale(scale,scale)
                drawImmersiveOriginal(canvas,photo,plan,edge)
            } else canvas.drawBitmap(photo,null,RectF(image.left,image.top,image.right,image.bottom),null)
        } finally {
            canvas.restoreToCount(save)
        }
    }
    return true
}
