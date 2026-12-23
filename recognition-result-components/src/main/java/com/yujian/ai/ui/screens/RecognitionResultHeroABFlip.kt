package com.yujian.ai.ui.screens

import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.inset
import com.yujian.ai.ui.recognition.v3.AquaWater
import com.yujian.ai.ui.recognition.v3.RealmPlan
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.draw.clipToBounds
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
    waterPhase: () -> Float = { 0f },
    onBounds: (Rect) -> Unit,
) {
    Canvas(modifier.sizeIn(minWidth=48.dp,minHeight=48.dp)
        .onGloballyPositioned {
            state.bounds = it.boundsInRoot()
            onBounds(it.boundsInWindow())
        }
        .clipToBounds()
        .clickable(enabled=enabled && handoff?.realm != null, onClickLabel="翻转鱼获照片",onClick=flip)
        .testTag("recognition-result-hero")
        ) {
        fun centered(bitmap: ImageBitmap, scale: Float, cy: Float = .5f, opacity: Float = 1f) {
            val w = (bitmap.width*scale).roundToInt().coerceAtLeast(1)
            val h = (bitmap.height*scale).roundToInt().coerceAtLeast(1)
            drawImage(bitmap, dstOffset=IntOffset(((size.width-w)/2).roundToInt(),(size.height*cy-h/2).roundToInt()),
                dstSize=IntSize(w,h),alpha=opacity,filterQuality=FilterQuality.Medium)
        }
        val scene = handoff?.realm
        if (scene != null && state.turn.value > 0f && state.turn.value < 1f) {
            handoff.master?.let {
                it.resultTurn(drawContext.canvas.nativeCanvas,photo.asAndroidBitmap(),
                    size.width,size.height,state.turn.value)
                return@Canvas
            }
        }
        if (state.turn.value >= .5f && scene != null) {
            val master = handoff.master
            if (master != null) {
                master.card(drawContext.canvas.nativeCanvas,size.width,size.height,0f)
                return@Canvas
            }
            centered(scene,max(size.width/scene.width,size.height/scene.height))
            val fish = handoff.cutout
            centered(fish,min(size.width/fish.width*.89f,size.height/fish.height*.88f),.487f)
        } else {
            val crop = handoff?.sharedCropRect
            val spec=handoff?.master?.spec
            if (spec!=null) {
                val frame=spec.immersed(size.width,size.height).map(spec.photo)
                if (frame.width+.5f<size.width || frame.height+.5f<size.height) {
                    val soft=handoff.soft ?: photo
                    centered(soft,max(size.width/soft.width,size.height/soft.height),opacity=.24f)
                }
                drawImage(photo,dstOffset=IntOffset(frame.left.roundToInt(),frame.top.roundToInt()),
                    dstSize=IntSize(frame.width.roundToInt(),frame.height.roundToInt()),filterQuality=FilterQuality.Medium)
            } else if (crop != null) {
                val s = size.width/crop.width
                drawImage(photo,dstOffset=IntOffset((-crop.left*s).roundToInt(),(-crop.top*s).roundToInt()),
                    dstSize=IntSize((photo.width*s).roundToInt(),(photo.height*s).roundToInt()),filterQuality=FilterQuality.Medium)
            } else {
                val soft = handoff?.soft ?: photo
                centered(soft,max(size.width/soft.width,size.height/soft.height),opacity=.24f)
                centered(photo,min(size.width/photo.width,size.height/photo.height))
            }
            handoff?.master?.let { master ->
                val w=size.width
                val h=size.height
                val plan=master.spec.immersed(w,h)
                inset(0f,0f,0f,h-w*935/420) {
                    AquaWater.foreground(this,1f,master,plan,h,1f,waterPhase())
                }
            }
        }
    }
}
