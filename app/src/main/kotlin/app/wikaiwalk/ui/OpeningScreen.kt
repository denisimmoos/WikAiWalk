package app.wikaiwalk.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import kotlinx.coroutines.delay

/** Logo and slogan, which fade into the app behind them. A tap skips them. */
@Composable
fun OpeningScreen(onEnd: () -> Unit) {
    val context = LocalContext.current
    val visible = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        delay(SHOWN_MILLIS)
        // Zero when the user wants no movement on this phone.
        val pace = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        if (pace > 0) visible.animateTo(0f, tween(FADING_MILLIS))
        onEnd()
    }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = visible.value }
            .background(Color.White)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = stringResource(R.string.opening_skip), onClick = onEnd),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(R.drawable.logo),
            contentDescription = stringResource(R.string.opening_logo),
            Modifier.padding(32.dp).widthIn(max = 420.dp).fillMaxWidth(),
        )
    }
}

private const val SHOWN_MILLIS = 2600L
private const val FADING_MILLIS = 900
