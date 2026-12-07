@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import kotlinx.datetime.*

// Admin Hub → Shifts → Year (user, 2026-12-07: "make it by the year also; when it opens it shows all the months, I select one of
// the months and it opens"). The twelve months as small calendars; each day is tinted by how many people work it, today is the
// green of the shift on now (as everywhere on the page), the day the arrows are on has a green ring. A month opens in Month, a
// day opens its month with that day marked.

private val YearLine = Color(0xFFE6E6E9)
private val Ink = Color(0xFF18181B)
private val Muted = Color(0xFF71717A)
private val Faint = Color(0xFFA1A1AA)
private val EmptyDay = Color(0xFFF6F6F4)

/**
 * Year → month and back (user, 2026-12-07: "by the year, when you click it, it opens smoother, like from the year to the month"):
 * the month card and the month it opens share their bounds while one turns into the other, so the card grows into the month and
 * the month shrinks back into its card. [shared] and [visibility] come from the computer's calendar card; without them (phones,
 * renders) nothing changes.
 */
internal class MonthZoom(val shared: SharedTransitionScope, val visibility: AnimatedVisibilityScope)

internal val LocalMonthZoom = staticCompositionLocalOf<MonthZoom?> { null }

@Composable
internal fun Modifier.monthZoom(first: LocalDate): Modifier {
    val zoom = LocalMonthZoom.current ?: return this
    return with(zoom.shared) {
        this@monthZoom.sharedBounds(
            rememberSharedContentState("month-${first.year}-${first.month.number}"), zoom.visibility,
            enter = fadeIn(tween(280, delayMillis = 90)), exit = fadeOut(tween(220)),
            boundsTransform = BoundsTransform { _, _ -> tween(MonthZoomMillis, easing = FastOutSlowInEasing) }
        )
    }
}

internal const val MonthZoomMillis = 480

/** How green a day is: four steps from a few people to the busiest day of the year. */
private val HeatSteps = listOf(0.14f, 0.28f, 0.48f, 0.7f)

@Composable
internal fun YearOverview(
    year: Int, items: List<ShiftItem>, zone: TimeZone, today: LocalDate, focus: LocalDate?,
    onMonth: (LocalDate) -> Unit, onDay: (LocalDate) -> Unit
) {
    val kept = items.filter { it.status != "CANCELLED" }
    val byDay = kept.mapNotNull { item -> item.start.localDate(zone)?.let { it to item } }.groupBy({ it.first }, { it.second })
    val people = byDay.mapValues { (_, list) -> list.map { it.userId }.distinct().size }
    val busiest = people.values.maxOrNull() ?: 0

    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
        val columns = when { maxWidth >= 1080.dp -> 4; maxWidth >= 760.dp -> 3; maxWidth >= 470.dp -> 2; else -> 1 }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            HeatKey()
            (1..12).chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { m ->
                        val first = LocalDate(year, m, 1)
                        MonthCard(first, byDay, people, busiest, zone, today, focus, Modifier.weight(1f), { onMonth(first) }, onDay)
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Above the months: what the green means. */
@Composable
private fun HeatKey() {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        Text("People working", fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 11.5.sp, color = Muted, maxLines = 1)
        Spacer(Modifier.width(10.dp))
        Text("Less", fontFamily = Inter(), fontSize = 11.sp, color = Faint, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        (listOf(0f) + HeatSteps).forEach { a ->
            Box(Modifier.padding(horizontal = 2.dp).size(12.dp).clip(RoundedCornerShape(3.dp)).background(if (a == 0f) EmptyDay else Kit.Green.copy(alpha = a)))
        }
        Spacer(Modifier.width(6.dp))
        Text("More", fontFamily = Inter(), fontSize = 11.sp, color = Faint, maxLines = 1)
        Spacer(Modifier.width(16.dp))
        Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(LiveBrush))
        Spacer(Modifier.width(6.dp))
        Text("Today", fontFamily = Inter(), fontSize = 11.sp, color = Muted, maxLines = 1)
    }
}

/**
 * One month: its name (This month on today's), how many shifts and hours, and its days. Always six weeks high, so every card in a
 * row is the same height. Pointing at it gives a green frame and Open; a click opens it.
 */
@Composable
private fun MonthCard(
    first: LocalDate, byDay: Map<LocalDate, List<ShiftItem>>, people: Map<LocalDate, Int>, busiest: Int, zone: TimeZone, today: LocalDate,
    focus: LocalDate?, modifier: Modifier, onOpen: () -> Unit, onDay: (LocalDate) -> Unit
) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val last = first.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
    val thisMonth = today.year == first.year && today.month == first.month
    val past = last < today
    val monthShifts = byDay.filterKeys { it.year == first.year && it.month == first.month }.values.flatten()
    val minutes = monthShifts.sumOf { shiftMinutes(it) }
    val shape = RoundedCornerShape(12.dp)
    // Opening the year shows the month you're in.
    val here = remember { BringIntoViewRequester() }
    if (thisMonth) LaunchedEffect(first) { kotlinx.coroutines.delay(250); here.bringIntoView() }
    Column(
        modifier.monthZoom(first).then(if (thisMonth) Modifier.bringIntoViewRequester(here) else Modifier).clip(shape).background(Color.White)
            .border(if (hovered) 1.5.dp else 1.dp, if (hovered) Kit.Green.copy(alpha = 0.55f) else YearLine, shape)
            .hoverable(hover).clickable(onClick = onOpen).padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(first.month.name.lowercase().replaceFirstChar { it.uppercase() }, Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.Bold,
                fontSize = 15.sp, color = if (thisMonth) Kit.Green else Ink, maxLines = 1)
            when {
                hovered -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Open", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green, maxLines = 1)
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(16.dp), tint = Kit.Green)
                }
                thisMonth -> Text("This month", Modifier.clip(RoundedCornerShape(50)).background(Kit.Green).padding(horizontal = 8.dp, vertical = 2.dp),
                    fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 10.5.sp, color = Color.White, maxLines = 1)
            }
        }
        Text(
            when {
                monthShifts.isEmpty() -> if (past) "No shifts" else "Nothing planned yet"
                monthShifts.size == 1 -> "1 shift · ${hoursText(minutes)}"
                else -> "${monthShifts.size} shifts · ${hoursText(minutes)}"
            },
            fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 12.sp, color = if (monthShifts.isEmpty()) Faint else Muted, maxLines = 1
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEach { d ->
                    Text(d, Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = Faint, maxLines = 1,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            val start = first.weekStart()
            (0 until 6).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    (0 until 7).forEach { i ->
                        val day = start.plus(DatePeriod(days = week * 7 + i))
                        if (day.month == first.month) YearDay(day, people[day] ?: 0, busiest, today, focus, Modifier.weight(1f)) { onDay(day) }
                        else Spacer(Modifier.weight(1f).height(26.dp))
                    }
                }
            }
        }
    }
}

/** A day in a month card: its number on a square as green as the day is busy; today the live green, the arrows' day ringed. */
@Composable
private fun YearDay(day: LocalDate, people: Int, busiest: Int, today: LocalDate, focus: LocalDate?, modifier: Modifier, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val isToday = day == today
    val alpha = if (people == 0 || busiest == 0) 0f else HeatSteps[((people.toFloat() / busiest) * HeatSteps.size).toInt().coerceIn(1, HeatSteps.size) - 1]
    val shape = RoundedCornerShape(6.dp)
    val ringed = day == focus && !isToday
    val ring by androidx.compose.animation.core.animateFloatAsState(if (ringed) 1f else 0f, androidx.compose.animation.core.tween(240), label = "ring")
    Box(
        modifier.height(26.dp).clip(shape)
            .then(if (isToday) Modifier.background(LiveBrush) else Modifier.background(if (alpha == 0f) EmptyDay else Kit.Green.copy(alpha = alpha)))
            .then(when {
                ring > 0.01f -> Modifier.border(1.5.dp, Kit.Green.copy(alpha = ring), shape)
                hovered -> Modifier.border(1.5.dp, if (isToday) Color.White.copy(alpha = 0.7f) else Kit.Green.copy(alpha = 0.6f), shape)
                else -> Modifier
            })
            .hoverable(hover).clickable(onClick = onClick)
            .alpha(if (day < today) 0.6f else 1f),
        Alignment.Center
    ) {
        Text("${day.day}", fontFamily = Inter(), fontWeight = if (isToday || ringed) FontWeight.Bold else FontWeight.Medium, fontSize = 11.sp, maxLines = 1,
            color = when { isToday -> Color.White; alpha >= 0.48f -> Color.White; alpha == 0f -> Faint; else -> Ink }, translate = false)
    }
}
