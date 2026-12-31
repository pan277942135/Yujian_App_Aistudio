package com.yujian.ai.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.recognition.result.components.R
import com.yujian.ai.ui.recognition.result.*

/**
 * Supplied only by an authorized, privacy-initialized app integration.
 * One composition per sheet. Bind the SDK lifecycle to that composition.
 * Keep the geographic center and attribution visible on resize, zoom and layer changes.
 * Report only user pans/taps (not programmatic moves) in increasing gesture order.
 * Never pass SDK GCJ02 points to SystemPlaces.
 */
interface PlaceMapHost {
    val places: PlaceProvider
    val satelliteAvailable: Boolean
    val loaded: Boolean
    @Composable fun Map(
        modifier: Modifier, target: PlacePoint?, device: PlacePoint?, satellite: Boolean,
        onMoving: (Long) -> Unit, onIdle: (Long, PlacePoint) -> Unit, onFailure: () -> Unit,
    )
    fun zoomBy(levels: Int)
    fun close()
}

val LocalPlaceMapFactory = staticCompositionLocalOf<(() -> PlaceMapHost?)?> { null }

internal val LocationInk = Color(0xff093f41)
internal val LocationSub = Color(0xff46716f)

@Composable
internal fun LocationMap(
    host: PlaceMapHost?, height: Dp, expanded: Boolean, moving: Boolean, target: PlacePoint?,
    device: PlacePoint?, onMoving: (Long) -> Unit, onIdle: (Long, PlacePoint) -> Unit,
    onFailure: () -> Unit, needsConsent: Boolean, canRetry: Boolean, retry: () -> Unit, manual: () -> Unit, recenter: (() -> Unit)?,
) {
    var satellite by remember(host) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()
        // A verticalScroll child has no maximum height. The SDK surface needs
        // a finite viewport before its first onSurfaceTextureAvailable.
        .then(if (host == null) Modifier else Modifier.height(height)).clip(RoundedCornerShape(16.dp))
        .background(Color(0xbaffffff)).testTag("location-map"), contentAlignment = Alignment.Center) {
        if (host == null) {
            Column(Modifier.padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (needsConsent) {
                    val uri = androidx.compose.ui.platform.LocalUriHandler.current
                    Text("使用高德地图将向高德提供设备信息、搜索词和选点。读取设备位置需另行授权。", color = LocationSub,
                        fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(horizontal = 16.dp))
                    TextButton({ uri.openUri("https://lbs.amap.com/pages/privacy/3") }) {
                        Text("高德地图开放平台隐私权政策", color = LocationInk)
                    }
                } else Text(if (canRetry) "地图加载失败，请检查网络或手动填写" else "本版本未配置地图，可搜索或手动填写", color = LocationSub, fontSize = 14.sp)
                Row {
                    if (needsConsent || canRetry) TextButton(onClick = retry) { Text(if (needsConsent) "同意并打开地图" else "重试", color = LocationInk) }
                    TextButton(onClick = manual, modifier = Modifier.testTag("location-write")) {
                        Text("手动填写", color = LocationInk)
                    }
                }
            }
        } else {
            host.Map(Modifier.fillMaxSize(), target, device, satellite, onMoving, onIdle, onFailure)
            if (!host.loaded) {
                Text("地图加载中…", Modifier.background(Color.White).padding(8.dp), color = LocationInk)
                return@Box
            }
            val lift by animateDpAsState(if (moving) 10.dp else 0.dp, tween(150), label = "pin")
            if (!moving && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                val pulse = rememberInfiniteTransition(label = "location ring")
                val phase by pulse.animateFloat(0f, 1f,
                    infiniteRepeatable(tween(2000, easing = LinearEasing)), label = "location pulse")
                Canvas(Modifier.size(68.dp, 40.dp)) {
                    repeat(2) { i ->
                        val t = (phase + i * .5f) % 1f
                        val radius = size.width * (.11f + .38f * t)
                        drawOval(Color.White.copy(alpha = .65f * (1f - t)),
                            topLeft = androidx.compose.ui.geometry.Offset(center.x - radius, center.y - radius * .55f),
                            size = androidx.compose.ui.geometry.Size(radius * 2, radius * 1.1f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                    }
                }
            }
            // Vector tip is at y=34 in a 36 dp viewport.
            Image(painterResource(R.drawable.yj_loc31_pin), "选点",
                Modifier.size(28.dp,36.dp).offset(y = -16.dp - lift))
            if (host.satelliteAvailable) {
                TextButton({ satellite = !satellite }, Modifier.align(Alignment.TopEnd)
                    .padding(6.dp).background(Color.White, RoundedCornerShape(12.dp))) {
                    Image(painterResource(R.drawable.yj_loc31_layers), null, Modifier.size(18.dp))
                    Text(if (satellite) "标准" else "卫星", color = LocationInk)
                }
            }
            if (expanded) Column(Modifier.align(Alignment.CenterStart).padding(6.dp)
                .background(Color.White, RoundedCornerShape(14.dp))) {
                for (step in listOf(1, -1)) IconButton({ host.zoomBy(step) }) {
                    Text(if (step > 0) "+" else "−", color = LocationInk, fontSize = 22.sp)
                }
            }
        }
        if (host?.loaded == true && recenter != null) IconButton(recenter, Modifier.align(Alignment.BottomEnd)
            .padding(6.dp).testTag("location-recenter")) {
            Box(Modifier.size(36.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.yj_loc31_recenter), stringResource(R.string.yj_loc31_recenter),
                    Modifier.size(22.dp))
            }
        }
    }
}
