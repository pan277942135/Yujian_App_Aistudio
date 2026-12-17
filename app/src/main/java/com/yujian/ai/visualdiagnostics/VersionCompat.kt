package com.yujian.ai.visualdiagnostics

import android.graphics.Bitmap
import android.os.Build

/** Bitmap color-space access only exists on API 26+; API 24/25 report an explicit marker. */
fun bitmapColorSpaceName(bitmap: Bitmap): String? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        bitmap.colorSpace?.name
    } else {
        "UNSUPPORTED_BELOW_API_26"
    }
