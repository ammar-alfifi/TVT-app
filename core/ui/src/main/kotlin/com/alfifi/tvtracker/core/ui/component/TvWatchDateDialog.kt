package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.formatLongDate
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.ui.R
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * The app's one watch-date picker. The chosen day is stored at local noon so it displays as the
 * same date across DST, and past days are allowed on purpose: that is how previously watched
 * content is recorded.
 *
 * The month grid is drawn here instead of using Material3's DatePicker: under the app's Arabic
 * locale that picker dropped the opening days of a month whose first week was partial (December
 * 2026 started on the 5th, hiding the 1st–4th). This grid always paints every day of the month,
 * with Western digits and an explicit month header; both the details screen and the watch log use
 * this same dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod") // one dialog: header fields, checkbox and calendar in reading order
fun TvWatchDateDialog(
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    initialMillis: Long? = null,
    title: String? = null,
    description: String? = null,
    dismissLabel: String? = null,
    checkboxLabel: String? = null,
    checkboxChecked: Boolean = false,
    onCheckboxChange: ((Boolean) -> Unit)? = null,
) {
    val initialDate = remember(initialMillis) {
        (initialMillis?.takeIf { it > 0L } ?: System.currentTimeMillis()).toLocalDate()
    }
    var selectedEpochDay by rememberSaveable(initialDate) {
        mutableLongStateOf(initialDate.toEpochDay())
    }
    var shownYear by rememberSaveable(initialDate) { mutableIntStateOf(initialDate.year) }
    var shownMonth by rememberSaveable(initialDate) { mutableIntStateOf(initialDate.monthValue) }
    val selectedDate = LocalDate.ofEpochDay(selectedEpochDay)
    // The confirm action reads the checkbox through an updated state: the dialog's buttons are
    // built outside the content lambda, and a stale capture would confirm the old value.
    val checkedNow by rememberUpdatedState(checkboxChecked)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(selectedDate.toLocalNoonMillis())
                    onDismiss()
                },
            ) {
                Text(text = confirmLabel)
            }
        },
        dismissButton = if (dismissLabel != null) {
            {
                TextButton(onClick = onDismiss) {
                    Text(text = dismissLabel)
                }
            }
        } else {
            null
        },
    ) {
        Column {
            title?.takeIf { it.isNotBlank() }?.let { heading ->
                Text(
                    text = heading,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = TvSpacing.lg, vertical = TvSpacing.xs),
                )
            }
            description?.takeIf { it.isNotBlank() }?.let { body ->
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = TvSpacing.lg),
                )
            }
            if (checkboxLabel != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = checkedNow,
                            role = Role.Checkbox,
                            onValueChange = { onCheckboxChange?.invoke(it) },
                        )
                        .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs),
                ) {
                    Checkbox(
                        checked = checkedNow,
                        onCheckedChange = null,
                    )
                    Text(
                        text = checkboxLabel,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            WatchDateCalendar(
                shownMonth = YearMonth.of(shownYear, shownMonth),
                selectedDate = selectedDate,
                onSelect = { selectedEpochDay = it.toEpochDay() },
                onMonthChange = { month ->
                    shownYear = month.year
                    shownMonth = month.monthValue
                },
            )
        }
    }
}

@Composable
@Suppress("LongMethod") // the month header, weekday line and grid live in one layout
private fun WatchDateCalendar(
    shownMonth: YearMonth,
    selectedDate: LocalDate,
    onSelect: (LocalDate) -> Unit,
    onMonthChange: (YearMonth) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val displayLocale = remember(locale.language) {
        if (locale.language == "ar") Locale.forLanguageTag("ar") else Locale.ENGLISH
    }
    val firstDay = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val monthLabel = remember(shownMonth, displayLocale) {
        MONTH_YEAR.withLocale(displayLocale.withWesternDigits()).format(shownMonth)
    }
    val today = remember { LocalDate.now() }
    val cells = remember(shownMonth, firstDay) { calendarCells(shownMonth, firstDay) }
    // Explicit one-letter labels: the platform's NARROW Arabic names collapse to «ا» on this
    // device, leaving seven identical weekday headers.
    val weekdayLabels = (0..6).map { offset ->
        stringResource(dayOfWeekLabelRes(firstDay.plus(offset.toLong())))
    }
    Column(modifier = Modifier.padding(horizontal = TvSpacing.sm)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { onMonthChange(shownMonth.minusMonths(1)) }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.date_dialog_previous_month),
                )
            }
            Text(
                text = monthLabel,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            IconButton(onClick = { onMonthChange(shownMonth.plusMonths(1)) }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.date_dialog_next_month),
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            weekdayLabels.forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(vertical = TvSpacing.xxs),
                )
            }
        }
        cells.chunked(DAYS_PER_WEEK).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    if (date == null) {
                        Box(modifier = Modifier.weight(1f).height(DAY_CELL_HEIGHT))
                    } else {
                        CalendarDayCell(
                            date = date,
                            selected = date == selectedDate,
                            today = date == today,
                            displayLocale = displayLocale,
                            onClick = { onSelect(date) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    selected: Boolean,
    today: Boolean,
    displayLocale: Locale,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = remember(date, displayLocale) { formatLongDate(date, displayLocale) }
    Box(
        modifier = modifier
            .height(DAY_CELL_HEIGHT)
            .semantics {
                contentDescription = description
                this.selected = selected
            }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val shape = CircleShape
        Box(
            modifier = Modifier
                .size(CELL_DIAMETER)
                .clip(shape)
                .then(
                    when {
                        selected -> Modifier.background(MaterialTheme.colorScheme.primary)
                        today -> Modifier.border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline,
                            shape = shape,
                        )
                        else -> Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

/**
 * The 5 or 6 rows of [month], starting on [firstDay]. A day outside the month is null (an empty
 * cell), so a partial first week keeps its in-month days instead of dropping the whole row.
 */
internal fun calendarCells(month: YearMonth, firstDay: DayOfWeek): List<LocalDate?> {
    val first = month.atDay(1)
    val leading = (first.dayOfWeek.value - firstDay.value + DAYS_PER_WEEK) % DAYS_PER_WEEK
    val gridStart = first.minusDays(leading.toLong())
    val daysInMonth = month.lengthOfMonth()
    val totalCells = ((leading + daysInMonth + DAYS_PER_WEEK - 1) / DAYS_PER_WEEK) * DAYS_PER_WEEK
    return List(totalCells) { index ->
        val date = gridStart.plusDays(index.toLong())
        if (date.month == month.month) date else null
    }
}

private fun Long.toLocalDate(): LocalDate =
    Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

private fun LocalDate.toLocalNoonMillis(): Long =
    atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

private fun dayOfWeekLabelRes(day: DayOfWeek): Int = when (day) {
    DayOfWeek.MONDAY -> R.string.date_day_mon
    DayOfWeek.TUESDAY -> R.string.date_day_tue
    DayOfWeek.WEDNESDAY -> R.string.date_day_wed
    DayOfWeek.THURSDAY -> R.string.date_day_thu
    DayOfWeek.FRIDAY -> R.string.date_day_fri
    DayOfWeek.SATURDAY -> R.string.date_day_sat
    DayOfWeek.SUNDAY -> R.string.date_day_sun
}

private val MONTH_YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
private const val DAYS_PER_WEEK = 7
private val DAY_CELL_HEIGHT = 48.dp
private val CELL_DIAMETER = 40.dp
