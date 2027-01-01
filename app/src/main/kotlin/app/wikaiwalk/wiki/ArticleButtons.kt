package app.wikaiwalk.wiki

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.ReadArticle
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton

/** One button, which opens and closes the list of the [articles] that were found. So the text above it stays in view (Denis). [about] is what they were found for. */
@Composable
fun FoundArticles(about: String, articles: List<ReadArticle>, heard: Set<String>, onTell: (ReadArticle) -> Unit, onOpen: (ReadArticle) -> Unit) {
    var isOpen by rememberSaveable(about) { mutableStateOf(false) }
    var isTapped by remember(about) { mutableStateOf(false) }
    val list = remember { BringIntoViewRequester() }
    // It opens below the edge of a small panel.
    LaunchedEffect(isOpen) { if (isOpen && isTapped) list.bringIntoView() }
    Column(Modifier.bringIntoViewRequester(list), Arrangement.spacedBy(8.dp)) {
        Pill(pluralStringResource(if (isOpen) R.plurals.topics_hide else R.plurals.topics_found, articles.size, articles.size), {
            isTapped = true
            isOpen = !isOpen
        }, color = Brand.YellowSoft)
        if (isOpen) ArticleButtons(articles, heard, onTell, onOpen)
    }
}

/** Other articles that the guide can tell, each with a small button that opens it in Wikipedia. Many of them scroll in a box of their own. [heard] has the keys of those with a tick. */
@Composable
private fun ArticleButtons(articles: List<ReadArticle>, heard: Set<String>, onTell: (ReadArticle) -> Unit, onOpen: (ReadArticle) -> Unit) {
    if (articles.size <= MOST_WITHOUT_BOX) {
        return Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (one in articles) ArticleButton(one, one.article?.key in heard, onTell, onOpen) }
    }
    val scroll = rememberScrollState()
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.heightIn(max = BOX).border(1.5.dp, Brand.Track, shape).clip(shape)
            .drawWithContent {
                drawContent()
                if (scroll.maxValue <= 0) return@drawWithContent
                val fade = 34.dp.toPx()
                // More comes below.
                if (scroll.value < scroll.maxValue) {
                    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0f), Color.White), size.height - fade, size.height), Offset(0f, size.height - fade), Size(size.width, fade))
                }
                val room = size.height - 20.dp.toPx()
                val bar = room * size.height / (size.height + scroll.maxValue)
                val top = 10.dp.toPx() + (room - bar) * scroll.value / scroll.maxValue
                drawRoundRect(Brand.Grip, Offset(size.width - 9.dp.toPx(), top), Size(4.dp.toPx(), bar), CornerRadius(2.dp.toPx()))
            }
            .verticalScroll(scroll).padding(start = 8.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
        Arrangement.spacedBy(8.dp),
    ) { for (one in articles) ArticleButton(one, one.article?.key in heard, onTell, onOpen) }
}

@Composable
private fun ArticleButton(article: ReadArticle, isHeard: Boolean, onTell: (ReadArticle) -> Unit, onOpen: (ReadArticle) -> Unit) = Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val heard = stringResource(R.string.places_heard)
    Surface(
        { onTell(article) },
        Modifier.weight(1f).minimumInteractiveComponentSize().semantics { if (isHeard) stateDescription = heard },
        shape = RoundedCornerShape(22.dp),
        color = if (isHeard) Brand.Bubble else Brand.YellowSoft,
        contentColor = Brand.Navy,
    ) {
        Row(Modifier.heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(painterResource(if (isHeard) R.drawable.ic_check else R.drawable.ic_listen), contentDescription = null, Modifier.size(20.dp))
            Text(article.title, style = MaterialTheme.typography.titleSmall)
        }
    }
    RoundButton(R.drawable.ic_website, stringResource(R.string.topic_open, article.title), { onOpen(article) }, color = Brand.Bubble, iconColor = Brand.Navy)
}

private const val MOST_WITHOUT_BOX = 3

/** The fourth button is cut, so that everybody sees that there is more. */
private val BOX = 238.dp
