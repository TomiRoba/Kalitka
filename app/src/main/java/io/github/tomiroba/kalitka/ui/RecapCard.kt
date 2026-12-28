package io.github.tomiroba.kalitka.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tomiroba.kalitka.R
import io.github.tomiroba.kalitka.core.Recap
import java.time.format.TextStyle

@Composable
fun RecapCard(recap: Recap, onClose: () -> Unit) = Panel {
    Text(stringResource(R.string.recap), style = Type.heading)
    Text(duration((recap.phone / 60_000).toInt()), Modifier.padding(top = 10.dp), style = Type.title)
    Text(stringResource(R.string.recap_total, duration((recap.perDay / 60_000).toInt())), style = Type.small, color = Palette.muted)

    val name = recap.best.date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, LocalConfiguration.current.locales[0]).replaceFirstChar { it.titlecase() }
    val phone = duration((recap.best.phone / 60_000).toInt())
    // Without rules both numbers are the same.
    val time = if (recap.best.counted == recap.best.phone) phone else stringResource(R.string.recap_best_time, duration((recap.best.counted / 60_000).toInt()), phone)
    Fact(stringResource(R.string.recap_best), name, time)
    when {
        recap.requests == 0 -> Fact(stringResource(R.string.journal), stringResource(R.string.recap_quiet), null)
        recap.reason == null -> Fact(stringResource(R.string.journal), stringResource(R.string.recap_varied), null)
        else -> Fact(stringResource(R.string.recap_reason), stringResource(R.string.quoted, recap.reason), pluralStringResource(R.plurals.times, recap.times, recap.times))
    }
    QuietButton(stringResource(R.string.close), flush.padding(top = 8.dp), color = Palette.sage, onClick = onClose)
}

@Composable
private fun Fact(title: String, text: String, note: String?) = Column(Modifier.padding(top = 16.dp)) {
    Text(title, style = Type.small, color = Palette.muted)
    Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (note != null) Text(note, style = Type.small, color = Palette.muted)
}
