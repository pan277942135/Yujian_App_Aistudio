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
    private var lastArmed:ScanOwner?=null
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
        if(value.epoch==frame?.visual?.epoch && value.bounds.isFinite &&
            !value.bounds.isEmpty && value.alpha>0f) fields[value.id]=value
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
        if(key!=captured || next==null || next===frame || lastArmed==key ||
            next.viewportHeightPx>0 && next.viewportHeightPx.toInt()!=window.height ||
            next.displayPlan?.viewportWidthPx?.toInt()?.let { it!=window.width }==true ||
            next.visual?.let { it.photoIdentity!=key.image || it.photoVersion!=key.version || it.overlayOwnsInk }==true) {
            stale++
            trace("REJECTED")
            return
        }
        lastArmed=key
        armed++
        armedAt=android.os.SystemClock.uptimeMillis()
        fields.clear()
        lastClaim=null
        inkFrame=null
        frame=next
        V131.note(key.attempt,"timer.transfer" to "armedUptimeMs=$armedAt limitMs=1500")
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
        val prior=received.visual
        val title=fields["title"]
        if (prior!=null && (title==null || !prior.safe.overlaps(title.bounds) ||
                !prior.ink.overlaps(title.bounds))) { stale++; return }
        received.attemptId?.let { key ->
            V131.mark(key,"resultCanvas")
            V131.note(key,"transfer" to "RESULT_DRAWN","timer.transfer.end" to "ACK@${android.os.SystemClock.uptimeMillis()}",
                "resultCanvas" to "epoch=${prior?.epoch} viewport=${width}x$height title=${title?.bounds} baseline=${title?.baseline}",
                "expectedHero" to received.displayPlan?.heroRect,"expectedSeamPx" to received.water?.seamYPx,
                "resultFields" to fields.values.joinToString { it.id+"="+it.bounds },
                "firstScreen" to "UNKNOWN")
        }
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
                    held.attemptId?.let { key ->
                        val reason=if (held.attemptId==attempt) "TIMEOUT" else "OWNER_CHANGED"
                        V131.note(key,"transfer" to "NOT_CONFIRMED",
                            "timer.transfer.end" to "$reason@${android.os.SystemClock.uptimeMillis()}")
                    }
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
            // A title/ink observation from a previous draw cannot confirm this frame.
            if (frame===held) {
                fields.clear()
                inkFrame=null
            }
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
