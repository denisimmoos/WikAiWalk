package app.wikaiwalk.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import app.wikaiwalk.R
import app.wikaiwalk.core.map.PictureZoom
import app.wikaiwalk.core.map.Pixels
import app.wikaiwalk.core.map.fitted

/** While it is open, the screen turns with the phone, also when the phone usually keeps it upright. */
val ImageBitmap.isWide get() = width > height

/** A whole picture, of a place or by the user, on a dark screen. Two fingers or two quick taps zoom in. The button or the way back closes it. */
@Composable
fun FullPicture(
    image: ImageBitmap,
    name: String,
    /** Below the name, such as author and licence. */
    note: String?,
    /** The same picture with more pixels. Until it is there, and without it, [image] stays. */
    sharp: suspend () -> ImageBitmap?,
    onClose: () -> Unit,
) = Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val view = LocalView.current
    SideEffect {
        // White signs of the phone on the dark screen.
        val bars = (view.parent as? DialogWindowProvider)?.window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
    }
    val shown by produceState(image) { sharp()?.let { value = it } }
    BoxWithConstraints(Modifier.fillMaxSize().background(Brand.Dark).clipToBounds()) {
        val screen = Pixels(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val picture = fitted(Pixels(image.width.toFloat(), image.height.toFloat()), screen)
        // A turned phone shows the whole picture again.
        var zoom by remember(screen) { mutableStateOf(PictureZoom()) }
        fun Offset.fromMiddle() = Pixels(x - screen.x / 2, y - screen.y / 2)
        Image(
            shown,
            name,
            Modifier.fillMaxSize()
                .pointerInput(screen) { detectTransformGestures { centre, pan, by, _ -> zoom = zoom.changed(by, centre.fromMiddle(), Pixels(pan.x, pan.y), screen, picture) } }
                .pointerInput(screen) { detectTapGestures(onDoubleTap = { zoom = zoom.tappedTwice(it.fromMiddle(), screen, picture) }) }
                .graphicsLayer {
                    scaleX = zoom.scale
                    scaleY = zoom.scale
                    translationX = zoom.moved.x
                    translationY = zoom.moved.y
                },
            contentScale = ContentScale.Fit,
        )
        // It would hide what the user wants to see closely.
        if (!zoom.isIn) Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brand.Dark.copy(alpha = 0.7f))
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(horizontal = 20.dp, vertical = if (screen.y > screen.x) 14.dp else 6.dp),
            Arrangement.spacedBy(3.dp),
        ) {
            // On a turned phone, a wide picture needs the room.
            if (screen.y > screen.x) Text(name, Modifier.semantics { heading() }, color = Color.White, style = MaterialTheme.typography.titleLarge)
            note?.let { Text(it, color = Brand.DarkText, style = MaterialTheme.typography.bodySmall) }
        }
        RoundButton(
            R.drawable.ic_close, stringResource(R.string.close), onClose,
            Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(top = 8.dp, end = 14.dp), color = Brand.DarkButton,
        )
    }
}
