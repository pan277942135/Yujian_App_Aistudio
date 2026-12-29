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
    private var inkFrame:FishScanResultHandoff.Frame?=null
    private var armedAt=0L
    private var armed=0
    private var claimed=0
    private var painted=0
    private var confirmed=0
    private var stale=0
    private var lastClaim:FishScanResultHandoff.Frame?=null
    private val fields=mutableMapOf<String,FlowR2VisualField>()
    private fun trace(state:String) {
        if(BuildConfig.DEBUG) android.util.Log.d("FlowR27","transfer=$state armed=$armed claimed=$claimed "+
            "inkDraws=$painted confirmed=$confirmed stale=$stale fields=${fields.size} window=$window")
    }
    fun claim(value:FishScanResultHandoff.Frame) {
        if(frame==null) return
        if(value!==frame) { stale++; return }
        if(lastClaim!==value) { claimed++; lastClaim=value }
    }
    fun field(value:FlowR2VisualField) {
        if(value.epoch==frame?.visual?.epoch) fields[value.id]=value
    }
    fun inkDrawn(value:FishScanResultHandoff.Frame) {
        if(value!==frame) return
        painted++
        inkFrame=value
    }

    internal fun capture(key: ScanOwner, size:IntSize) {
        captured=key
        window=size
    }

    internal fun arm(key:ScanOwner) {
        val next=FishScanResultHandoff.lookup(key.session,key.attempt,key.image,key.sha,key.version)
        if(key!=captured || next==null || next===frame) { stale++; trace("REJECTED"); return }
        armed++
        armedAt=android.os.SystemClock.uptimeMillis()
        fields.clear()
        lastClaim=null
        inkFrame=null
        frame=next
        trace("PUBLISHED")
    }

    fun resultDrawn(received:FishScanResultHandoff.Frame,width:Int,height:Int) {
        if(frame!==received || lastClaim!==received || inkFrame!==received) return
        if (NaturalCapture.transferRemaining(armedAt,android.os.SystemClock.uptimeMillis())==0L) {
            stale++
            return
        }
        if(window.width!=width || window.height!=height) { stale++; return }
        if(received.visual!=null && fields["title"]?.epoch!=received.visual.epoch) return
        confirmed++
        trace("RESULT_DRAWN")
        frame=null
        captured=null
        inkFrame=null
        lastClaim=null
    }

    @Composable
    fun cover(attempt:String?,result:Boolean):Modifier {
        val held=frame
        LaunchedEffect(result,held,attempt) {
            if (held!=null) {
                if (held.attemptId==attempt) {
                    // Recomposition and a route change cannot buy another 1500ms.
                    delay(NaturalCapture.transferRemaining(armedAt,android.os.SystemClock.uptimeMillis()))
                }
                if (held===frame) {
                    trace("NOT_CONFIRMED")
                    captured=null
                    inkFrame=null
                    lastClaim=null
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
