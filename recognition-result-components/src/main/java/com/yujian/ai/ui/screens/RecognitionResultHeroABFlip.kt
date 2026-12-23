package com.yujian.ai.ui.screens

import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.yujian.ai.ui.recognition.v3.FishScanResultHandoff
import com.yujian.ai.ui.recognition.v3.ResultFaceState
import kotlin.math.*

/** Only the image turns. Both faces stay upright at the edge-on texture swap. */
@Composable
fun ResultHeroABFace(
    photo: ImageBitmap,
    handoff: FishScanResultHandoff.Frame?,
    state: ResultFaceState,
    enabled: Boolean,
    flip: () -> Unit,
    modifier: Modifier,
    onBounds: (Rect) -> Unit,
) {
    Canvas(modifier.sizeIn(minWidth=48.dp,minHeight=48.dp)
        .onGloballyPositioned {
            state.bounds = it.boundsInRoot()
            onBounds(it.boundsInWindow())
        }
        .border(1.dp, Color.White.copy(.7f), RoundedCornerShape(8.5f))
        .clickable(enabled=enabled && handoff?.realm != null, onClickLabel="翻转鱼获照片",onClick=flip)
        .testTag("recognition-result-hero")
        .graphicsLayer { scaleX = max(.002f, abs(cos(PI*state.turn.value)).toFloat()) }) {
        fun centered(bitmap: ImageBitmap, scale: Float, cy: Float = .5f, opacity: Float = 1f) {
            val w = (bitmap.width*scale).roundToInt().coerceAtLeast(1)
            val h = (bitmap.height*scale).roundToInt().coerceAtLeast(1)
            drawImage(bitmap, dstOffset=IntOffset(((size.width-w)/2).roundToInt(),(size.height*cy-h/2).roundToInt()),
                dstSize=IntSize(w,h),alpha=opacity,filterQuality=FilterQuality.Medium)
        }
        val scene = handoff?.realm
        if (state.turn.value >= .5f && scene != null) {
            val master = handoff.master
            if (master != null) {
                master.card(drawContext.canvas.nativeCanvas,size.width,size.height,size.width*24/364)
                return@Canvas
            }
            centered(scene,max(size.width/scene.width,size.height/scene.height))
            val fish = handoff.cutout
            centered(fish,min(size.width/fish.width*.89f,size.height/fish.height*.88f),.487f)
        } else {
            val crop = handoff?.sharedCropRect
            if (crop != null) {
                val s = size.width/crop.width
                drawImage(photo,dstOffset=IntOffset((-crop.left*s).roundToInt(),(-crop.top*s).roundToInt()),
                    dstSize=IntSize((photo.width*s).roundToInt(),(photo.height*s).roundToInt()),filterQuality=FilterQuality.Medium)
            } else {
                val soft = handoff?.soft ?: photo
                centered(soft,max(size.width/soft.width,size.height/soft.height),opacity=.24f)
                centered(photo,min(size.width/photo.width,size.height/photo.height))
            }
        }
    }
}
