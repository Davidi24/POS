package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime

/**
 * Special days on the shift calendars (user, 2026-12-09: "when I see shifts I want to know if that day is a special event:
 * Valentine's Day, Christmas"): the day's name on a small tag beside the date, with its picture in a dot of its kind's colour,
 * and a soft light of that colour from the top of the day.
 *
 * The colour says what kind of day it is, so a planner reads it at a glance: a public holiday, a night that is usually busy,
 * or the restaurant's own event.
 */
internal enum class SpecialKind(val label: String, val color: Color, val ink: Color, val tint: Color) {
    HOLIDAY("Public holiday", Color(0xFFD9480F), Color(0xFFAE3A0C), Color(0xFFFDEEE6)),
    OCCASION("Busy night", Color(0xFFC2255C), Color(0xFF9E1E4B), Color(0xFFFCEAF1)),
    EVENT("Your event", Color(0xFF6741D9), Color(0xFF5234B5), Color(0xFFF0ECFD))
}

internal class SpecialDay(val date: LocalDate, val name: String, val kind: SpecialKind, val icon: ImageVector)

/**
 * The special day on [day], if any.
 * MOCK (step 7, screens): a made-up list around today. For real it comes from three places: the public holidays of the
 * restaurant's country, the restaurant's event nights (`restaurant_events`), and the branch's special days in Opening hours
 * (a closed day then reads "Closed").
 */
internal fun specialDayOf(day: LocalDate): SpecialDay? = if (!ShiftMock.on) null else MockSpecialDays[day] ?: todaysEvent(day)

/** MOCK: an event on whatever day today is (user, 2026-12-09: "put an event today so I see how it looks"). */
private fun todaysEvent(day: LocalDate): SpecialDay? =
    if (day != kotlin.time.Clock.System.now().toLocalDateTime(ShiftMock.zone).date) null
    else SpecialDay(day, "Chef's table night", SpecialKind.EVENT, Icons.Outlined.RestaurantMenu)

private val MockSpecialDays: Map<LocalDate, SpecialDay> = listOf(
    SpecialDay(LocalDate(2026, 12, 8), "Youth Day", SpecialKind.HOLIDAY, Icons.Outlined.Flag),
    SpecialDay(LocalDate(2026, 12, 10), "Wine tasting night", SpecialKind.EVENT, Icons.Outlined.WineBar),
    SpecialDay(LocalDate(2026, 12, 12), "Live jazz", SpecialKind.EVENT, Icons.Outlined.MusicNote),
    SpecialDay(LocalDate(2026, 12, 24), "Christmas Eve", SpecialKind.OCCASION, Icons.Outlined.AcUnit),
    SpecialDay(LocalDate(2026, 12, 25), "Christmas Day", SpecialKind.HOLIDAY, Icons.Outlined.Park),
    SpecialDay(LocalDate(2026, 12, 31), "New Year's Eve", SpecialKind.OCCASION, Icons.Outlined.AutoAwesome),
    SpecialDay(LocalDate(2027, 1, 1), "New Year's Day", SpecialKind.HOLIDAY, Icons.Outlined.Celebration),
    SpecialDay(LocalDate(2027, 2, 14), "Valentine's Day", SpecialKind.OCCASION, Icons.Filled.Favorite),
    SpecialDay(LocalDate(2027, 3, 8), "Women's Day", SpecialKind.OCCASION, Icons.Outlined.LocalFlorist),
    SpecialDay(LocalDate(2027, 3, 14), "Summer Day", SpecialKind.HOLIDAY, Icons.Outlined.WbSunny)
).associateBy { it.date }

/**
 * The day's tag: its picture in a dot of its kind's colour, then its name ([iconOnly]: just the dot, for narrow days). On today's
 * green ([onLive]) it sits on white; a day gone by is faded like the rest of it.
 */
@Composable
internal fun SpecialTag(day: SpecialDay, modifier: Modifier = Modifier, iconOnly: Boolean = false, onLive: Boolean = false, past: Boolean = false, dot: Dp = 16.dp) {
    val kind = day.kind
    val badge: @Composable () -> Unit = {
        Box(Modifier.size(dot).clip(CircleShape).background(kind.color), Alignment.Center) {
            Icon(day.icon, if (iconOnly) "${day.name} · ${kind.label}" else null, Modifier.size(dot * 0.62f), tint = Color.White)
        }
    }
    if (iconOnly) Box(modifier.alpha(if (past) 0.55f else 1f).then(if (onLive) Modifier.border(1.5.dp, Color.White, CircleShape) else Modifier)) { badge() }
    else Row(
        modifier.alpha(if (past) 0.55f else 1f).height(dot + 4.dp).clip(RoundedCornerShape(50)).background(if (onLive) Color.White else kind.tint)
            .padding(start = 2.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        badge()
        Text(day.name, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, letterSpacing = (-0.1).sp, color = kind.ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The day window's chip: the picture in its dot, the day's name and what kind of day it is ("Chef's table night · Your event"). */
@Composable
internal fun SpecialChip(day: SpecialDay) {
    val kind = day.kind
    Row(Modifier.height(26.dp).clip(RoundedCornerShape(50)).background(kind.tint).padding(start = 3.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(kind.color), Alignment.Center) {
            Icon(day.icon, null, Modifier.size(12.dp), tint = Color.White)
        }
        Text(day.name, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = kind.ink, maxLines = 1)
        Text(kind.label, fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 11.5.sp, color = kind.ink.copy(alpha = 0.7f), maxLines = 1)
    }
}

/** A soft light of the day's colour from the top, gone by [reach] (a share of the height when under 1, else dp). */
internal fun Modifier.specialGlow(day: SpecialDay?, strength: Float = 0.10f, reach: Float = 0.75f): Modifier =
    if (day == null) this else drawBehind {
        val end = if (reach <= 1f) size.height * reach else reach * density
        drawRect(Brush.verticalGradient(0f to day.kind.color.copy(alpha = strength), 1f to Color.Transparent, startY = 0f, endY = end))
    }
