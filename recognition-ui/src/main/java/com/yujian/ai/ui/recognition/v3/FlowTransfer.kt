package com.yujian.ai.ui.recognition.v3

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import com.yujian.ai.recognition.ui.BuildConfig
import kotlinx.coroutines.delay

/** The host owns the final display list, never the photograph or an account cache. */
class FlowTransfer internal constructor(internal val layer: GraphicsLayer) {
    private var captured: ScanOwner? = null
    private var frame by mutableStateOf<FishScanResultHandoff.Frame?>(null)
    private var window = IntSize.Zero

    internal fun capture(key: ScanOwner, size:IntSize) {
        captured=key
        window=size
    }

    internal fun arm(key:ScanOwner) {
        if (key==captured) frame=FishScanResultHandoff.lookup(key.session,key.attempt,key.image,key.sha,key.version)
    }

    fun resultDrawn(received:FishScanResultHandoff.Frame) {
        if (frame!==received) return
        if(BuildConfig.DEBUG) android.util.Log.d("FlowR1","attempt="+received.attemptId?.hashCode()?.toUInt()?.toString(16)+
            " result_draw ink=true count=1")
        frame=null
        captured=null
    }

    @Composable
    fun cover(attempt:String?,result:Boolean):Modifier {
        val held=frame
        LaunchedEffect(result,held,attempt) {
            if (held!=null) {
                if (held.attemptId==attempt) delay(1500)
                if (held===frame) {
                    if(BuildConfig.DEBUG) android.util.Log.w("FlowR1","result_draw=NOT_CONFIRMED")
                    frame=null
                }
            }
        }
        if(!result || held==null || held.attemptId!=attempt) return Modifier
        return Modifier.drawWithContent {
            drawContent()
            if (frame===held && window.width==size.width.toInt() && window.height==size.height.toInt())
                drawLayer(layer)
        }
    }
}

val LocalFlowTransfer=staticCompositionLocalOf<FlowTransfer?> { null }

@Composable
fun rememberFlowTransfer(owner:String,session:String?) = key(owner,session) {
    val layer=rememberGraphicsLayer()
    remember(layer) { FlowTransfer(layer) }
}
