package app.wikaiwalk.sound

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.Sound
import app.wikaiwalk.photo.ShownPhoto
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.BottomSheet
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.InfoBox
import app.wikaiwalk.ui.LimitedFont
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.Tick
import app.wikaiwalk.ui.TitledSheet
import app.wikaiwalk.ui.momentText

/** For example "1:05". */
internal fun lengthText(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)

/** Bars, each from 0 to 100. The first ones, up to [done], are in the strong [color]. */
@Composable
private fun Wave(bars: List<Int>, color: Color, modifier: Modifier, rest: Color = color, done: Float = 1f, places: Int = bars.size) = Spacer(
    modifier.drawBehind {
        val step = size.width / places.coerceAtLeast(1)
        val width = (step * 0.5f).coerceAtMost(4.dp.toPx())
        for ((index, bar) in bars.withIndex()) {
            val height = (size.height * bar / 100).coerceAtLeast(width)
            drawRoundRect(
                if (index < done * bars.size) color else rest,
                Offset(index * step, (size.height - height) / 2), Size(width, height), CornerRadius(width / 2),
            )
        }
    },
)

/** Lies over every page while the microphone is on. A tap beside it keeps the sound, so that nothing is lost by mistake. */
@Composable
fun RecordingSheet(recording: Recording, onKeep: () -> Unit, onThrowAway: () -> Unit) = BottomSheet(onKeep) {
    val view = LocalView.current
    // With a dark screen, Android would give no more sound.
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    Text(stringResource(R.string.sound_recording), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(14.dp).background(Brand.Red, CircleShape))
        Text(lengthText(recording.seconds), style = MaterialTheme.typography.headlineMedium)
        Wave(recording.wave, Brand.Red, Modifier.weight(1f).height(36.dp), places = 36)
    }
    SmallText(stringResource(R.string.sound_recording_text))
    InfoBox(R.drawable.ic_microphone, stringResource(R.string.sound_still), stringResource(R.string.sound_still_text), Brand.Card, Brand.Navy)
    BigButton(stringResource(R.string.sound_keep), onKeep, Modifier.fillMaxWidth().padding(top = 6.dp), Brand.Red, Color.White)
    TextButton(onThrowAway, Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.sound_throw_away)) }
}

@Composable
fun SoundProblemSheet(problem: SoundProblem, onSettings: () -> Unit, onClose: () -> Unit) = TitledSheet(stringResource(problem.title), onClose) {
    Message(
        stringResource(problem.title), stringResource(problem.text),
        if (problem.needsSettings) MessageAction(stringResource(R.string.sound_open_settings), onSettings) else null,
    )
    BigButton(stringResource(R.string.understood), onClose, Modifier.fillMaxWidth().padding(top = 6.dp), Brand.Yellow, Brand.Navy)
}

/** Below a photo on its dark page. */
@Composable
fun SoundBar(sound: Sound, playing: Playing?, onToggle: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) =
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.DarkButton, contentColor = Color.White) {
        Row(Modifier.padding(start = 8.dp, end = 2.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            PlayButton(playing != null, onToggle)
            val done = if (playing == null) 1f else playing.seconds.toFloat() / sound.seconds.coerceAtLeast(1)
            Wave(sound.wave.ifEmpty { List(SoundViewModel.PARTS) { 20 } }, Brand.You, Modifier.weight(1f).height(32.dp), rest = Brand.SecondText, done = done)
            LimitedFont {
                Text(
                    if (playing == null) lengthText(sound.seconds) else stringResource(R.string.sound_position, lengthText(playing.seconds), lengthText(sound.seconds)),
                    color = Brand.DarkText, style = MaterialTheme.typography.bodySmall,
                )
            }
            RoundButton(R.drawable.ic_delete, stringResource(R.string.sound_remove), onRemove, color = Color.Transparent, iconColor = Brand.DarkText)
        }
    }

@Composable
private fun PlayButton(isPlaying: Boolean, onToggle: () -> Unit) = RoundButton(
    if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play, stringResource(if (isPlaying) R.string.sound_stop else R.string.sound_play), onToggle, color = Brand.Blue,
)

/** On a small photo in a list. */
@Composable
fun SoundMark(sound: Sound, modifier: Modifier) {
    val label = stringResource(R.string.sound_mark, lengthText(sound.seconds))
    LimitedFont {
        Row(
            modifier.background(Brand.Navy.copy(alpha = 0.88f), CircleShape).padding(start = 6.dp, end = 8.dp, top = 2.dp, bottom = 2.dp).semantics(mergeDescendants = true) { contentDescription = label },
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_voice), contentDescription = null, Modifier.size(14.dp), tint = Color.White)
            Text(lengthText(sound.seconds), color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** One sound that can go along, or not. It can be heard before. */
@Composable
fun SoundChoice(photo: Photo, title: String, thumbnail: suspend (Photo) -> ShownPhoto, isTicked: Boolean, isPlaying: Boolean, onTick: () -> Unit, onToggle: () -> Unit) {
    val sound = photo.sound ?: return
    Surface(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = if (isTicked) Brand.BlueSoft else Color.White, contentColor = Brand.Text,
        border = if (isTicked) BorderStroke(2.dp, Brand.Blue) else BorderStroke(1.dp, Brand.Line),
    ) {
        Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val shown by produceState(ShownPhoto(), photo.address) { value = thumbnail(photo) }
            val label = stringResource(if (isPlaying) R.string.sound_stop else R.string.sound_play)
            Box(
                Modifier.size(54.dp).clip(MaterialTheme.shapes.small).background(Brand.Bubble).clickable(role = Role.Button, onClick = onToggle).semantics { contentDescription = label },
                Alignment.Center,
            ) {
                shown.picture?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                Box(Modifier.size(32.dp).background(Color.White, CircleShape), Alignment.Center) {
                    Icon(painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play), contentDescription = null, Modifier.size(18.dp), tint = Brand.Navy)
                }
            }
            Row(
                Modifier.weight(1f).toggleable(isTicked, role = Role.Checkbox) { onTick() }.padding(start = 12.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    SmallText(stringResource(R.string.sound_when, momentText(sound.recordedAtMillis), lengthText(sound.seconds)))
                }
                Tick(isTicked, Modifier, Color.White, Brand.FieldBorder)
            }
        }
    }
}
