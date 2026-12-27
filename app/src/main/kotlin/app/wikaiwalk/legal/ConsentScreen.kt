package app.wikaiwalk.legal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.CheckCard
import app.wikaiwalk.ui.GuideHeading
import app.wikaiwalk.ui.SmallText

/** Before anything else, once on every phone. */
@Composable
fun ConsentScreen(facts: LegalFacts, onContinue: () -> Unit) {
    var isAdult by rememberSaveable { mutableStateOf(false) }
    var topic by rememberSaveable { mutableStateOf<LegalTopic?>(null) }
    topic?.let { return LegalScreens(facts, { topic = null }, first = it) }
    Column(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 16.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            GuideHeading(stringResource(R.string.consent_title))
            Text(stringResource(R.string.consent_text))
            CheckCard(stringResource(R.string.consent_age), "", isAdult) { isAdult = it }
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 14.dp)) {
            SmallText(stringResource(R.string.consent_terms))
            Row {
                for (each in listOf(LegalTopic.Terms, LegalTopic.Privacy)) TextButton({ topic = each }) { Text(stringResource(each.title), color = Brand.BlueText) }
            }
            BigButton(stringResource(R.string.start_continue), onContinue, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy, enabled = isAdult)
        }
    }
}

/** Small, wherever the user chooses who listens. */
@Composable
fun MinorsNotice() = SmallText(stringResource(R.string.minors))
