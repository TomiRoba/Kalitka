package io.github.tomiroba.kalitka.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.tomiroba.kalitka.R
import io.github.tomiroba.kalitka.app
import io.github.tomiroba.kalitka.core.AppState
import io.github.tomiroba.kalitka.core.canPlan
import io.github.tomiroba.kalitka.core.cancelDayOff
import io.github.tomiroba.kalitka.core.isDayOff
import io.github.tomiroba.kalitka.core.planDayOff
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

@Composable
fun DayOffPanel(state: AppState, today: LocalDate) {
    val store = LocalContext.current.app.store
    var choosing by rememberSaveable { mutableStateOf(false) }
    Panel {
        Text(stringResource(R.string.day_off), style = Type.heading)
        Text(stringResource(R.string.day_off_text), Modifier.padding(top = 2.dp), style = Type.small, color = Palette.muted)
        if (state.isDayOff(today)) Text(stringResource(R.string.day_off_today), Modifier.padding(top = 12.dp), color = Palette.gold)
        for (day in state.daysOff.filter { it > today.toEpochDay() }) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(fullDate(LocalDate.ofEpochDay(day)), Modifier.weight(1f), color = Palette.gold)
            QuietButton(stringResource(R.string.day_off_cancel)) { store.update { it.cancelDayOff(day, today) } }
        }
        if (choosing) {
            for (month in listOf(YearMonth.from(today), YearMonth.from(today).plusMonths(1))) {
                if (state.canPlan(month.atEndOfMonth(), today)) Month(state, month, today) { day ->
                    store.update { it.planDayOff(day, today) }
                    choosing = false
                }
            }
        }
        QuietButton(stringResource(if (choosing) R.string.close else R.string.day_off_pick), flush, color = Palette.sage) { choosing = !choosing }
    }
}

@Composable
private fun Month(state: AppState, month: YearMonth, today: LocalDate, onPick: (LocalDate) -> Unit) = Column(Modifier.padding(top = 16.dp)) {
    Text(
        month.month.getDisplayName(TextStyle.FULL_STANDALONE, LocalConfiguration.current.locales[0]).replaceFirstChar { it.titlecase() },
        Modifier.padding(bottom = 8.dp),
    )
    Row { for (d in 1..7) Text(dayName(d), Modifier.weight(1f), style = Type.small, color = Palette.muted, textAlign = TextAlign.Center, maxLines = 1) }
    val before = month.atDay(1).dayOfWeek.value - 1
    for (week in (List(before) { null } + (1..month.lengthOfMonth()).map(month::atDay)).chunked(7)) Row {
        for (day in week) if (day == null) Spacer(Modifier.weight(1f)) else {
            val chosen = state.isDayOff(day)
            val free = state.canPlan(day, today)
            val spoken = fullDate(day)
            Box(
                Modifier.weight(1f).aspectRatio(1f).padding(3.dp).clip(CircleShape).background(if (chosen) Palette.sage else Color.Transparent)
                    .selectable(chosen, free, Role.RadioButton) { onPick(day) },
                Alignment.Center,
            ) {
                Text(
                    "${day.dayOfMonth}", Modifier.semantics { contentDescription = spoken }, style = Type.small,
                    color = if (chosen) Palette.ink else if (free) Palette.cream else Palette.muted.copy(alpha = 0.45f),
                )
            }
        }
        repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
    }
}
