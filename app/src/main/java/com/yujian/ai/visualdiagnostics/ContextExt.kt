package com.yujian.ai.visualdiagnostics

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/** Walks ContextWrapper layers (Compose/LocalContext may be a ContextWrapper) to the Activity. */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.findActivity()
    else -> null
}
