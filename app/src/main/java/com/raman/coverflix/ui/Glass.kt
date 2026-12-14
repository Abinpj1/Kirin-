package com.raman.coverflix.ui

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider

/** Quiet frosted material: a translucent tint and a hairline edge, no sheen. */
fun Modifier.glass(shape: Shape, alpha: Float = 0.62f): Modifier = composed {
    background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha), shape)
        .border(0.5.dp, Color.White.copy(alpha = 0.10f), shape)
}

/** Blurs what is behind the current dialog window. False where the device can't, so callers stay opaque. */
@Composable
fun dialogBackdropBlur(): Boolean {
    if (Build.VERSION.SDK_INT < 31) return false
    val context = LocalContext.current
    val on = remember { context.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled }
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    val radius = with(LocalDensity.current) { 28.dp.roundToPx() }
    SideEffect {
        if (on && window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.also { it.blurBehindRadius = radius }
        }
    }
    return on && window != null
}
