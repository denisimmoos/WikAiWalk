package app.wikaiwalk.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import app.wikaiwalk.core.places.Names
import app.wikaiwalk.core.wiki.Article

/** The names that the user has given to places. */
val LocalNames = compositionLocalOf { Names() }

/** As the user calls it, or else its title. */
@Composable
fun Article.name(): String = LocalNames.current.of(this)
