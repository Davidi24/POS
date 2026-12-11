package com.saporini.mobile_desktop.gallery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.saporini.mobile_desktop.pos.shifts.ChangeShiftDialog
import com.saporini.mobile_desktop.pos.shifts.CrewEdit
import com.saporini.mobile_desktop.pos.shifts.ShiftItem
import com.saporini.mobile_desktop.pos.shifts.ShiftMock
import com.saporini.mobile_desktop.pos.shifts.ShiftStaff
import com.saporini.mobile_desktop.pos.shifts.ShiftTemplateDto
import com.saporini.mobile_desktop.pos.shifts.ShiftTemplates
import com.saporini.mobile_desktop.pos.shifts.ShiftTemplatesDto
import com.saporini.mobile_desktop.pos.shifts.TemplateRoleDto
import com.saporini.mobile_desktop.pos.shifts.WeekSchedule
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.time.Clock

// Admin Hub → Shifts → Week, with the made-up week and the saved weekday mornings: the whole week, then from Thursday on.
class ShiftWeekGalleryTest {
    private val zone = TimeZone.of("Europe/Tirane")

    @Test
    fun week() = gallery {
        val today = Clock.System.now().toLocalDateTime(zone).date
        val monday = today.minus(DatePeriod(days = today.dayOfWeek.ordinal))
        val days = (0..6).map { monday.plus(DatePeriod(days = it)) }
        val now = today.atTime(19, 30).toInstant(zone)
        val manager = TemplateRoleDto("r-m", "Manager", "MANAGER")
        val waiter = TemplateRoleDto("r-w", "Waiter", "WAITER")
        ShiftTemplates.fill(ShiftTemplatesDto(listOf(
            ShiftTemplateDto("t-m", "Morning", "09:00", "17:00", listOf(manager), weekdays = listOf(0, 1, 2, 3, 4), startsOn = "2026-10-31"),
            ShiftTemplateDto("t-w", "Morning", "09:00", "17:00", listOf(waiter), weekdays = listOf(0, 1, 2, 3, 4), startsOn = "2026-10-31")
        ), listOf(manager, waiter)))
        // What the saved plans make: three people on weekday mornings.
        val saved = listOf("db-manager" to "Demo Manager", "db-waiter" to "Demo Waiter", "db-nora" to "Nora Gashi").flatMap { (id, name) ->
            days.filter { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY }.map { d -> plain(id, name, d, today) }
        }
        val items = ShiftMock.adminItems(zone) + saved
        val addable = ShiftMock.staff + listOf(ShiftStaff("db-manager", "Demo Manager", listOf("Manager")),
            ShiftStaff("db-waiter", "Demo Waiter", listOf("Waiter")), ShiftStaff("db-nora", "Nora Gashi", listOf("Waiter")))
        // The whole day too (tall), to see every shift card at least as tall as the eight-hour morning.
        listOf(Triple("shifts-week", days, 1080), Triple("shifts-week-end", days.drop(3), 1080), Triple("shifts-week-whole", days, 2600),
            Triple("shifts-week-hover", days.drop(3), 1500), Triple("shifts-week-expanded", days.drop(3), 1500))
            .forEach { (name, shown, tall) ->
            // shifts-week-hover: the mouse on Thursday (wider than the cap, first here, so nothing glides), so its Expand shows.
            // shifts-week-expanded: Friday opened whole (its Expand), the mouse on it so its Shrink shows.
            render(name, width = 1600, height = tall,
                hoverAt = when (name) { "shifts-week-hover" -> 250f to 600f; "shifts-week-expanded" -> 600f to 600f; else -> null }) {
                Box(Modifier.fillMaxSize().background(Color(0xFFF7F9F7)).padding(16.dp)) {
                    // As on the Shifts page: inside the calendar's white card.
                    Surface(shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Color(0xFFE3E8E1))) {
                        WeekSchedule(shown, items, items, addable, planning = true, zone = zone, today = today, now = now, canAdd = true, phone = false,
                            onDay = {}, onOpen = {}, openWhole = if (name == "shifts-week-expanded") setOf(shown[1]) else emptySet()) { _, _, _, _ -> }
                    }
                }
            }
        }
        // Day with a single shift (user, 2026-12-10: "it doesn't have to expand that much"): the card stops at its widest.
        val oneDay = days.first()
        render("shifts-day-one-shift", width = 1400, height = 1100) {
            Box(Modifier.fillMaxSize().background(Color(0xFFF7F9F7)).padding(16.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Color(0xFFE3E8E1))) {
                    WeekSchedule(listOf(oneDay), saved, saved, addable, planning = false, zone = zone, today = today, now = now, canAdd = true, phone = false,
                        onDay = null, onOpen = {}, fill = true) { _, _, _, _ -> }
                }
            }
        }
        // Own hours today: one done, one on now (tinted green), one started but not in yet (tinted amber), one still to come.
        fun at(h: Int, m: Int) = today.atTime(h, m).toInstant(zone).toString()
        val own = items + listOf(
            ShiftItem("own-1", 1, "own-a", "Sara Basha", "CLOSED", at(10, 15), at(14, 45), at(10, 15), at(14, 45), workedMinutes = 270),
            ShiftItem("own-2", 1, "own-b", "Ilir Marku", "OPEN", at(18, 15), at(23, 45), at(18, 10)),
            ShiftItem("own-3", 1, "own-c", "Klea Dervishi", "SCHEDULED", at(19, 10), at(22, 40)),
            ShiftItem("own-4", 1, "own-d", "Luan Berisha", "SCHEDULED", at(20, 20), at(23, 50))
        )
        // Their teams give the frames' colours: a waiter, a manager, a waiter, kitchen.
        val ownStaff = listOf(ShiftStaff("own-a", "Sara Basha", listOf("Waiter")), ShiftStaff("own-b", "Ilir Marku", listOf("Manager")),
            ShiftStaff("own-c", "Klea Dervishi", listOf("Waiter")), ShiftStaff("own-d", "Luan Berisha", listOf("Kitchen")))
        render("shifts-week-own-now", width = 1600, height = 1080) {
            Box(Modifier.fillMaxSize().background(Color(0xFFF7F9F7)).padding(16.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Color(0xFFE3E8E1))) {
                    WeekSchedule(listOf(today), own, own, addable + ownStaff, planning = true, zone = zone, today = today, now = now, canAdd = true, phone = false,
                        onDay = {}, onOpen = {}) { _, _, _, _ -> }
                }
            }
        }
        // The arrows moved on a day: tomorrow carries the green, today keeps its green date and Today.
        val tomorrow = today.plus(DatePeriod(days = 1))
        render("shifts-week-next-day", width = 1600, height = 700) {
            Box(Modifier.fillMaxSize().background(Color(0xFFF7F9F7)).padding(16.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Color(0xFFE3E8E1))) {
                    WeekSchedule(days, items, items, addable, planning = true, zone = zone, today = today, now = now, canAdd = true, phone = false,
                        onDay = {}, onOpen = {}, focus = tomorrow) { _, _, _, _ -> }
                }
            }
        }
        render("shifts-person-next-day", width = 1600, height = 700) {
            Box(Modifier.fillMaxSize().background(Color(0xFFF7F9F7)).padding(16.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Color(0xFFE3E8E1))) {
                    com.saporini.mobile_desktop.pos.shifts.PersonWeek(days, addable, items, addable.mapTo(HashSet()) { it.id }, zone, today, now, canAdd = true,
                        phone = false, onDay = null, onOpen = {}, focus = tomorrow) { _, _, _, _ -> }
                }
            }
        }
        // A week that's over: every day a record (faded, no buttons), only who worked.
        val worked = items.filter { it.status == "CLOSED" }
        render("shifts-week-past", width = 1600, height = 1000) {
            Box(Modifier.fillMaxSize().background(Color(0xFFF7F9F7)).padding(16.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Color(0xFFE3E8E1))) {
                    WeekSchedule(days.take(3), worked, worked, addable, planning = true, zone = zone, today = today.plus(DatePeriod(days = 7)), now = now,
                        canAdd = true, phone = false, onDay = {}, onOpen = {}) { _, _, _, _ -> }
                }
            }
        }
        // A shift's window: the person's face is their role's picture (Arben is in the kitchen, Ilir a manager).
        listOf("shifts-details-kitchen" to "mock-p-arben", "shifts-details-manager" to "mock-p-ilir").forEach { (name, who) ->
            val item = items.firstOrNull { it.userId == who && it.start.let { s -> s != null && s.startsWith(today.toString().take(7)) } } ?: items.first { it.userId == who }
            render(name, width = 700, height = 820) {
                com.saporini.mobile_desktop.pos.shifts.ShiftDetails(item, zone, com.saporini.mobile_desktop.pos.shifts.ShiftState(loading = false), now,
                    onDismiss = {}, onEdit = {}, onCorrect = {}, onAction = {})
            }
        }
        // The + of a shift: who can be put on it, under their role; only the names scroll.
        render("shifts-add-person", width = 520, height = 620) {
            Box(Modifier.fillMaxSize().background(Color(0xFFF7F9F7)).padding(24.dp)) {
                com.saporini.mobile_desktop.pos.shifts.AddPersonMenu(true, {}, "Add to Evening · 17:00–23:00", addable + ownStaff, emptySet(),
                    mapOf("db-nora" to "09:00–17:00", "mock-p-sara" to "09:00–17:00")) {}
            }
        }
        // Hours (To answer and Add worked hours in one window), as the owner: the questions, then adding a shift worked without a clock-in.
        val owner = com.saporini.mobile_desktop.auth.data.dto.CurrentUserResponse(id = "owner", restaurantId = "r1", defaultBranchId = "b1",
            email = "x@pos.local", username = "x", firstName = "Ana", lastName = "Owner", isActive = true, emailVerified = true, phoneVerified = true,
            roles = listOf("OWNER"), permissions = listOf("SHIFT_MANAGE"))
        listOf("shifts-hours-answer" to com.saporini.mobile_desktop.pos.shifts.HoursTab.ANSWER, "shifts-hours-add" to com.saporini.mobile_desktop.pos.shifts.HoursTab.ADD)
            .forEach { (name, tab) ->
                render(name, width = 960, height = 900) { com.saporini.mobile_desktop.pos.shifts.HoursWindow(tab, "mock-p-sara", owner) {} }
            }
        render("shifts-hours-add-phone", width = 400, height = 900) {
            com.saporini.mobile_desktop.pos.shifts.HoursWindow(com.saporini.mobile_desktop.pos.shifts.HoursTab.ADD, null, owner) {}
        }
        // Set the clock-out (Mira forgot): the hour pickers in 5-minute steps.
        com.saporini.mobile_desktop.pos.shifts.ShiftMock.item("mock-a-mira")?.let { mira ->
            render("shifts-set-clock-out", width = 760, height = 900) { com.saporini.mobile_desktop.pos.shifts.FixHoursWindow(mira, true, owner) {} }
        }
        // Change this shift: tonight's Evening (it has started: only the end), and Friday's (still to come).
        val roleOf = addable.associate { it.id to it.roles.first() }
        val friday = monday.plus(DatePeriod(days = 4))
        listOf("shifts-change-started" to today, "shifts-change-planned" to friday).forEach { (name, day) ->
            val at = day.atTime(17, 0).toInstant(zone).toString()
            val crew = items.filter { it.scheduledStart == at }.sortedBy { it.userName }
            render(name, width = 900, height = 900) {
                ChangeShiftDialog(CrewEdit(day, "Evening", LocalTime(17, 0), LocalTime(23, 0), crew), zone, now, roleOf, onDismiss = {}) { _, _, _ -> }
            }
        }
    }

    private fun plain(id: String, name: String, d: LocalDate, today: LocalDate): ShiftItem {
        val start = d.atTime(9, 0).toInstant(zone).toString()
        val end = d.atTime(17, 0).toInstant(zone).toString()
        return when {
            d < today -> ShiftItem("$id-${d.day}", 1, id, name, "CLOSED", start, end, start, end, workedMinutes = 480)
            d == today -> ShiftItem("$id-${d.day}", 1, id, name, "CLOSED", start, end, start, end, workedMinutes = 480)
            else -> ShiftItem("$id-${d.day}", 1, id, name, "SCHEDULED", start, end)
        }
    }
}
