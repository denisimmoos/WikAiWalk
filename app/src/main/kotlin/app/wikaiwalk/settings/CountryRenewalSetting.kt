package app.wikaiwalk.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.Usage
import app.wikaiwalk.core.sights.CountryRenewal
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.SmallText

/** A guess for one country, from the length of Turkey's sources. */
internal val COUNTRY_PAGE = Usage(tokensIn = 9_500, tokensOut = 700)

/** How old the info about a country may get. "Write everything again" deletes nothing, so that something is there without internet. */
@Composable
internal fun CountryRenewalSetting(renewal: CountryRenewal, cost: String, writer: String, now: () -> Long, onChange: (CountryRenewal) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    /** What "Undo" brings back. */
    var before by rememberSaveable { mutableStateOf<Long?>(null) }
    NumberSlider(stringResource(R.string.country_days, renewal.days), renewal.days, CountryRenewal.DAYS) { onChange(renewal.copy(days = it)) }
    SmallText(stringResource(R.string.country_days_text))
    Text(
        stringResource(R.string.country_cost, cost, writer),
        Modifier.fillMaxWidth().background(Brand.YellowSoft, MaterialTheme.shapes.medium).padding(horizontal = 14.dp, vertical = 10.dp),
        style = MaterialTheme.typography.bodyMedium,
    )
    BigButton(
        stringResource(R.string.country_all_again),
        {
            before = renewal.sinceMillis
            onChange(renewal.copy(sinceMillis = now()))
        },
        Modifier.fillMaxWidth(), color = Brand.RedSoft, textColor = Brand.RedText, enabled = before == null,
    )
    before?.let { earlier ->
        Row(
            Modifier.fillMaxWidth().background(Brand.Navy, MaterialTheme.shapes.medium).padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.country_all_again_done), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, color = Color.White, style = MaterialTheme.typography.bodyMedium)
            TextButton({
                before = null
                onChange(renewal.copy(sinceMillis = earlier))
            }) { Text(stringResource(R.string.undo), color = Brand.Yellow, style = MaterialTheme.typography.titleSmall) }
        }
    }
    TextButton({ onChange(renewal.copy(days = CountryRenewal.USUAL_DAYS)) }, enabled = renewal.days != CountryRenewal.USUAL_DAYS) { Text(stringResource(R.string.country_days_usual, CountryRenewal.USUAL_DAYS)) }
}
