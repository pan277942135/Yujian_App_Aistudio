package com.yujian.ai.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.yujian.ai.ui.home.aquaglass.AquaGlassAssets
import com.yujian.ai.ui.recognition.v3.SharedAquaGlassPlate

/** Shared Aqua Glass V6 environment behind the protected live preview and capture controls (B01). */
@Composable
internal fun CaptureFrostedBackground(modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext
    val current by produceState(SharedAquaGlassPlate.current(),app) {
        if (value == null) value = withContext(Dispatchers.IO) {
            runCatching {
                val options = BitmapFactory.Options().apply { inScaled = false }
                BitmapFactory.decodeResource(app.resources,AquaGlassAssets.cleanPlateV6,options)?.asImageBitmap()
            }.getOrNull()?.also(SharedAquaGlassPlate::register)
        }
    }
    Canvas(modifier.fillMaxSize()) {
        val camera = com.yujian.ai.ui.home.CaptureNavigationTransition
        val phase = if (camera.active.value) camera.position.value/540f else 0f
        if (camera.active.value && camera.fromEmptyHome.value) {
            if (com.yujian.ai.ui.recognition.v3.AquaWater.cameraLake(this, phase, camera.lakeAlpha())) return@Canvas
        }
        if (com.yujian.ai.ui.recognition.v3.AquaWater.camera(this,phase)) return@Canvas
        val plate = current ?: SharedAquaGlassPlate.current()
        if (plate != null) SharedAquaGlassPlate.drawCover(this,plate)
        else drawRect(Color(0xffe3fff8))
    }
}
