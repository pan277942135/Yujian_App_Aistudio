package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ai.FishDetection
import java.security.MessageDigest

fun Rect.fishBox(): FishBox? = FishBox(left.toDouble(),top.toDouble(),right.toDouble(),bottom.toDouble())
    .takeIf { it.valid() }

fun FishBox.toRect() = Rect(left.toFloat(),top.toFloat(),right.toFloat(),bottom.toFloat())

fun primaryBox(detection: FishDetection?): Rect? = detection?.let {
    PhotoDisplayPlanner.protectedSubjectFromDetections(listOf(it), it).normalizedEnvelope
}

/** Keep the detector's subject preference independent of other trusted constraints. */
fun immersiveWindow(request: PhotoDisplayRequest, primary: Rect? = null, additional: Rect? = null): ImmersiveWindow {
    val subject = request.protectedSubject
    fun upright(box: Rect?): FishBox? = box?.takeIf { it.fishBox() != null }?.let {
        PhotoDisplayPlanner.orientNormBox(it, PhotoDisplayPlanner.exifToPlannerEnum(request.exifOrientation),
            subject.boundsInRawExifSpace).fishBox()
    }
    val envelope = if (subject.isTrusted) upright(subject.normalizedEnvelope) else null
    val main = primary?.fishBox() ?: envelope?.takeIf {
        subject.source == ProtectedEnvelopeSource.REAL_MASK || subject.memberBoundsNorm.size <= 1
    }
    val guard = listOfNotNull(envelope,additional?.fishBox()).filter { it != main }.reduceOrNull(FishBox::union)
    return ImmersiveWindow.auto(request.uprightWidthPx,request.uprightHeightPx,main,guard)
}

fun ImmersiveWindow.project(request: PhotoDisplayRequest): PhotoDisplayPlan {
    require(valid())
    val w = request.availableWidthPx
    require(w.isFinite() && w > 0)
    val factor = w/ImmersiveWindow.W
    val h = (p*factor).toFloat()
    val draw = Rect((x*factor).toFloat(),(y*factor).toFloat(),
        ((x+width*s)*factor).toFloat(),((y+height*s)*factor).toFloat())
    val hero = Rect(0f,0f,w,h)
    val source = crop.transform(width.toDouble(),height.toDouble()).toRect()
    val guard = listOfNotNull(primary,extra).reduceOrNull(FishBox::union)
    val key = listOf("B1",request.photoIdentity,request.photoVersion,request.exifOrientation,w,
        request.protectedSubject.source,this).joinToString("|")
    val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        .take(12).joinToString("") { "%02x".format(it) }
    return PhotoDisplayPlan(request.photoIdentity,request.photoVersion,request.stage,width,height,
        request.exifOrientation,request.protectedSubject,guard?.transform(width.toDouble(),height.toDouble())
            ?.toRect() ?: Rect.Zero,keep?.toFloat() ?: 1f,w,h,hero,source,draw,(s*factor).toFloat(),
        draw.topLeft,PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP,(anchors.line*factor).toFloat(),0f,
        "B1/$level",digest,this)
}

fun PhotoDisplayPlan.sourceFraction(point: Offset) = Offset(
    (point.x-imageDrawRect.left)/imageDrawRect.width,(point.y-imageDrawRect.top)/imageDrawRect.height)

val ImmersiveWindow.formTop: Float get() = (anchors.metrics-36).toFloat()
