@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.automirrored.outlined.Undo
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import com.saporini.mobile_desktop.core.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.hoverable
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import com.saporini.mobile_desktop.core.components.AppDialog
import com.saporini.mobile_desktop.core.components.DoneBurst
import com.saporini.mobile_desktop.core.components.DoneMark
import com.saporini.mobile_desktop.core.components.ButtonStyle
import com.saporini.mobile_desktop.core.components.FieldBlock
import com.saporini.mobile_desktop.core.components.FieldPair
import com.saporini.mobile_desktop.core.components.FormColors
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.KitButton
import com.saporini.mobile_desktop.core.components.LocalDialogRoom
import com.saporini.mobile_desktop.core.components.LocalNarrowDialog
import com.saporini.mobile_desktop.core.components.ScrollColumn
import com.saporini.mobile_desktop.core.components.SearchField
import com.saporini.mobile_desktop.core.components.TextInput
import com.saporini.mobile_desktop.core.theme.Inter
import mobile_desktop.shared.generated.resources.Res
import mobile_desktop.shared.generated.resources.shifts_planned
import com.saporini.mobile_desktop.admin.inventory.ui.PhoneOptionsButton
import com.saporini.mobile_desktop.admin.inventory.ui.OptionGroup
import kotlinx.coroutines.launch
import kotlinx.datetime.*
import kotlin.math.roundToInt
import kotlin.time.Instant

// Usual shifts: the planner (when a shift runs), the quick menu of a day's empty cell (one click for a usual shift), and the
// list of usual shift times.

/**
 * Plan shifts: every usual shift as a card; a click on one, or Add shift, goes through three steps in the same window (user,
 * 2026-12-09: "planning a shift goes in steps"; then "merge the days and the shift: the name first with the icon on the right,
 * then the start and end, then the days and how long"): 1 Shift, 2 Who works, 3 Review. Each Next checks its step and shows
 * what's missing there; nothing is saved before the review's Create shift or Save changes.
 */
@Composable
internal fun PlanShiftsDialog(
    state: ShiftState,
    staff: List<ShiftStaff>,
    now: Instant,
    initialDate: LocalDate,
    initialTemplate: String? = null,
    // The step a shift given in [initialTemplate] opens on.
    initialStep: PlanStep = PlanStep.SHIFT,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit = {}
) {
    val zone = state.zone
    val today = now.toLocalDateTime(zone).date
    val templates by ShiftTemplates.all.collectAsState()
    val roleChoices by ShiftTemplates.roles.collectAsState()
    var templateId by remember { mutableStateOf(initialTemplate) }
    // The shift as it's saved; none while a new one is made (a draft's id).
    val saved = templates.firstOrNull { it.id == templateId }
    val creating = isDraftId(templateId)
    // What was typed before, when a draft comes back.
    val draft = remember(templateId) { ShiftDrafts.find(templateId) }
    val drafts by ShiftDrafts.all.collectAsState()
    // A draft to delete, asked first.
    var removingDraft by remember { mutableStateOf<ShiftDraft?>(null) }
    var step by remember { mutableStateOf(if (initialTemplate == null) PlanStep.LIST else initialStep) }
    // The furthest step reached: the bar's steps up to it open with a click. A saved shift has all of them filled in.
    var reached by remember { mutableStateOf(if (initialTemplate == null) PlanStep.LIST else PlanStep.REVIEW) }
    // A usual shift changed from its card's pencil, or another shift opened to fix a clash.
    var editing by remember { mutableStateOf<ShiftTemplate?>(null) }
    var editRole by remember { mutableStateOf<TemplateRoleDto?>(null) }
    var copied by remember { mutableStateOf<DoneMark?>(null) }
    // Every shift in one list, narrowed from Filters to a role or a person (user, 2026-12-09).
    var filterRole by remember { mutableStateOf<String?>(null) }
    var filterPerson by remember { mutableStateOf<String?>(null) }
    val inRole = { person: ShiftStaff, role: TemplateRoleDto -> person.roles.any { it.equals(role.name, ignoreCase = true) } }

    // Step 1, the shift itself. A new one starts empty, hours too (user, 2026-12-09), for the role picked in Filters.
    var name by remember(templateId) { mutableStateOf(draft?.name ?: saved?.name.orEmpty()) }
    var start by remember(templateId) { mutableStateOf(if (draft != null) draft.start else saved?.start) }
    var end by remember(templateId) { mutableStateOf(if (draft != null) draft.end else saved?.end) }
    var icon by remember(templateId) { mutableStateOf(if (draft != null) draft.icon else saved?.icon) }
    var roleIds by remember(templateId) { mutableStateOf(draft?.roleIds ?: saved?.roles?.map { it.id }?.toSet() ?: setOfNotNull(filterRole)) }
    // A saved shared shift opened with a role picked in Filters is that role's to plan: its people are the role's, and new
    // hours or days make it the role's own (user, 2026-12-09).
    val roleFromFilter = if (creating) null else roleChoices.firstOrNull { it.id == filterRole }?.takeIf { saved?.includes(it.id) == true }
    val sharedHere = roleFromFilter != null && saved?.shared == true
    val sharedParent = saved?.let { templates.sharedOf(it) }
    val nameLocked = sharedHere || sharedParent != null
    val showFor = !sharedHere && sharedParent == null
    val rolesNow = if (saved != null && roleIds == saved.roles.map { it.id }.toSet()) saved.roles else roleChoices.filter { it.id in roleIds }
    // The shift as step 1 has it (once both hours are picked): the later steps plan this one.
    val template = run {
        val from = start
        val until = end
        if (from == null || until == null) null
        else (saved ?: ShiftTemplate(templateId ?: DraftId, "", from, until)).copy(name = name.trim().ifBlank { saved?.name ?: "New shift" }, start = from, end = until,
            icon = icon, roles = rolesNow)
    }
    val detailsChanged = saved != null && template != null &&
        (template.name != saved.name.trim() || template.start != saved.start || template.end != saved.end || icon != saved.icon || rolesNow != saved.roles)
    // No shift twice for the same people: same name or same times (user, 2026-12-09), with the fix there and then. The name
    // is step 1's, the times against who it's for step 3's, where For is (user, 2026-12-09: "For is in step 3").
    val nameClash = template?.takeIf { it.start != it.end }?.let {
        shiftClash(templates, roleChoices, saved, name, it.start, it.end, roleIds, if (sharedHere) roleFromFilter else null, only = ClashKind.NAME)
    }
    val timesClash = template?.takeIf { it.start != it.end }?.let {
        shiftClash(templates, roleChoices, saved, name, it.start, it.end, roleIds, if (sharedHere) roleFromFilter else null, only = ClashKind.TIMES)
    }?.let { ShiftClash(it.message, it.fixes + ChangeHours("Change the hours")) }
    // The role it's planned for: the one picked in Filters, or the one role it's for.
    val categoryRole = roleFromFilter ?: template?.takeIf { !it.shared }?.roles?.single()?.let { own -> roleChoices.firstOrNull { it.id == own.id } ?: own }
    // The shifts it can take turns with: the shared ones, or a role's (its own and the shared ones it's on).
    val categoryTemplates = if (categoryRole == null) templates.filter { it.shared } else templates.forRole(categoryRole.id)

    // Steps 2 and 3: when it runs and who works it, starting as what's saved at this branch.
    var weekdays by remember(templateId) { mutableStateOf(draft?.weekdays ?: saved?.weekdays.orEmpty()) }
    var startDate by remember(templateId) { mutableStateOf(draft?.startsOn?.let { maxOf(it, today) } ?: saved?.startsOn ?: maxOf(initialDate, today)) }
    var forever by remember(templateId) { mutableStateOf(draft?.forever ?: (saved?.lengthUnit == null)) }
    var unit by remember(templateId) { mutableStateOf(draft?.unit ?: saved?.lengthUnit ?: LengthUnit.WEEKS) }
    var length by remember(templateId) { mutableIntStateOf(draft?.length ?: saved?.lengthCount ?: 1) }
    // Who works it, with the turn each starts on, and the shifts it takes turns with (user, 2026-10-31). A draft's turn
    // shift removed meanwhile is left out.
    var people by remember(templateId) { mutableStateOf(draft?.people ?: saved?.people.orEmpty()) }
    var turnShifts by remember(templateId) { mutableStateOf(draft?.turnShifts?.filter { id -> ShiftTemplates.all.value.any { it.id == id } } ?: saved?.turnShifts.orEmpty()) }
    // Swapping by day or by week (user, 2026-12-09).
    var turnBy by remember(templateId) { mutableStateOf(draft?.turnBy ?: saved?.turnBy ?: TurnBy.WEEK) }
    // Split them evenly can be undone (user, 2026-12-09): who started where before, and what the split made; Undo shows
    // while nothing else changed since.
    var undoSplit by remember(templateId) { mutableStateOf<Pair<Map<String, Int>, Map<String, Int>>?>(null) }
    // Taking turns switched on: the shifts it swaps with are picked by hand, none to start with (user, 2026-12-09: "when I
    // click take turns it makes me select the other shifts").
    var turnsOn by remember(templateId) { mutableStateOf(draft?.turnsOn ?: (saved?.turnShifts?.isNotEmpty() == true)) }
    // Roles with their own version of this shared shift: their people are planned there, not here.
    val ownVersions = saved?.let { templates.ownVersionsOf(it) }.orEmpty()
    val plannedElsewhere = { person: ShiftStaff ->
        val theirs = template?.let { shift -> roleChoices.filter { role -> inRole(person, role) && shift.includes(role.id) } }.orEmpty()
        ownVersions.isNotEmpty() && theirs.isNotEmpty() && theirs.all { role -> ownVersions.any { it.roles.single().id == role.id } }
    }
    val eligible = template?.let { shift ->
        staff.filter { person -> shift.fits(person) && if (categoryRole != null) inRole(person, categoryRole) else !plannedElsewhere(person) }
    }.orEmpty().sortedBy { it.name.lowercase() }
    // Inside a role a shared shift shows only that role's people; the others stay on it as they are.
    val chosen = staff.filter { it.id in people && template?.fits(it) != false && (categoryRole == null || inRole(it, categoryRole)) }.sortedBy { it.name.lowercase() }
    val turns = listOfNotNull(template) + turnShifts.mapNotNull { id -> templates.firstOrNull { it.id == id } }
    val timesChanged = saved != null && (weekdays != saved.weekdays || (weekdays.isNotEmpty() && (startDate != saved.startsOn ||
        (if (forever) null else unit) != saved.lengthUnit || (!forever && length != saved.lengthCount) ||
        turnShifts != saved.turnShifts || (turnShifts.isNotEmpty() && turnBy != saved.turnBy))))
    val changed = creating || timesChanged || detailsChanged || (saved != null && people != saved.people)
    val rolePeople = categoryRole?.let { role -> staff.filter { inRole(it, role) }.map { it.id }.toSet() }.orEmpty()
    var askSplit by remember { mutableStateOf(false) }
    var askBack by remember { mutableStateOf(false) }
    // The steps where Next was clicked: what's missing there is marked in red.
    var tried by remember(templateId) { mutableStateOf(emptySet<PlanStep>()) }
    // Every shift has its days and someone on it (a shared one's people changed inside a role: someone left on it overall).
    val needsWho = if (sharedHere && !timesChanged && !detailsChanged) people.isEmpty() else chosen.isEmpty()
    val needsDays = weekdays.isEmpty()
    val needsTurns = turnsOn && turnShifts.isEmpty()
    // Nobody works two shifts at the same time (user, 2026-12-09).
    val planNow = template?.takeIf { weekdays.isNotEmpty() }?.let { PlanWhen(it.start, it.end, weekdays, startDate, if (forever) null else unit.lastDay(startDate, length)) }
    val checkedIds = chosen.map { it.id }.toSet()
    val clashesNow = planNow?.let { templates.peopleClashes(saved?.id, it, checkedIds, turnShifts) }.orEmpty()
        .map { (other, ids) -> other to staff.filter { it.id in ids }.sortedBy { it.name.lowercase() } }.filter { it.second.isNotEmpty() }
    // Who here already works another shift then, ticked or not, to mark them in the list.
    val busyBy = planNow?.let { templates.peopleClashes(saved?.id, it, eligible.map { e -> e.id }.toSet(), turnShifts) }.orEmpty()
        .flatMap { (other, ids) -> ids.map { id -> id to other } }.distinctBy { it.first }.toMap()
    var takingOffPeople by remember { mutableStateOf<Pair<ShiftTemplate, List<ShiftStaff>>?>(null) }
    var takingOff by remember { mutableStateOf<TakeOff?>(null) }
    val nameView = remember { BringIntoViewRequester() }
    val hoursView = remember { BringIntoViewRequester() }
    val nameClashView = remember { BringIntoViewRequester() }
    val shiftClashView = remember { BringIntoViewRequester() }
    val clashView = remember { BringIntoViewRequester() }
    val whoView = remember { BringIntoViewRequester() }
    val turnsView = remember { BringIntoViewRequester() }
    val daysView = remember { BringIntoViewRequester() }
    val problemView = remember { BringIntoViewRequester() }
    var scrollTick by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // Whether a step is filled in.
    val ready = { at: PlanStep ->
        when (at) {
            PlanStep.SHIFT -> name.isNotBlank() && template != null && template.start != template.end && nameClash == null && !needsDays
            PlanStep.WHO -> timesClash == null && !needsWho && clashesNow.isEmpty() && !needsTurns
            else -> true
        }
    }
    // Stays on (or goes back to) a step that isn't filled in, marks what's missing and scrolls to it.
    val stopAt = { at: PlanStep -> step = at; tried = tried + at; scrollTick++; Unit }
    // Forward only through steps that are filled in (each Next, and the bar's later steps).
    val goTo = { target: PlanStep ->
        if (target <= step) step = target
        else {
            var at = step
            while (at < target && ready(at)) at = PlanStep.entries[at.ordinal + 1]
            if (at == target) { step = target; if (target > reached) reached = target } else stopAt(at)
        }
        Unit
    }
    // Drafts (user, 2026-12-09: "if someone starts creating a shift and leaves it in the middle, make it a draft, so I can
    // come back to it"): a new shift left before it's created is kept with everything typed and the step it was on.
    val worthKeeping = name.isNotBlank() || start != null || end != null || icon != null
    val snapshot = { at: PlanStep ->
        ShiftDraft(templateId ?: DraftId, name, start, end, icon, roleIds, weekdays, startDate, forever, unit, length, people,
            turnsOn, turnShifts, turnBy, at, reached)
    }
    // Keeps a new shift with something typed as a draft (a draft coming back is kept up to date); says whether it did.
    val keepDraft = {
        val id = templateId
        if (creating && id != null && step != PlanStep.LIST && (ShiftDrafts.find(id) != null || worthKeeping)) { ShiftDrafts.put(snapshot(step)); true }
        else false
    }
    val openAt = { id: String, at: PlanStep, upTo: PlanStep ->
        templateId = id; problem = null; step = at; reached = upTo
        Unit
    }
    // Closing the window: a new shift left half way stays as a draft.
    val leave = {
        if (!saving) {
            if (keepDraft()) onSaved(name.trim().takeIf { it.isNotEmpty() }?.let { "Draft saved: $it." } ?: "Draft saved.")
            onDismiss()
        }
        Unit
    }
    val goBack = {
        problem = null
        if (step != PlanStep.SHIFT) step = PlanStep.entries[step.ordinal - 1]
        else { keepDraft(); templateId = null; step = PlanStep.LIST; reached = PlanStep.LIST }
        Unit
    }
    val save = {
        val shift = template
        val role = categoryRole
        val was = saved
        if (shift != null) {
            askSplit = false
            saving = true; problem = null
            scope.launch {
                val until = if (forever) null else unit
                // Only people who can work it (For may have changed), and no made-up twin hidden from the list.
                val keep = people.filterKeys { id -> staff.firstOrNull { it.id == id }?.let { shift.fits(it) } ?: !id.startsWith("mock-") }
                val split = sharedHere && (timesChanged || detailsChanged)
                val answer = when {
                    creating -> ShiftTemplates.addWithPlan(shift, weekdays, startDate, until, length, keep, 1, turnShifts, turnBy)
                    split && was != null && role != null -> ShiftTemplates.splitOff(was, role, rolePeople, shift.start, shift.end, shift.icon,
                        shift.copy(weekdays = weekdays, startsOn = startDate, lengthUnit = until, lengthCount = length, people = people, turnEvery = 1, turnShifts = turnShifts, turnBy = turnBy))
                    else -> {
                        var refused: String? = null
                        if (detailsChanged && was != null) {
                            // A shared shift renamed takes the roles' own versions with it, so they stay its own.
                            val owns = if (was.name.trim() != shift.name) templates.ownVersionsOf(was) else emptyList()
                            refused = ShiftTemplates.saveShift(was.id, shift.name, shift.start, shift.end, shift.roles.map { it.id }, shift.icon).first
                            for (own in owns) {
                                if (refused != null) break
                                refused = ShiftTemplates.save(own.id, shift.name, own.start, own.end, own.roles.map { it.id }, own.icon)
                            }
                        }
                        refused?.let { PlanAnswer(it) } ?: ShiftTemplates.savePlan(shift.id, weekdays, startDate, until, length, keep, 1, turnShifts, turnBy)
                    }
                }
                saving = false
                if (answer.problem != null) problem = answer.problem
                else {
                    templateId?.let { ShiftDrafts.remove(it) }
                    onSaved(when { creating -> "${shift.name} added."; split -> "${role?.name} now has its own ${shift.name}."; else -> "${shift.name} saved." } +
                        (if (answer.added > 0) " ${shiftsText(answer.added)} added." else "") +
                        (if (answer.skipped > 0) " ${answer.skipped} left out: already working." else ""))
                    onDismiss()
                }
            }
        }
        Unit
    }
    // The review's button: every step checked once more, in case something changed meanwhile.
    val finish = {
        val missing = listOf(PlanStep.SHIFT, PlanStep.WHO).firstOrNull { !ready(it) }
        when {
            missing != null -> stopAt(missing)
            !changed -> onDismiss()
            sharedHere && (timesChanged || detailsChanged) -> askSplit = true
            else -> save()
        }
        Unit
    }
    // Back to everyone's: the role's own version goes and its people are back on the shared shift.
    val mergeBack = {
        val own = saved
        val shared = sharedParent
        if (own != null && shared != null) {
            askBack = false
            saving = true; problem = null
            scope.launch {
                val answer = ShiftTemplates.mergeBack(own, shared)
                saving = false
                if (answer.problem != null) problem = answer.problem
                else { onSaved("${own.roles.single().name} is back on everyone's ${shared.name}."); onDismiss() }
            }
        }
        Unit
    }
    // Taking turns: the turns left when one is taken out, and everyone back on a turn that's still there.
    val setTurns = { next: List<String> ->
        turnShifts = next
        people = people.mapValues { (_, turn) -> if (turn > next.size) 0 else turn }
    }
    val startOn = { id: String, at: PlanStep -> openAt(id, PlanStep.SHIFT, at) }
    val onClashFix = { fix: ClashFix ->
        when (fix) {
            is LeaveOut -> roleIds = fix.keep.map { it.id }.toSet()
            is TakeOff -> takingOff = fix
            is OpenShift -> { editRole = fix.inRole?.let { id -> roleChoices.firstOrNull { it.id == id } }; editing = fix.shift }
            is ChangeHours -> step = PlanStep.SHIFT
        }
        Unit
    }

    // One window for every step (user, 2026-10-31: "when I click one of these, only the content changes"); each step starts
    // at its top.
    AppDialog(
        when { step == PlanStep.LIST -> "Plan shifts"; creating -> "New shift"; else -> saved?.name ?: "Plan shifts" },
        leave, busy = saving, maxWidth = 1000.dp, height = 780.dp, scrollKey = step, flushBottom = step != PlanStep.LIST,
        onBack = if (step == PlanStep.LIST) null else goBack,
        subtitle = when (step) {
            PlanStep.LIST -> "Pick a shift to plan it"
            PlanStep.SHIFT -> "Its name, hours and the days it runs"
            PlanStep.WHO -> "Who it's for and who works it"
            PlanStep.REVIEW -> if (creating) "Check it, then create it" else "Check it, then save it"
        },
        buttons = {
            KitButton(if (step == PlanStep.LIST) "Close" else "Cancel", leave, style = ButtonStyle.SECONDARY, enabled = !saving)
            when (step) {
                PlanStep.LIST -> Unit
                // Not "add" for a saved one: it can be changed again (user, 2026-10-31).
                PlanStep.REVIEW -> KitButton(if (creating) "Create shift" else "Save changes", finish, icon = Icons.Outlined.Check, loading = saving)
                else -> KitButton("Next", { goTo(PlanStep.entries[step.ordinal + 1]) }, icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight)
            }
        }
    ) {
        if (step == PlanStep.LIST) ShiftCards(templates, staff, roleChoices, filterRole, filterPerson, onFilter = { role, person -> filterRole = role; filterPerson = person },
            chosen = null, onPick = { id -> startOn(id, PlanStep.REVIEW) }, onEdit = { editing = it; editRole = null }, onAdd = { startOn(newDraftId(), PlanStep.SHIFT) },
            drafts = drafts, onResume = { d -> openAt(d.id, d.step, d.reached) }, onRemoveDraft = { removingDraft = it })
        else {
            val narrow = LocalNarrowDialog.current
            val room = LocalDialogRoom.current
            val shift = template
            val body: @Composable ColumnScope.() -> Unit = {
                // A refusal from the server, plain to see on top (user, 2026-12-09: "I should see the error clearly").
                problem?.let { SaveProblem(it, Modifier.bringIntoViewRequester(problemView)) }
                when (step) {
                    PlanStep.SHIFT -> {
                        val missing = PlanStep.SHIFT in tried
                        // Whose version this is (user, 2026-12-09).
                        if (sharedHere && saved != null && roleFromFilter != null) VersionNote(Icons.Outlined.Groups, Kit.Blue,
                            "Everyone's ${saved.name}, for ${saved.forWhom}.",
                            "Picking people changes it for everyone. Changing the hours or days makes it ${roleFromFilter.name}'s own.")
                        if (saved != null) sharedParent?.let { parent ->
                            VersionNote(Icons.AutoMirrored.Outlined.CallSplit, Kit.Purple, "${saved.roles.single().name}'s own ${saved.name}.",
                                "Everyone else works ${parent.name} ${parent.times}, ${planText(parent) ?: "no days yet"}.") {
                                TextLink("Back to everyone's", Icons.AutoMirrored.Outlined.Undo) { askBack = true }
                            }
                        }
                        PlanCard("Name and hours") {
                            val nameField: @Composable (Modifier) -> Unit = { m ->
                                TextInput(name, { name = it.take(60) }, m.bringIntoViewRequester(nameView), label = "Name", required = true,
                                    placeholder = "Morning", icon = Icons.Outlined.Badge, maxLength = 60, enabled = !nameLocked,
                                    hint = if (nameLocked) "The same name as everyone's ${saved?.name}." else null,
                                    problem = "Give it a name.".takeIf { missing && name.isBlank() })
                            }
                            val hours: @Composable () -> Unit = {
                                FieldPair(
                                    { m -> ShiftTimeField("Starts", start, m.bringIntoViewRequester(hoursView), problem = "Pick when it starts.".takeIf { missing && start == null }) { start = it } },
                                    { m ->
                                        val from = start
                                        val until = end
                                        ShiftTimeField("Ends", until, m, hint = if (from != null && until != null && until <= from) "The next day" else null,
                                            problem = "Pick when it ends.".takeIf { missing && until == null }, near = from) { end = it }
                                    }
                                )
                                if (start != null && start == end) Text("Start and end can't be the same.", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Danger)
                            }
                            // Every icon in view on the right, as tall as the name and the hours beside it (user, 2026-12-09: "so much
                            // space for the name and so little for the icons"); on a narrow window under the name.
                            val icons: @Composable (Modifier, Boolean) -> Unit = { m, beside ->
                                Column(m, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Icon", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink)
                                    val tone = start?.let { dayPartColor(dayPartOf(it)) } ?: Kit.Green
                                    // Until one is picked it follows the start time (none while there's no start).
                                    // Beside the fields: two full rows of eight, about as tall as the name and the hours.
                                    ShiftIconPicker(icon ?: start?.let { startIconKey(it) } ?: "", tone, perRow = 8,
                                        size = if (beside) 54.dp else null, gap = if (beside) 9.dp else 8.dp) { icon = it }
                                }
                            }
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                if (maxWidth >= 760.dp) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { nameField(Modifier.fillMaxWidth()); hours() }
                                    // A thin line between the fields and the icons (user, 2026-12-09), in the middle of the gap.
                                    icons(Modifier.drawBehind {
                                        val x = -16.dp.toPx()
                                        drawLine(Kit.Border, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), 1.dp.toPx())
                                    }, true)
                                }
                                else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    nameField(Modifier.fillMaxWidth()); icons(Modifier.fillMaxWidth(), false); hours()
                                }
                            }
                        }
                        nameClash?.let { c -> ClashBox(c, Modifier.bringIntoViewRequester(nameClashView), strong = missing, canOpen = true, onFix = onClashFix) }
                        // The days and how long in the same step, under the hours (user, 2026-12-09: "merge the days and the shift").
                        val lastDay = unit.lastDay(startDate, length)
                        val last = daysFrom(startDate, weekdays, lastDay).lastOrNull()
                        val quick: @Composable () -> Unit = {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                QuickPick("Mon – Fri", weekdays == (0..4).toSet()) { weekdays = (0..4).toSet() }
                                QuickPick("Weekend", weekdays == setOf(5, 6)) { weekdays = setOf(5, 6) }
                                QuickPick("Every day", weekdays.size == 7) { weekdays = (0..6).toSet() }
                                if (weekdays.isNotEmpty()) QuickPick("Clear", false) { weekdays = emptySet() }
                            }
                        }
                        val starts: @Composable () -> Unit = { StartsPicker(startDate, today) { startDate = it } }
                        PlanCard("Days", if (weekdays.isEmpty()) "Pick the days it runs" else daysAWeek(weekdays.size), action = if (narrow) null else quick,
                            modifier = Modifier.bringIntoViewRequester(daysView), missing = "Pick the days it runs.".takeIf { missing && needsDays }) {
                            if (narrow) quick()
                            WeekdayToggles(weekdays) { index -> weekdays = if (index in weekdays) weekdays - index else weekdays + index }
                        }
                        PlanCard("How long", action = if (narrow) null else starts) {
                            if (narrow) starts()
                            val foreverOption: @Composable (Modifier) -> Unit = { m ->
                                DurationOption("Forever", forever, m, { forever = true }) {
                                    Text("This keeps going until you stop it", fontFamily = Inter(), fontSize = 12.sp, lineHeight = 16.sp, color = Kit.Muted)
                                }
                            }
                            val timeOption: @Composable (Modifier) -> Unit = { m ->
                                DurationOption("For a time", !forever, m, { forever = false }) {
                                    val stepper: @Composable () -> Unit = { CountStepper(length, unit.most) { forever = false; length = it } }
                                    val units: @Composable () -> Unit = {
                                        UnitTabs(unit, !forever) { forever = false; unit = it; length = length.coerceAtMost(it.most) }
                                    }
                                    if (narrow) { stepper(); units() }
                                    else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { stepper(); units() }
                                    if (!forever) Text(
                                        when {
                                            weekdays.isEmpty() || last != null -> "This will last till ${longDay(last ?: lastDay, today)}"
                                            else -> "None of these days falls in that time"
                                        },
                                        fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, color = Kit.Ink
                                    )
                                }
                            }
                            if (narrow) { foreverOption(Modifier.fillMaxWidth()); timeOption(Modifier.fillMaxWidth()) }
                            else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                foreverOption(Modifier.weight(1f).fillMaxHeight())
                                timeOption(Modifier.weight(1.7f).fillMaxHeight())
                            }
                        }
                    }
                    PlanStep.WHO -> if (shift != null) {
                        // Who it's for, then who works it (user, 2026-12-09: "For is in step 3").
                        if (showFor) PlanCard("For", if (roleIds.isEmpty()) "Everyone" else namesText(rolesNow)) {
                            ForToggles(roleChoices, roleIds) { roleIds = it }
                        }
                        timesClash?.let { c ->
                            ClashBox(c, Modifier.bringIntoViewRequester(shiftClashView), strong = PlanStep.WHO in tried, canOpen = true, onFix = onClashFix)
                        }
                        // Who works it (user, 2026-10-31: "why did you remove who it applies to").
                        val allChosen = eligible.isNotEmpty() && eligible.all { it.id in people }
                        PlanCard("Who works it", if (eligible.isEmpty()) null else "${eligible.count { it.id in people }} of ${eligible.size}",
                            modifier = Modifier.bringIntoViewRequester(whoView), missing = "Pick who works it.".takeIf { PlanStep.WHO in tried && needsWho }, action = {
                            if (eligible.isNotEmpty()) TextLink(if (allChosen) "Clear" else "Select all", if (allChosen) Icons.Outlined.Close else Icons.Outlined.DoneAll) {
                                people = if (allChosen) people - eligible.map { it.id }.toSet() else people + eligible.filter { it.id !in people }.associate { it.id to 0 }
                            }
                        }) {
                            if (eligible.isEmpty()) Text("Nobody here has a role this shift is for.", fontFamily = Inter(), fontSize = 12.5.sp, color = Kit.Amber)
                            else PeopleGrid(eligible, roleChoices, people.keys, busyBy) { person -> people = if (person.id in people) people - person.id else people + (person.id to 0) }
                            // "You can't create this shift: these people already work…" (user, 2026-12-09).
                            if (clashesNow.isNotEmpty()) PeopleClashBox(clashesNow, roleChoices, strong = PlanStep.WHO in tried, Modifier.bringIntoViewRequester(clashView),
                                creating = creating, onTakeOff = { other, who -> takingOffPeople = other to who },
                                onLeaveOut = { who -> people = people - who.map { it.id }.toSet() })
                            if (categoryRole == null && ownVersions.isNotEmpty()) Text(
                                if (ownVersions.size == 1) "${ownVersions.single().roles.single().name} has its own ${shift.name}: plan it from its card."
                                else "${ownVersions.joinToString(" and ") { it.roles.single().name }} have their own ${shift.name}: plan them from their cards.",
                                fontFamily = Inter(), fontSize = 12.sp, lineHeight = 16.sp, color = Kit.Purple)
                        }
                        // Taking turns week by week (user, 2026-10-31: "one week the first shift, one week the second").
                        val turnChoices = categoryTemplates.filter { it.id != shift.id }
                        PlanCard("Take turns", if (turns.size > 1) "${turns.joinToString(" → ") { it.name }} · ${turnBy.everyText()}" else null,
                            modifier = Modifier.bringIntoViewRequester(turnsView), missing = "Pick the shifts it takes turns with.".takeIf { PlanStep.WHO in tried && needsTurns },
                            action = {
                                // Only with another shift to swap with (user, 2026-12-09: "if it's only one, take turns can't work").
                                com.saporini.mobile_desktop.core.components.KitSwitch(turnsOn, { on -> turnsOn = on; if (!on) setTurns(emptyList()) },
                                    enabled = turnChoices.isNotEmpty() || turnsOn, compact = true)
                            }) {
                            if (!turnsOn) Text(
                                if (turnChoices.isEmpty()) "Take turns needs another shift. Create another shift to do this."
                                else "Everyone always works ${shift.name}. Switch on to swap shifts by day or by week.",
                                fontFamily = Inter(), fontSize = 12.5.sp, lineHeight = 17.sp, color = Kit.Muted
                            ) else TurnsEditor(turns, turnChoices, turnBy, chosen, roleChoices, people, startDate, weekdays, narrow,
                                onOthers = { list -> setTurns(list.map { it.id }) }, onTurnBy = { turnBy = it }, onStart = { who, turn -> people = people + (who to turn) },
                                canUndoSplit = undoSplit?.second == people, onUndoSplit = { undoSplit?.let { people = it.first }; undoSplit = null },
                                onSplit = {
                                    val split = people + chosen.mapIndexed { index, person -> person.id to index % turns.size }
                                    undoSplit = if (split != people) people to split else null
                                    people = split
                                })
                        }
                    }
                    PlanStep.REVIEW -> if (shift != null) {
                        val last = daysFrom(startDate, weekdays, unit.lastDay(startDate, length)).lastOrNull()
                        PlanReview(shift, creating, weekdays, startDate, today, forever, last, chosen, people, roleChoices, turns, turnBy, narrow) { goTo(it) }
                    }
                    PlanStep.LIST -> Unit
                }
            }
            if (room == null) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                StepBar(step, reached, narrow) { goTo(it) }
                body()
            }
            // The whole width, so nothing stands empty on the right (user, 2026-12-09); no preview beside it (user: "no need for this").
            else Column(Modifier.fillMaxWidth().height(room)) {
                StepBar(step, reached, narrow) { goTo(it) }
                Spacer(Modifier.height(18.dp))
                // Only the steps scroll, and each starts at its top.
                key(step) {
                    ScrollColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        body()
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
        DoneBurst(copied)
        LaunchedEffect(problem) { if (problem != null) problemView.bringIntoView() }
        // What stopped a Next, brought into view once its step is on screen.
        LaunchedEffect(scrollTick) {
            if (scrollTick == 0) return@LaunchedEffect
            kotlinx.coroutines.delay(60)
            when (step) {
                PlanStep.SHIFT -> when {
                    name.isBlank() -> nameView
                    start == null || end == null || start == end -> hoursView
                    nameClash != null -> nameClashView
                    else -> daysView
                }.bringIntoView()
                PlanStep.WHO -> when {
                    timesClash != null -> shiftClashView
                    needsWho -> whoView
                    clashesNow.isNotEmpty() -> clashView
                    else -> turnsView
                }.bringIntoView()
                else -> Unit
            }
        }
    }

    // Taking people off the other shift, so they can work this one (user, 2026-12-09).
    takingOffPeople?.let { (other, who) ->
        TakePeopleOffDialog(other, who, onDismiss = { takingOffPeople = null }) { answer -> takingOffPeople = null; problem = answer }
    }
    // Taking roles off the other shift, so this one can be made.
    takingOff?.let { fix -> TakeRolesOffDialog(fix, staff, onDismiss = { takingOff = null }) { answer -> takingOff = null; problem = answer } }
    if (askSplit) roleFromFilter?.let { role ->
        saved?.let { shift ->
            com.saporini.mobile_desktop.core.components.ConfirmDialog(
                "Change it only for ${role.name}?",
                "${role.name} gets its own ${shift.name}. Everyone else keeps it as it is.",
                "Only for ${role.name}", onConfirm = save, onDismiss = { askSplit = false })
        }
    }
    if (askBack) saved?.let { own ->
        sharedParent?.let { parent ->
            val role = own.roles.single()
            com.saporini.mobile_desktop.core.components.ConfirmDialog(
                "Back to everyone's ${parent.name}?",
                "${role.name} works ${parent.name} ${parent.times} like everyone else. Its own days and times go.",
                "Back to everyone's", onConfirm = mergeBack, onDismiss = { askBack = false })
        }
    }
    removingDraft?.let { gone ->
        com.saporini.mobile_desktop.core.components.ConfirmDialog(
            "Delete this draft?",
            "${gone.name.trim().ifEmpty { "This shift" }} isn't created yet. What you typed goes.",
            "Delete draft", onConfirm = { ShiftDrafts.remove(gone.id); removingDraft = null }, onDismiss = { removingDraft = null }, danger = true)
    }

    // A usual shift changed from its card's pencil (as it is), or another shift opened to fix a clash (for its role, or as it is).
    editing?.let { shown ->
        key(shown.id, editRole?.id) {
            ShiftTemplateDialog(shown, forRole = editRole,
                rolePeople = editRole?.let { role -> staff.filter { inRole(it, role) }.map { it.id }.toSet() }.orEmpty(), staff = staff,
                onOpen = { other, inRoleId -> editRole = inRoleId?.let { id -> roleChoices.firstOrNull { it.id == id } }; editing = other },
                onDismiss = { editing = null }) { id ->
                val role = editRole
                editing = null
                // The shift being planned was removed: back to the list.
                if (id == null) { if (shown.id == templateId) { templateId = null; step = PlanStep.LIST; reached = PlanStep.LIST } }
                else if (id != shown.id) copied = DoneMark((copied?.tick ?: 0) + 1,
                    "${role?.name} now has its own ${ShiftTemplates.all.value.firstOrNull { it.id == id }?.name ?: "shift"}")
            }
        }
    }
}

/** The id of a new shift not saved yet. */
internal const val DraftId = "__draft__"

/** The planner's places, all in one window: the list of shifts, then the three steps of one. */
internal enum class PlanStep { LIST, SHIFT, WHO, REVIEW }

/**
 * Where the planner is: 1 Shift · 2 Who works · 3 Review, steps done with a tick, the one open in green; a step
 * reached before opens with a click (later ones go through each Next's check). On a phone only the open step is named.
 */
@Composable
private fun StepBar(step: PlanStep, reached: PlanStep, narrow: Boolean, onGo: (PlanStep) -> Unit) {
    val steps = listOf(PlanStep.SHIFT to "Shift", PlanStep.WHO to "Who works", PlanStep.REVIEW to "Review")
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        steps.forEachIndexed { index, (place, label) ->
            val done = place < step
            val open = place == step
            val canGo = !open && (place <= reached || place.ordinal == step.ordinal + 1)
            if (index > 0) Box(Modifier.weight(1f).padding(horizontal = 8.dp).height(2.dp).clip(RoundedCornerShape(1.dp))
                .background(if (place <= step) Kit.Green else Kit.Border))
            Row(
                Modifier.clip(RoundedCornerShape(50)).then(if (canGo) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable { onGo(place) } else Modifier)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(if (done || open) Kit.Green else Color.White)
                    .border(1.5.dp, if (done || open) Kit.Green else Kit.Border, CircleShape), Alignment.Center) {
                    if (done) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = Color.White)
                    else Text("${index + 1}", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = if (open) Color.White else Kit.Muted)
                }
                if (!narrow || open) Text(label, fontFamily = Inter(), fontWeight = if (open) FontWeight.Bold else FontWeight.SemiBold, fontSize = 13.5.sp,
                    color = if (open || done) Kit.Ink else Kit.Muted, maxLines = 1)
            }
        }
    }
}

/**
 * The last step (user, 2026-12-09: "we see the review at the end, how it will be done; it has passed all these things, then
 * we do it"; then "this one looks bad, make it look much better"): the shift as one card (where it sits in the day, the
 * week it runs, from when and how long) with a Ready pill, then who works it; with taking turns, grouped by the shift each
 * starts on. Change goes back to the step.
 */
@Composable
private fun PlanReview(
    shift: ShiftTemplate, creating: Boolean, weekdays: Set<Int>, startDate: LocalDate, today: LocalDate, forever: Boolean, last: LocalDate?,
    people: List<ShiftStaff>, starts: Map<String, Int>, roles: List<TemplateRoleDto>, turns: List<ShiftTemplate>, turnBy: TurnBy, narrow: Boolean,
    onChange: (PlanStep) -> Unit
) {
    val tone = dayPartColor(dayPartOf(shift.start))
    // The shift.
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, Kit.Border, RoundedCornerShape(16.dp))) {
        Column(Modifier.fillMaxWidth().background(tone.copy(alpha = 0.07f)).padding(if (narrow) 14.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(if (narrow) 48.dp else 58.dp).clip(RoundedCornerShape(15.dp)).background(tone.copy(alpha = 0.16f)), Alignment.Center) {
                    Icon(shift.picture, null, Modifier.size(if (narrow) 24.dp else 29.dp), tint = tone)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(shift.name, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = if (narrow) 18.sp else 21.sp, color = Kit.Ink, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Text("${shift.times} · ${hoursText(shift.minutes)}${if (shift.overnight) " · ends next day" else ""}", fontFamily = Inter(),
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Kit.Ink)
                    Text(if (shift.roles.isEmpty()) "For everyone" else "For ${shift.forWhom}",
                        fontFamily = Inter(), fontSize = 12.5.sp, color = Kit.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!narrow) ReadyPill(creating)
                    TextLink("Change", Icons.Outlined.Edit) { onChange(PlanStep.SHIFT) }
                }
            }
            if (narrow) ReadyPill(creating)
            DayBar(shift, tone)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.RowBorder))
        // The week it runs, then from when and for how long.
        val startsText = if (startDate == today) "Today" else "${startDate.weekdayShort()} ${startDate.shortDay()}"
        val lastsText = when {
            forever -> "Forever"
            last != null -> "Till ${last.weekdayShort()} ${last.shortDay()}"
            else -> "No days in that time"
        }
        val facts: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                ReviewFact("Starts", startsText)
                ReviewFact("Lasts", lastsText)
            }
        }
        if (narrow) Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { WeekDots(weekdays, tone); facts() }
        else Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            WeekDots(weekdays, tone)
            Box(Modifier.width(1.dp).height(38.dp).background(Kit.RowBorder))
            facts()
        }
    }
    // Who works it.
    PlanCard("Who works it", when (people.size) { 0 -> "Nobody yet"; 1 -> "1 person"; else -> "${people.size} people" },
        action = { TextLink("Change", Icons.Outlined.Edit) { onChange(PlanStep.WHO) } }) {
        if (people.isEmpty()) Text("You can put people on it later.", fontFamily = Inter(), fontSize = 13.sp, color = Kit.Muted)
        else if (turns.size > 1) {
            TurnFlow(turns, turnBy)
            // A group per shift people start on: who works which first.
            turns.forEachIndexed { index, turn ->
                val theirs = people.filter { ((starts[it.id] ?: 0).mod(turns.size)) == index }
                if (theirs.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val turnTone = dayPartColor(dayPartOf(turn.start))
                        Box(Modifier.size(8.dp).clip(CircleShape).background(turnTone))
                        Text(if (turnBy == TurnBy.DAY) "Start on ${turn.name} on day 1" else "Start on ${turn.name} in week 1", fontFamily = Inter(),
                            fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink)
                    }
                    ReviewPeople(theirs, roles, narrow)
                }
            }
        } else ReviewPeople(people, roles, narrow)
        if (people.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(Icons.Outlined.CheckCircle, null, Modifier.size(16.dp), tint = Kit.Green)
            Text("Nobody works another shift at the same time. Days someone already works are left out.", fontFamily = Inter(), fontSize = 12.sp,
                lineHeight = 16.sp, color = Kit.Muted)
        }
    }
}

/** Ready to create (or save): it passed every check. */
@Composable
private fun ReadyPill(creating: Boolean) {
    Row(
        Modifier.height(30.dp).clip(RoundedCornerShape(50)).background(Kit.Green).padding(start = 8.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(Icons.Outlined.Check, null, Modifier.size(15.dp), tint = Color.White)
        Text(if (creating) "Ready to create" else "Ready to save", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = Color.White, maxLines = 1)
    }
}

/** Where the shift sits in the day: a 24-hour bar with the shift in its colour (past midnight in two pieces). */
@Composable
private fun DayBar(shift: ShiftTemplate, tone: Color) {
    val from = (shift.start.hour * 60 + shift.start.minute) / 1440f
    val until = (shift.end.hour * 60 + shift.end.minute) / 1440f
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50)).background(Color.White).border(1.dp, Kit.RowBorder, RoundedCornerShape(50)).drawBehind {
            val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
            val piece = { a: Float, b: Float ->
                drawRoundRect(tone, androidx.compose.ui.geometry.Offset(size.width * a, 0f), androidx.compose.ui.geometry.Size(size.width * (b - a), size.height), radius)
            }
            if (shift.overnight) { piece(from, 1f); if (until > 0f) piece(0f, until) } else piece(from, until)
        })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("00:00", "06:00", "12:00", "18:00", "24:00").forEach { Text(it, fontFamily = Inter(), fontSize = 10.5.sp, color = Kit.Muted, translate = false) }
        }
    }
}

/** The week as seven circles: the days it runs filled in its colour. */
@Composable
private fun WeekDots(weekdays: Set<Int>, tone: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WeekdayNames.forEachIndexed { index, day ->
            val on = index in weekdays
            Box(Modifier.size(34.dp).clip(CircleShape).background(if (on) tone else Kit.Canvas)
                .then(if (on) Modifier else Modifier.border(1.dp, Kit.RowBorder, CircleShape)), Alignment.Center) {
                Text(day.take(2), fontFamily = Inter(), fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, fontSize = 11.5.sp,
                    color = if (on) Color.White else Kit.Muted)
            }
        }
    }
}

/** A small fact under its name ("Starts" / "Today"). */
@Composable
private fun ReviewFact(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontFamily = Inter(), fontSize = 11.5.sp, color = Kit.Muted)
        Text(value, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Kit.Ink, maxLines = 1)
    }
}

/** The shifts in turn as a line: each shift with its times, arrows between, and how often it swaps. */
@Composable
private fun TurnFlow(turns: List<ShiftTemplate>, turnBy: TurnBy) {
    FlowRow(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Kit.Canvas).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Each piece as tall as the shift pills, so the line stays centred.
        val centred: @Composable (@Composable () -> Unit) -> Unit = { piece -> Box(Modifier.height(32.dp), Alignment.Center) { piece() } }
        centred { Text("Take turns", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = Kit.Muted) }
        turns.forEachIndexed { index, turn ->
            if (index > 0) centred { Icon(Icons.Outlined.ArrowForward, null, Modifier.size(15.dp), tint = Kit.Muted) }
            val turnTone = dayPartColor(dayPartOf(turn.start))
            Row(Modifier.height(32.dp).clip(RoundedCornerShape(50)).background(Color.White).border(1.dp, turnTone.copy(alpha = 0.6f), RoundedCornerShape(50))
                .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(turn.picture, null, Modifier.size(14.dp), tint = turnTone)
                Text(turn.name, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Kit.Ink, maxLines = 1)
                Text(turn.times, fontFamily = Inter(), fontSize = 11.5.sp, color = Kit.Muted, maxLines = 1)
            }
        }
        centred {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Repeat, null, Modifier.size(15.dp), tint = Kit.Muted)
                Text(if (turnBy == TurnBy.DAY) "Swap every day" else "Swap every week", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = Kit.Ink)
            }
        }
    }
}

/** People in even columns: their role's picture, name and role; no frames. */
@Composable
private fun ReviewPeople(people: List<ShiftStaff>, roles: List<TemplateRoleDto>, narrow: Boolean) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when { narrow -> 2; maxWidth >= 760.dp -> 4; maxWidth >= 520.dp -> 3; else -> 2 }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            people.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { person ->
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            PersonFace(person, roles, 32.dp)
                            Column(Modifier.weight(1f)) {
                                Text(person.name.ifBlank { "Staff member" }, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(roleName(person.roles), fontFamily = Inter(), fontSize = 11.5.sp, color = Kit.Muted, maxLines = 1)
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** How the shift will look: its icon, name, times and how long it is (once both hours are picked). */
@Composable
private fun ShiftPreview(name: String, from: LocalTime?, until: LocalTime?, icon: String?) {
    if (from == null || until == null || from == until) return
    val shift = ShiftTemplate("", name.trim().ifBlank { "New shift" }, from, until, icon = icon)
    val tone = dayPartColor(dayPartOf(from))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Kit.Canvas).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(tone.copy(alpha = 0.13f)), Alignment.Center) {
            Icon(shift.picture, null, Modifier.size(19.dp), tint = tone)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(shift.name, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${shift.times} · ${hoursText(shift.minutes)}" + if (shift.overnight) " · ends next day" else "", fontFamily = Inter(), fontSize = 12.sp,
                color = Kit.Muted, maxLines = 1)
        }
    }
}

/** Who a shift is for: Everyone, or some of the paid roles, each a chip with its picture. */
@Composable
private fun ForToggles(roles: List<TemplateRoleDto>, chosen: Set<String>, onChange: (Set<String>) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ForChip("Everyone", chosen.isEmpty(), { RoleFace(null, 26.dp) }) { onChange(emptySet()) }
        roles.forEach { role -> ForChip(role.name, role.id in chosen, { RoleFace(role, 26.dp) }) { onChange(if (role.id in chosen) chosen - role.id else chosen + role.id) } }
    }
    Text(if (chosen.isEmpty()) "Anyone who gets paid can be put on it." else "Only people with these roles can be put on it.",
        fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
}

/** One choice of who a shift is for: the role's picture and name; soft green with a tick when it's chosen. */
@Composable
private fun ForChip(text: String, selected: Boolean, leading: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.height(38.dp).clip(RoundedCornerShape(50)).background(if (selected) Kit.GreenSoft else Color.White)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) Kit.Green else Kit.Border, RoundedCornerShape(50))
            .pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick).padding(start = 6.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        leading()
        Text(text, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = if (selected) Kit.Green else Kit.Ink, maxLines = 1)
        if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(15.dp), tint = Kit.Green)
    }
}

/**
 * A person as their role's picture, not initials (user, 2026-12-09: "show the icon, not AD BD"): the first of their paid
 * roles; initials only for someone with none.
 */
@Composable
private fun PersonFace(person: ShiftStaff, roles: List<TemplateRoleDto>, size: Dp) {
    val role = roles.firstOrNull { r -> person.roles.any { it.equals(r.name, ignoreCase = true) } }
    if (role != null) RoleFace(role, size) else ShiftAvatar(person.name, size)
}

private fun daysAWeek(count: Int) = when (count) {
    0 -> "None yet"
    1 -> "1 day a week"
    7 -> "Every day"
    else -> "$count days a week"
}

private fun weekdaysText(weekdays: Set<Int>) = when {
    weekdays.isEmpty() -> "None yet"
    weekdays.size == 7 -> "Every day"
    weekdays == (0..4).toSet() -> "Monday to Friday"
    weekdays == setOf(5, 6) -> "Weekend"
    weekdays.size == 1 -> WeekdayNames[weekdays.first()]
    else -> weekdays.sorted().joinToString(", ") { WeekdayNames[it].take(3) }
}

private fun longDay(date: LocalDate, today: LocalDate) =
    "${WeekdayNames[date.dayOfWeek.ordinal]} ${date.day} ${date.month.name.lowercase().replaceFirstChar { it.uppercase() }}" + if (date.year != today.year) " ${date.year}" else ""

/** When a saved shift runs, in a few words; null when it isn't on any day yet. */
private fun planText(shift: ShiftTemplate, withPeople: Boolean = true): String? {
    val from = shift.startsOn ?: return null
    if (shift.weekdays.isEmpty()) return null
    val until = shift.lengthUnit?.let { unit -> daysFrom(from, shift.weekdays, unit.lastDay(from, shift.lengthCount)).lastOrNull() ?: unit.lastDay(from, shift.lengthCount) }
    return weekdaysText(shift.weekdays) + " · " + (until?.let { "till ${it.weekdayShort()} ${it.shortDay()}" } ?: "Forever") +
        (if (withPeople && shift.people.isNotEmpty()) " · ${if (shift.people.size == 1) "1 person" else "${shift.people.size} people"}" else "")
}

/** What stopped a save, on top of the plan: red, with what the server said. */
@Composable
private fun SaveProblem(message: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Kit.Danger.copy(alpha = 0.07f)).border(1.dp, Kit.Danger.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(22.dp), tint = Kit.Danger)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Couldn't save", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = Kit.Danger)
            Text(message, fontFamily = Inter(), fontSize = 12.5.sp, lineHeight = 17.sp, color = Kit.Ink)
        }
    }
}

private fun TurnBy.everyText() = if (this == TurnBy.DAY) "every day" else "every week"

private fun shiftsText(count: Int) = if (count == 1) "1 shift" else "$count shifts"

/** People to tick, in even columns: their role's picture, name, role, and a tick circle. */
@Composable
private fun PeopleGrid(people: List<ShiftStaff>, roles: List<TemplateRoleDto>, chosen: Set<String>, busy: Map<String, ShiftTemplate> = emptyMap(), onToggle: (ShiftStaff) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 540.dp) 3 else 2
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            people.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { person ->
                        val selected = person.id in chosen
                        // Already on another shift at these hours: red once ticked, a note in amber before.
                        val other = busy[person.id]
                        val clash = selected && other != null
                        Row(
                            Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(when { clash -> Kit.Danger.copy(alpha = 0.06f); selected -> Kit.GreenSoft; else -> Color.White })
                                .border(if (selected) 1.5.dp else 1.dp, when { clash -> Kit.Danger; selected -> Kit.Green; else -> Kit.Border }, RoundedCornerShape(10.dp))
                                .pointerHoverIcon(PointerIcon.Hand).clickable { onToggle(person) }.padding(horizontal = 9.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            PersonFace(person, roles, 34.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(person.name.ifBlank { "Staff member" }, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (other != null) Text("On ${other.name} ${other.times}", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp,
                                    color = if (clash) Kit.Danger else Kit.Amber, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                else Text(roleName(person.roles), fontFamily = Inter(), fontSize = 11.sp, color = Kit.Muted, maxLines = 1)
                            }
                            Box(Modifier.size(20.dp).clip(CircleShape).background(when { clash -> Kit.Danger; selected -> Kit.Green; else -> Color.White })
                                .border(1.5.dp, when { clash -> Kit.Danger; selected -> Kit.Green; else -> Kit.Faint }, CircleShape), Alignment.Center) {
                                if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(13.dp), tint = Color.White)
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/**
 * Taking turns, all in one grey box so it reads as part of it (user, 2026-12-09: "put it inside a box so it's visible it's
 * inside take turns"): first the shifts it swaps with, picked by hand and numbered in the order picked; then by day or by week,
 * and one table of who works which (user, 2026-12-09: "only one table with people; week: the first week and the next week;
 * day: the first day and the second day; the other days go on that way; make it super clear").
 */
@Composable
private fun TurnsEditor(
    turns: List<ShiftTemplate>, choices: List<ShiftTemplate>, turnBy: TurnBy, people: List<ShiftStaff>, roles: List<TemplateRoleDto>, starts: Map<String, Int>,
    startDate: LocalDate, weekdays: Set<Int>, narrow: Boolean, onOthers: (List<ShiftTemplate>) -> Unit, onTurnBy: (TurnBy) -> Unit, onStart: (String, Int) -> Unit,
    canUndoSplit: Boolean, onUndoSplit: () -> Unit, onSplit: () -> Unit
) {
    val first = turns.first()
    val others = turns.drop(1)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Kit.Canvas).border(1.dp, Kit.RowBorder, RoundedCornerShape(12.dp))
            .padding(if (narrow) 12.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        TurnSection(
            if (others.isEmpty()) "Which shifts does ${first.name} swap with?" else "The shifts, in turn",
            if (others.isEmpty()) "Pick one or more. They take turns in the order you pick them." else null
        ) {
            TurnPicker(first, choices, others, narrow, onOthers)
        }
        if (others.isNotEmpty()) {
            TurnSection("Swap shifts") {
                com.saporini.mobile_desktop.core.components.OverviewTabs(listOf("Every day", "Every week"), if (turnBy == TurnBy.DAY) "Every day" else "Every week",
                    { onTurnBy(if (it == "Every day") TurnBy.DAY else TurnBy.WEEK) }, if (narrow) Modifier.fillMaxWidth() else Modifier.width(300.dp), height = 36.dp)
            }
            if (people.isEmpty()) Text("Pick who works it above to see who works which shift.", fontFamily = Inter(), fontSize = 12.5.sp, color = Kit.Muted)
            else TurnSection(
                "Who works which",
                "Pick one shift a person works. The rest follow.",
                action = if (people.size > 1) { {
                    if (canUndoSplit) TextLink("Undo split", Icons.AutoMirrored.Outlined.Undo, onUndoSplit)
                    else TextLink("Split them evenly", Icons.AutoMirrored.Outlined.CallSplit, onSplit)
                } } else null
            ) {
                TurnTable(turns, turnBy, people, roles, starts, startDate, weekdays, narrow, onStart)
                Text(
                    if (turnBy == TurnBy.DAY) "Then it starts again: day ${turns.size + 1} is like day 1." else "Then it starts again: week ${turns.size + 1} is like week 1.",
                    fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted
                )
            }
        }
    }
}

/** A part of the take-turns box: its title (with an action on the right), a short line, then what it holds. */
@Composable
private fun TurnSection(title: String, note: String? = null, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink)
                action?.invoke()
            }
            note?.let { Text(it, fontFamily = Inter(), fontSize = 12.sp, lineHeight = 16.sp, color = Kit.Muted) }
        }
        content()
    }
}

/**
 * The shifts it takes turns with: this one first (always turn 1), then every shift it can swap with as a tile; a click takes
 * one in (numbered in the order picked) or lets it go. Up to three others.
 */
@Composable
private fun TurnPicker(first: ShiftTemplate, choices: List<ShiftTemplate>, picked: List<ShiftTemplate>, narrow: Boolean, onChange: (List<ShiftTemplate>) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when { narrow -> 1; maxWidth >= 600.dp -> 3; else -> 2 }
        val full = picked.size >= 3
        // A picked shift removed meanwhile still shows, so it can be let go.
        val tiles: List<@Composable (Modifier) -> Unit> = (listOf(first) + choices + picked.filter { p -> choices.none { it.id == p.id } }).map { option ->
            val tile: @Composable (Modifier) -> Unit = { m ->
                val here = option.id == first.id
                val at = picked.indexOfFirst { it.id == option.id }
                TurnTile(option, number = if (here) 1 else if (at >= 0) at + 2 else null, here = here, enabled = here || at >= 0 || !full, modifier = m) {
                    onChange(if (at >= 0) picked.filter { it.id != option.id } else picked + option)
                }
            }
            tile
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { it(Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** One shift in the turn picker: its turn number (or an empty circle), picture, name and times; green once it's picked. */
@Composable
private fun TurnTile(shift: ShiftTemplate, number: Int?, here: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tone = dayPartColor(dayPartOf(shift.start))
    val picked = number != null && !here
    val hover = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        modifier.height(58.dp).alpha(if (enabled) 1f else 0.45f).clip(RoundedCornerShape(12.dp))
            .background(if (picked) Kit.GreenSoft else Color.White)
            .border(if (picked) 1.5.dp else 1.dp, when { picked -> Kit.Green; hovered && !here && enabled -> Kit.Green.copy(alpha = 0.5f); else -> Kit.Border }, RoundedCornerShape(12.dp))
            .then(if (here || !enabled) Modifier else Modifier.hoverable(hover).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (number != null) Box(Modifier.size(22.dp).clip(CircleShape).background(if (here) Kit.Ink else Kit.Green), Alignment.Center) {
            Text("$number", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color.White)
        } else Box(Modifier.size(22.dp).clip(CircleShape).background(Color.White).border(1.5.dp, if (hovered && enabled) Kit.Green.copy(alpha = 0.6f) else Kit.Faint, CircleShape))
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(tone.copy(alpha = 0.13f)), Alignment.Center) {
            Icon(shift.picture, null, Modifier.size(17.dp), tint = tone)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(shift.name, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (here) "This shift · ${shift.times}" else shift.times, fontFamily = Inter(), fontSize = 11.5.sp, color = Kit.Muted, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Who works which, one line per person: a column per day (or week) of one round, as many as the shifts in turn, each with
 * every shift as a pill (user, 2026-12-09: "it was better with selection"); picking one moves the other columns with it.
 */
@Composable
private fun TurnTable(
    turns: List<ShiftTemplate>, turnBy: TurnBy, people: List<ShiftStaff>, roles: List<TemplateRoleDto>, starts: Map<String, Int>, startDate: LocalDate,
    weekdays: Set<Int>, narrow: Boolean, onStart: (String, Int) -> Unit
) {
    val count = turns.size
    // Under each column its dates: a week from its Monday (turns count from the Monday of the start), a day as the shift's own days.
    val dates: List<String> = if (turnBy == TurnBy.WEEK) (0 until count).map { week ->
        val from = startDate.weekStart().plus(DatePeriod(days = week * 7))
        val until = from.plus(DatePeriod(days = 6))
        if (from.month == until.month) "${from.day} – ${until.shortDay()}" else "${from.shortDay()} – ${until.shortDay()}"
    } else generateSequence(startDate) { it.plus(DatePeriod(days = 1)) }.take(70)
        .filter { weekdays.isEmpty() || it.dayOfWeek.ordinal in weekdays }.take(count).map { "${it.weekdayShort()} ${it.shortDay()}" }.toList()
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).border(1.dp, Kit.Border, RoundedCornerShape(12.dp))) {
        // On a phone each person's name sits above their line, so the days (or weeks) get the whole width.
        val nameWidth = if (narrow) 0.dp else 190.dp
        val column = maxOf(if (narrow) 100.dp else 130.dp, (maxWidth - nameWidth - if (narrow) 10.dp else 8.dp) / count)
        // The heading's grey and the lines go to the edge, also when the columns leave a little room.
        val rowWidth = maxOf(maxWidth, nameWidth + column * count)
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row(Modifier.width(rowWidth).background(Kit.Canvas).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(if (narrow) 5.dp else nameWidth))
                (0 until count).forEach { index ->
                    Column(Modifier.width(column), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(if (turnBy == TurnBy.DAY) "Day ${index + 1}" else "Week ${index + 1}", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            color = Kit.Ink, maxLines = 1)
                        dates.getOrNull(index)?.let { Text(it, fontFamily = Inter(), fontSize = 10.5.sp, color = Kit.Muted, maxLines = 1) }
                    }
                }
            }
            people.forEachIndexed { row, person ->
                if (row > 0) Box(Modifier.width(rowWidth).height(1.dp).background(Kit.RowBorder))
                val start = (starts[person.id] ?: 0).mod(count)
                val who: @Composable (Modifier) -> Unit = { m ->
                    Row(m.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PersonFace(person, roles, if (narrow) 22.dp else 26.dp)
                        Text(person.name, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = Kit.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (narrow) who(Modifier.width(rowWidth).padding(top = 9.dp))
                Row(Modifier.padding(start = if (narrow) 5.dp else 0.dp).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!narrow) who(Modifier.width(nameWidth))
                    (0 until count).forEach { index ->
                        // Every shift as a pill, theirs picked; picking one here moves the other columns with it.
                        FlowRow(Modifier.width(column).padding(horizontal = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            turns.forEachIndexed { at, turn -> StartPill(turn, at == (start + index) % count) { onStart(person.id, (at - index).mod(count)) } }
                        }
                    }
                }
            }
        }
    }
}

/** One shift a person can work in a column: its picture and name, in its part of the day's colour once it's theirs. */
@Composable
private fun StartPill(turn: ShiftTemplate, on: Boolean, onClick: () -> Unit) {
    val tone = dayPartColor(dayPartOf(turn.start))
    Row(
        Modifier.height(32.dp).clip(RoundedCornerShape(50)).background(if (on) tone.copy(alpha = 0.14f) else Color.White)
            .border(if (on) 1.5.dp else 1.dp, if (on) tone else Kit.Border, RoundedCornerShape(50)).pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick).padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(turn.picture, null, Modifier.size(14.dp), tint = if (on) tone else Kit.Muted)
        Text(turn.name, fontFamily = Inter(), fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, fontSize = 12.sp, color = if (on) Kit.Ink else Kit.Muted, maxLines = 1)
    }
}

/** A quick choice: a small button with a frame, so it reads as something to click; a tick and green when it's what's picked. */
@Composable
private fun QuickPick(text: String, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.height(30.dp).clip(RoundedCornerShape(50)).background(if (active) Kit.GreenSoft else Color.White)
            .border(if (active) 1.5.dp else 1.dp, if (active) Kit.Green else Kit.Border, RoundedCornerShape(50))
            .pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick).padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (active) Icon(Icons.Outlined.Check, null, Modifier.size(13.dp), tint = Kit.Green)
        Text(text, fontFamily = Inter(), fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, fontSize = 12.5.sp, color = if (active) Kit.Green else Kit.Ink, maxLines = 1)
    }
}

/** One way to say how long: a tick on the left like the shift cards, soft green when it's the one picked. */
@Composable
private fun DurationOption(title: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(if (selected) Kit.GreenSoft else Color.White)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) Kit.Green else Kit.Border, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(if (selected) Kit.Green else Color.White).border(1.5.dp, if (selected) Kit.Green else Kit.Border, CircleShape), Alignment.Center) {
            if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(13.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = Kit.Ink)
            content()
        }
    }
}

/** Days, weeks or months. */
@Composable
private fun UnitTabs(unit: LengthUnit, active: Boolean, onPick: (LengthUnit) -> Unit) {
    Row(Modifier.height(36.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).border(1.dp, Kit.Border, RoundedCornerShape(8.dp)).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        LengthUnit.entries.forEach { option ->
            val chosen = option == unit && active
            Box(Modifier.fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(if (chosen) Kit.Green.copy(alpha = 0.14f) else Color.Transparent)
                .clickable { onPick(option) }.padding(horizontal = 10.dp), Alignment.Center) {
                Text(option.label, fontFamily = Inter(), fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium, fontSize = 12.5.sp, color = if (chosen) Kit.Green else Kit.Ink, maxLines = 1)
            }
        }
    }
}

/** A small number with minus and plus, from 1 to [most]. */
@Composable
private fun CountStepper(value: Int, most: Int, onChange: (Int) -> Unit) {
    val step: @Composable (androidx.compose.ui.graphics.vector.ImageVector, String, Boolean, () -> Unit) -> Unit = { icon, label, enabled, click ->
        Box(Modifier.size(34.dp).clickable(enabled = enabled, onClick = click), Alignment.Center) {
            Icon(icon, label, Modifier.size(17.dp), tint = if (enabled) Kit.Ink else Kit.Faint)
        }
    }
    Row(Modifier.height(36.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).border(1.dp, Kit.Border, RoundedCornerShape(8.dp)),
        verticalAlignment = Alignment.CenterVertically) {
        step(Icons.Outlined.Remove, "Less", value > 1) { onChange(value - 1) }
        Text("$value", Modifier.widthIn(min = 26.dp), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = Kit.Ink, textAlign = TextAlign.Center, maxLines = 1)
        step(Icons.Outlined.Add, "More", value < most) { onChange(value + 1) }
    }
}

/**
 * The menu of an empty day: the usual shift times (one click adds that shift for [person] on [date]) and "more days",
 * which opens the planner with them ticked.
 */
@Composable
internal fun QuickAddMenu(expanded: Boolean, onDismiss: () -> Unit, person: ShiftStaff?, date: LocalDate, onPick: (ShiftTemplate) -> Unit, onMore: () -> Unit) {
    val templates by ShiftTemplates.all.collectAsState()
    DropdownMenu(expanded, onDismiss, offset = DpOffset(0.dp, 4.dp), shape = RoundedCornerShape(12.dp), containerColor = Color.White, shadowElevation = 8.dp,
        modifier = Modifier.width(250.dp)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (person != null) ShiftAvatar(person.name, 30.dp)
            Column {
                Text(person?.name ?: "Add a shift", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${date.weekdayShort()} ${date.shortDay()}", fontFamily = Inter(), fontSize = 11.sp, color = Kit.Muted)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Border))
        if (person != null && templates.isNotEmpty()) {
            Text("PUT ON", Modifier.padding(start = 14.dp, top = 8.dp, bottom = 2.dp), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 10.sp,
                letterSpacing = 0.6.sp, color = Kit.Muted)
            templates.forEach { template ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { onPick(template) }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(dayPartColor(dayPartOf(template.start))))
                    Text(template.name, Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink, maxLines = 1)
                    Text(template.times, fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Kit.Muted)
                }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Kit.Border))
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp).padding(bottom = 4.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onMore)
                .padding(horizontal = 8.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(Icons.Outlined.EditCalendar, null, Modifier.size(17.dp), tint = Kit.Green)
            Text(if (person == null) "Choose who and when…" else "More days…", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Green)
        }
    }
}

// ---------- The usual shift times ----------

/** The restaurant's usual shifts, each with who it's for; a click changes one, and Add shift adds one. */
@Composable
internal fun ShiftTimesDialog(onAdd: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val templates by ShiftTemplates.all.collectAsState()
    var editing by remember { mutableStateOf<ShiftTemplate?>(null) }
    var adding by remember { mutableStateOf(false) }
    AppDialog(
        "Usual shifts", onDismiss, maxWidth = 620.dp,
        subtitle = "Pick one when you plan, instead of typing times.",
        buttons = {
            // A new shift is made in Plan shifts, with its days and people (user, 2026-12-09).
            KitButton("Add shift", { if (onAdd != null) onAdd() else adding = true }, style = ButtonStyle.SECONDARY, icon = Icons.Outlined.Add)
            KitButton("Done", onDismiss, icon = Icons.Outlined.Check)
        }
    ) {
        if (templates.isEmpty()) Text("No usual shifts yet.", fontFamily = Inter(), fontSize = 13.sp, color = Kit.Muted)
        templates.forEach { template ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).border(1.dp, Kit.Border, RoundedCornerShape(12.dp))
                    .clickable { editing = template }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val tone = dayPartColor(dayPartOf(template.start))
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tone.copy(alpha = 0.13f)), Alignment.Center) {
                    Icon(template.picture, null, Modifier.size(18.dp), tint = tone)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(template.name, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = Kit.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${template.times} · ${hoursText(template.minutes)} · ${template.forWhom}", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Outlined.Edit, "Change ${template.name}", Modifier.size(17.dp), tint = Kit.Muted)
            }
        }
        Text("A shift that ends at or before its start ends the next day (for example 17:00–00:30).", fontFamily = Inter(), fontSize = 11.sp, color = Kit.Muted)
    }
    if (adding || editing != null) ShiftTemplateDialog(editing, onDismiss = { adding = false; editing = null }) { adding = false; editing = null }
}

// ---------- Pieces ----------

/** A time in 15-minute steps, picked from a grid that opens at the chosen time. */
@Composable
internal fun ShiftTimeField(
    label: String, value: LocalTime?, modifier: Modifier = Modifier, hint: String? = null, problem: String? = null,
    // Where the list opens while nothing is picked (by default 09:00).
    near: LocalTime? = null,
    // Minutes between the choices: 15 for planning; 5 where real clock times are set (worked hours), since nobody clocks in on the quarter.
    stepMinutes: Int = 15,
    onChange: (LocalTime) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    // On a phone two of these share a line with a remove button, so the clock icon makes way for the time.
    val narrow = LocalNarrowDialog.current
    FieldBlock(label, modifier, hint = hint, problem = problem) {
        Box {
            Row(
                Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(8.dp)).background(Color.White)
                    .border(1.dp, when { open -> Kit.Green; problem != null -> Kit.Danger; else -> FormColors.Border }, RoundedCornerShape(8.dp)).clickable { open = true }
                    .padding(horizontal = if (narrow) 10.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (narrow) 6.dp else 9.dp)
            ) {
                if (!narrow) Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp), tint = if (value == null) Kit.Muted else Kit.Ink)
                // Nothing chosen for a new shift (user, 2026-12-09: "don't put the hours by default, make it Select hour").
                Text(value?.hhmm() ?: "Select hour", Modifier.weight(1f), fontFamily = Inter(), fontWeight = if (value == null) FontWeight.Normal else FontWeight.SemiBold,
                    fontSize = 14.sp, color = if (value == null) Kit.Faint else Kit.Ink, maxLines = 1, softWrap = false)
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(16.dp), tint = Kit.Ink)
            }
            DropdownMenu(open, { open = false }, offset = DpOffset(0.dp, 4.dp), shape = RoundedCornerShape(12.dp), containerColor = Color.White, shadowElevation = 8.dp) {
                val slots = (0 until 24 * 60 / stepMinutes).map { (it * stepMinutes).let { m -> LocalTime(m / 60, m % 60) } }
                val rows = slots.chunked(4)
                val scroll = rememberScrollState()
                val step = with(LocalDensity.current) { 36.dp.toPx() }
                LaunchedEffect(Unit) {
                    val shown = value ?: near ?: LocalTime(9, 0)
                    // The row of the nearest choice, also for a time between two (a real clock-in at 08:57).
                    val row = ((shown.hour * 60 + shown.minute) / stepMinutes / 4).coerceIn(0, rows.lastIndex)
                    scroll.scrollTo(((row - 2).coerceAtLeast(0) * step).roundToInt())
                }
                Column(Modifier.width(250.dp).height(240.dp).verticalScroll(scroll).padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEach { slot ->
                                val selected = slot == value
                                Box(
                                    Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(16.dp)).background(if (selected) Kit.Green else Color.Transparent)
                                        .clickable { onChange(slot); open = false },
                                    Alignment.Center
                                ) {
                                    Text(slot.hhmm(), fontFamily = Inter(), fontWeight = if (selected) FontWeight.Bold else if (slot.minute == 0) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 12.sp, color = when { selected -> Color.White; slot.minute == 0 -> Kit.Ink; else -> Kit.Muted })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A part of a step as a flat white box: a hairline frame and no shadow (user, 2026-12-09: "very modern, not too much shadow in
 * the boxes"), its title with a short detail and an action on the right, then what's in it.
 */
@Composable
private fun PlanCard(
    title: String, detail: String? = null, action: (@Composable () -> Unit)? = null, modifier: Modifier = Modifier, missing: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    // Something still to fill in, after Next was clicked: a red frame and what's missing, until it's filled.
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)
            .border(if (missing != null) 1.5.dp else 1.dp, if (missing != null) Kit.Danger else Kit.Border, RoundedCornerShape(14.dp))
            .padding(start = 18.dp, end = 14.dp, top = 14.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, color = Kit.Ink)
            Text(detail.orEmpty(), Modifier.weight(1f), fontFamily = Inter(), fontSize = 12.5.sp, color = Kit.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            action?.invoke()
        }
        missing?.let {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(16.dp), tint = Kit.Danger)
                Text(it, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = Kit.Danger)
            }
        }
        content()
    }
}

/** On top of the plan, inside a role: whose version of the shift this is, with an action on the right (user, 2026-12-09). */
@Composable
private fun VersionNote(
    icon: androidx.compose.ui.graphics.vector.ImageVector, tone: Color, title: String, detail: String, action: (@Composable () -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tone.copy(alpha = 0.07f)).border(1.dp, tone.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(tone.copy(alpha = 0.14f)), Alignment.Center) { Icon(icon, null, Modifier.size(16.dp), tint = tone) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
            Text(detail, fontFamily = Inter(), fontSize = 12.sp, lineHeight = 16.sp, color = Kit.Muted)
        }
        action?.invoke()
    }
}

@Composable
private fun TextLink(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(icon, null, Modifier.size(15.dp), tint = Kit.Green)
        Text(text, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green, maxLines = 1)
    }
}

/** Three choices a row when each gets about 170 dp, else two. */
private fun planColumns(width: Dp): Int = if (width >= 170.dp * 3 + 16.dp) 3 else 2

/**
 * One usual shift (redone again 2026-12-09, user: "make the card of the shift very nice, with the icons of the users that are
 * there"): a band in the colour of its part of the day with the figures of the roles on it, each with how many of its people
 * work it (the roles it's for while nobody is on it yet), the shift's icon and the pencil; then name, times, length and who
 * it's for; a soft strip at the foot with when it runs, how many people and the roles with their own version.
 */
@Composable
private fun TemplateCard(
    shift: ShiftTemplate, crew: List<Pair<TemplateRoleDto?, Int?>>, people: Int, selected: Boolean, modifier: Modifier, compact: Boolean,
    plan: String?, owns: List<TemplateRoleDto>, ownOf: String?, clashesWith: List<ShiftTemplate> = emptyList(), onEdit: () -> Unit, onClick: () -> Unit
) {
    val tone = dayPartColor(dayPartOf(shift.start))
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    // Smaller figures, and every role on it shown: they share the band's width (user, 2026-12-09: "no need to make them this
    // big, make them so all are included").
    val figure = if (compact) 36.dp else 48.dp
    Surface(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(16.dp), color = Color.White, interactionSource = interaction,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, when { selected -> Kit.Green; hovered -> tone.copy(alpha = 0.55f); else -> Kit.Border }),
        shadowElevation = if (hovered) 6.dp else 1.dp
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(if (compact) 76.dp else 92.dp)
                .background(Brush.verticalGradient(listOf(tone.copy(alpha = 0.05f), tone.copy(alpha = 0.19f))))) {
                Box(Modifier.align(Alignment.TopStart).padding(10.dp).size(32.dp).clip(RoundedCornerShape(10.dp)).background(Color.White), Alignment.Center) {
                    Icon(shift.picture, null, Modifier.size(18.dp), tint = tone)
                }
                Row(Modifier.align(Alignment.TopEnd).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (selected) Box(Modifier.size(22.dp).clip(CircleShape).background(Kit.Green), Alignment.Center) {
                        Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), tint = Color.White)
                    }
                    Box(Modifier.size(32.dp).clip(CircleShape).background(Color.White).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onEdit), Alignment.Center) {
                        Icon(Icons.Outlined.Edit, "Change ${shift.name}", Modifier.size(16.dp), tint = Kit.Ink)
                    }
                }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp, Alignment.CenterHorizontally)) {
                    crew.forEach { (role, count) -> CrewFigure(role, count, Modifier.weight(1f, fill = false).widthIn(max = figure).aspectRatio(1f)) }
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(shift.name, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = if (compact) 14.sp else 15.5.sp, color = Kit.Ink,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(shift.times, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = Kit.Ink, maxLines = 1)
                    Box(Modifier.size(3.dp).clip(CircleShape).background(Kit.Faint))
                    Text(hoursText(shift.minutes) + if (shift.overnight) " · ends next day" else "", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(if (shift.roles.isEmpty()) "For everyone" else "For ${namesText(shift.roles)}", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.RowBorder))
            FlowRow(
                Modifier.fillMaxWidth().background(Kit.Canvas).padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Some of its people also work another shift at the same time (saved before the check, user 2026-12-09).
                if (clashesWith.isNotEmpty()) CardPill(Kit.Danger, Kit.Danger.copy(alpha = 0.09f)) {
                    Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(12.dp), tint = Kit.Danger)
                    Text(if (clashesWith.size == 1) "Same people as ${clashesWith.single().name} at the same time" else "Same people as ${clashesWith.size} shifts at the same time",
                        fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Kit.Danger, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                plan?.let {
                    CardPill(Kit.Green, Kit.GreenSoft) {
                        Icon(Icons.Outlined.CalendarToday, null, Modifier.size(12.dp), tint = Kit.Green)
                        Text(it, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Kit.Green, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                CardPill(Kit.Ink, Color.White, border = true) {
                    Icon(Icons.Outlined.Groups, null, Modifier.size(13.dp), tint = Kit.Muted)
                    Text(when (people) { 0 -> "Nobody yet"; 1 -> "1 person"; else -> "$people people" }, fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 11.sp,
                        color = Kit.Ink, maxLines = 1)
                }
                if (owns.isNotEmpty()) CardPill(Kit.Purple, Kit.Purple.copy(alpha = 0.09f)) {
                    Icon(Icons.AutoMirrored.Outlined.CallSplit, null, Modifier.size(12.dp), tint = Kit.Purple)
                    SmallRolePictures(owns)
                    Text(if (owns.size == 1) "${owns.single().name} has its own" else "${owns.size} roles have their own", fontFamily = Inter(),
                        fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Kit.Purple, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                ownOf?.let {
                    CardPill(Kit.Purple, Kit.Purple.copy(alpha = 0.09f)) {
                        Icon(Icons.AutoMirrored.Outlined.CallSplit, null, Modifier.size(12.dp), tint = Kit.Purple)
                        Text(it, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Kit.Purple, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** A role's figure standing on a shift card's band, with how many of its people work the shift; null = everyone. */
@Composable
private fun CrewFigure(role: TemplateRoleDto?, count: Int?, modifier: Modifier) {
    Box(modifier) {
        if (role != null) Image(painterResource(categoryPicture(role).image), role.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else Box(Modifier.align(Alignment.Center).fillMaxSize(0.7f).clip(CircleShape).background(Color.White), Alignment.Center) {
            Icon(Icons.Outlined.Groups, "Everyone", Modifier.fillMaxSize(0.6f), tint = Kit.Blue)
        }
        count?.let {
            Box(Modifier.align(Alignment.BottomEnd).padding(bottom = 3.dp).clip(RoundedCornerShape(50)).background(Kit.Ink).padding(horizontal = 5.dp)) {
                Text("$it", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 10.sp, color = Color.White, maxLines = 1)
            }
        }
    }
}

/** A role's picture in a small round tile of its colour (everyone: the group icon). */
@Composable
private fun RoleFace(role: TemplateRoleDto?, size: Dp) {
    val look = role?.let { categoryPicture(it) }
    Box(Modifier.size(size).clip(CircleShape).background((look?.color ?: Kit.Blue).copy(alpha = 0.14f)), Alignment.Center) {
        if (look != null) Image(painterResource(look.image), role.name, Modifier.fillMaxSize().padding(size * 0.06f), contentScale = ContentScale.Fit)
        else Icon(Icons.Outlined.Groups, null, Modifier.size(size * 0.6f), tint = Kit.Blue)
    }
}

/** A small rounded pill on a shift card's strip. */
@Composable
private fun CardPill(tone: Color, background: Color, border: Boolean = false, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.height(24.dp).clip(RoundedCornerShape(50)).background(background)
            .then(if (border) Modifier.border(1.dp, Kit.Border, RoundedCornerShape(50)) else Modifier).padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp), content = content
    )
}

/** Roles as their small pictures, overlapping a little. */
@Composable
private fun SmallRolePictures(roles: List<TemplateRoleDto>) {
    Row(horizontalArrangement = Arrangement.spacedBy((-5).dp)) {
        roles.take(3).forEach { role ->
            Box(Modifier.size(18.dp).clip(CircleShape).background(Color.White).border(1.dp, Kit.Border, CircleShape).padding(1.dp), Alignment.Center) {
                Image(painterResource(categoryPicture(role).image), role.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
    }
}

/**
 * Who's on a shift, by role: each paid role with how many of its people work it (someone counts once, under the first of
 * their roles the shift is for; null = none of them). Nobody on it yet: the roles it's for, without a count.
 */
private fun crewOf(shift: ShiftTemplate, staff: List<ShiftStaff>, roles: List<TemplateRoleDto>): List<Pair<TemplateRoleDto?, Int?>> {
    val on = staff.filter { it.id in shift.people }
    if (on.isEmpty()) return if (shift.roles.isEmpty()) listOf(null to null) else shift.roles.map { r -> (roles.firstOrNull { it.id == r.id } ?: r) to null }
    val byRole = on.groupBy { person -> roles.firstOrNull { r -> shift.includes(r.id) && person.roles.any { it.equals(r.name, ignoreCase = true) } } }
    return roles.mapNotNull { r -> byRole[r]?.let { r to it.size } } + listOfNotNull(byRole[null]?.let { null to it.size })
}

/**
 * The first step: every usual shift as a card, sorted by when it starts (user, 2026-12-09: "show all the shifts that exist"),
 * only a role's or a person's when picked in Filters, and Add shift as the green button at the top right. With none yet, a
 * page says so with Add shift. One-off hours are the day window's.
 */
@Composable
private fun ShiftCards(
    all: List<ShiftTemplate>, staff: List<ShiftStaff>, roles: List<TemplateRoleDto>, filterRole: String?, filterPerson: String?,
    onFilter: (String?, String?) -> Unit, chosen: String?, onPick: (String) -> Unit, onEdit: (ShiftTemplate) -> Unit, onAdd: () -> Unit,
    drafts: List<ShiftDraft> = emptyList(), onResume: (ShiftDraft) -> Unit = {}, onRemoveDraft: (ShiftDraft) -> Unit = {}
) {
    if (all.isEmpty()) { NoShiftsYet(onAdd) { DraftsBox(drafts, onResume, onRemoveDraft) }; return }
    val narrow = LocalNarrowDialog.current
    val role = roles.firstOrNull { it.id == filterRole }
    val person = staff.firstOrNull { it.id == filterPerson }
    val listed = (if (role == null) all else all.forRole(role.id)).filter { person == null || person.id in it.people }
        .sortedWith(compareBy({ it.start }, { it.name.lowercase() }))
    val cards: List<@Composable (Modifier) -> Unit> = listed.map { option ->
        val owns = all.ownVersionsOf(option).map { it.roles.single() }
        val ownOf = all.sharedOf(option)?.let { "${option.roles.single().name}'s own version" }
        val clashesWith = option.planWhen?.let { all.peopleClashes(option.id, it, option.people.keys, option.turnShifts) }.orEmpty().map { it.first }
        val card: @Composable (Modifier) -> Unit = { m ->
            TemplateCard(option, crewOf(option, staff, roles), staff.count { it.id in option.people }, chosen == option.id, m, compact = narrow,
                plan = planText(option, withPeople = false), owns = owns, ownOf = ownOf, clashesWith = clashesWith, onEdit = { onEdit(option) }) { onPick(option.id) }
        }
        card
    }
    val filtered = role != null || person != null
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(when { !filtered -> shiftsText(all.size); all.size == 1 -> "${listed.size} of 1 shift"; else -> "${listed.size} of ${all.size} shifts" },
                Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Kit.Ink)
            ShiftFilters(all, staff, roles, role, person, onFilter)
            KitButton("Add shift", onAdd, icon = Icons.Outlined.Add)
        }
        if (filtered) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically) {
            role?.let { FilterTag(it.name, { onFilter(null, filterPerson) }) { RoleFace(it, 22.dp) } }
            person?.let { FilterTag(it.name, { onFilter(filterRole, null) }) { PersonFace(it, roles, 22.dp) } }
            TextLink("Clear filters", Icons.Outlined.Close) { onFilter(null, null) }
        }
        DraftsBox(drafts, onResume, onRemoveDraft)
        if (listed.isEmpty()) Column(Modifier.fillMaxWidth().padding(vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.EventBusy, null, Modifier.size(40.dp), tint = Kit.Faint)
            Text("No shifts for ${person?.name ?: role?.name}", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Kit.Ink,
                textAlign = TextAlign.Center)
            TextLink("Clear filters", Icons.Outlined.Close) { onFilter(null, null) }
        } else EvenGrid(cards)
    }
}

/**
 * Shifts started and left before they were created (user, 2026-12-09: "make it a draft, so I can come back to it"): a card
 * each, newest first, with how far it got; a click carries on where it was left, the bin deletes it (asked first).
 */
@Composable
private fun DraftsBox(drafts: List<ShiftDraft>, onResume: (ShiftDraft) -> Unit, onRemove: (ShiftDraft) -> Unit) {
    if (drafts.isEmpty()) return
    val narrow = LocalNarrowDialog.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Kit.Canvas).border(1.dp, Kit.Border, RoundedCornerShape(14.dp))
        .padding(if (narrow) 12.dp else 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.EditNote, null, Modifier.size(18.dp), tint = Kit.Muted)
            Text(if (drafts.size == 1) "1 draft" else "${drafts.size} drafts", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = Kit.Ink)
            Text("Not created yet", fontFamily = Inter(), fontSize = 12.5.sp, color = Kit.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val cards: List<@Composable (Modifier) -> Unit> = drafts.map { draft ->
            val card: @Composable (Modifier) -> Unit = { m -> DraftCard(draft, m, narrow, { onResume(draft) }) { onRemove(draft) } }
            card
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 620.dp) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                cards.chunked(columns).forEach { row ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** A draft: its icon, name, hours and the step it was left on, drawn with a dashed edge since it isn't a shift yet. */
@Composable
private fun DraftCard(draft: ShiftDraft, modifier: Modifier, compact: Boolean, onResume: () -> Unit, onRemove: () -> Unit) {
    val from = draft.start
    val until = draft.end
    val tone = from?.let { dayPartColor(dayPartOf(it)) } ?: Kit.Muted
    val picture = ShiftIcons.firstOrNull { it.first == draft.icon }?.second ?: from?.let { dayPartIcon(dayPartOf(it)) } ?: Icons.Outlined.Schedule
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val edge = if (hovered) Kit.Green else Kit.Faint
    Surface(onClick = onResume, modifier = modifier, shape = RoundedCornerShape(12.dp), color = Color.White, interactionSource = interaction) {
        Row(Modifier.fillMaxSize().drawWithContent {
            drawContent()
            drawRoundRect(edge, cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
        }.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(tone.copy(alpha = 0.12f)), Alignment.Center) {
                Icon(picture, null, Modifier.size(20.dp), tint = tone)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val untitled = draft.name.isBlank()
                Text(if (untitled) "Untitled shift" else draft.name.trim(), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 14.5.sp,
                    color = if (untitled) Kit.Muted else Kit.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val hours = if (from != null && until != null) "${from.hhmm()}–${until.hhmm()}" else "No hours yet"
                Text("$hours · Step ${draft.step.ordinal} of 3", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(32.dp).clip(CircleShape).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onRemove), Alignment.Center) {
                Icon(Icons.Outlined.DeleteOutline, "Delete draft", Modifier.size(18.dp), tint = Kit.Muted)
            }
            if (!compact) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Continue", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Green)
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Kit.Green)
            } else Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Continue", Modifier.size(20.dp), tint = Kit.Green)
        }
    }
}

/** No usual shift yet: the calendar picture, what to do and Add shift, in the middle of the window (and drafts under it). */
@Composable
private fun NoShiftsYet(onAdd: () -> Unit, below: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().heightIn(min = LocalDialogRoom.current ?: 0.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(190.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Kit.GreenSoft, Color.White))), Alignment.Center) {
            Image(painterResource(Res.drawable.shifts_planned), null, Modifier.size(140.dp), contentScale = ContentScale.Fit)
        }
        Spacer(Modifier.height(16.dp))
        Text("No shifts set yet", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.3).sp, color = Kit.Ink,
            textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text("Add your first shift: its times, the days it runs and who works it.", Modifier.widthIn(max = 380.dp), fontFamily = Inter(),
            fontSize = 13.5.sp, lineHeight = 19.sp, color = Kit.Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        KitButton("Add shift", onAdd, icon = Icons.Outlined.Add)
        Spacer(Modifier.height(28.dp))
        Box(Modifier.widthIn(max = 640.dp)) { below() }
    }
}

/**
 * Filters (one button, like every page): a role's shifts or a person's. Picking a role keeps a person only if they have it;
 * the people listed are that role's.
 */
@Composable
private fun ShiftFilters(
    all: List<ShiftTemplate>, staff: List<ShiftStaff>, roles: List<TemplateRoleDto>, role: TemplateRoleDto?, person: ShiftStaff?,
    onFilter: (String?, String?) -> Unit
) {
    val has = { p: ShiftStaff, r: TemplateRoleDto -> p.roles.any { it.equals(r.name, ignoreCase = true) } }
    PhoneOptionsButton(Icons.Outlined.FilterList, "Filters", listOfNotNull(role, person).size) { close ->
        if (roles.isNotEmpty()) {
            OptionGroup("Role")
            FilterLine("All roles", role == null, all.size, { onFilter(null, person?.id); close() }) { RoleFace(null, 26.dp) }
            roles.forEach { r ->
                FilterLine(r.name, r.id == role?.id, all.forRole(r.id).size, { onFilter(r.id, person?.takeIf { has(it, r) }?.id); close() }) { RoleFace(r, 26.dp) }
            }
        }
        val scoped = if (role == null) all else all.forRole(role.id)
        val people = staff.filter { role == null || has(it, role) }.sortedBy { it.name.lowercase() }
        if (people.isNotEmpty()) {
            OptionGroup("Person")
            FilterLine(if (role == null) "Everyone" else "Every ${role.name}", person == null, scoped.size, { onFilter(role?.id, null); close() }) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(Kit.Canvas), Alignment.Center) { Icon(Icons.Outlined.Person, null, Modifier.size(16.dp), tint = Kit.Muted) }
            }
            people.forEach { p ->
                FilterLine(p.name, p.id == person?.id, scoped.count { p.id in it.people }, { onFilter(role?.id, p.id); close() }) { PersonFace(p, roles, 26.dp) }
            }
        }
    }
}

/** One choice in Filters: a picture, the name, how many shifts, and a tick on the chosen one. */
@Composable
private fun FilterLine(text: String, selected: Boolean, count: Int, onClick: () -> Unit, leading: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).background(if (selected) Kit.GreenSoft else Color.Transparent)
        .clickable(onClick = onClick).heightIn(min = 40.dp).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        leading()
        Text(text, Modifier.weight(1f), fontFamily = Inter(), fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold, fontSize = 13.sp,
            letterSpacing = 0.sp, color = if (selected) Kit.Green else Kit.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("$count", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Muted)
        if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = Kit.Green)
    }
}

/** A filter that's on, as a pill: its picture, its name and × to take it off. */
@Composable
private fun FilterTag(text: String, onRemove: () -> Unit, leading: @Composable () -> Unit) {
    Row(
        Modifier.height(32.dp).clip(RoundedCornerShape(50)).background(Kit.GreenSoft).border(1.dp, Kit.Green.copy(alpha = 0.4f), RoundedCornerShape(50))
            .pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onRemove).padding(start = 5.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        leading()
        Text(text, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = Kit.Green, maxLines = 1)
        Icon(Icons.Outlined.Close, "Take off", Modifier.size(14.dp), tint = Kit.Green)
    }
}

/** Cards in even columns (three when each gets about 170 dp), each row one height. */
@Composable
private fun EvenGrid(cards: List<@Composable (Modifier) -> Unit>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = planColumns(maxWidth)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            cards.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** A built-in role's Salary figure, or the picture a restaurant picked for its own role (the general one otherwise). */
internal fun categoryPicture(role: TemplateRoleDto): com.saporini.mobile_desktop.admin.people.ui.RolePicture {
    val key = when (role.code) {
        "MANAGER" -> "salary_managers"; "WAITER" -> "salary_waiters"; "KITCHEN" -> "salary_kitchen"; "CLEANER" -> "salary_cleaning"
        "EXTRA_WORKER" -> "salary_extra"; else -> role.picture ?: com.saporini.mobile_desktop.admin.people.ui.DefaultRolePicture
    }
    return com.saporini.mobile_desktop.admin.people.ui.rolePicture(key) ?: com.saporini.mobile_desktop.admin.people.ui.RolePictures.first()
}

/**
 * Adds a usual shift or changes one: its name, start and end, and the roles it's for (Everyone, or some of the paid
 * roles). Saved on the server; [onDone] gets the saved shift's id (null when removed).
 */
@Composable
internal fun ShiftTemplateDialog(
    template: ShiftTemplate?, forRole: TemplateRoleDto? = null, initialRoles: Set<String> = emptySet(), rolePeople: Set<String> = emptySet(),
    staff: List<ShiftStaff> = emptyList(),
    // Opens another shift, in a role (its id) or in Shift for anyone (null): the fix for a clash that's changed there.
    onOpen: ((ShiftTemplate, String?) -> Unit)? = null,
    onDismiss: () -> Unit, onDone: (String?) -> Unit
) {
    val roleChoices by ShiftTemplates.roles.collectAsState()
    val all by ShiftTemplates.all.collectAsState()
    // Inside a role a shared shift's new times are only that role's (user, 2026-12-09: "only if I change it inside Waiters, it
    // updates only for waiters"). Its name stays everyone's, like an own version's, since that's what ties the two (MOCK).
    val splitting = forRole != null && template?.shared == true
    val nameLocked = splitting || (template != null && all.sharedOf(template) != null)
    var name by remember { mutableStateOf(template?.name.orEmpty()) }
    // A new shift starts with no hours: they're picked (user, 2026-12-09).
    var start by remember { mutableStateOf(template?.start) }
    var end by remember { mutableStateOf(template?.end) }
    var roleIds by remember { mutableStateOf(template?.roles?.map { it.id }?.toSet() ?: setOfNotNull(forRole?.id).ifEmpty { initialRoles }) }
    // Until one is picked it follows the start time.
    var icon by remember { mutableStateOf(template?.icon) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    // No shift twice where it's listed (user, 2026-12-09: "how can two shifts be with the same days?"): inside a role, none
    // with the same name or times; among the shared ones, none with the same name, nor the same times for the same people.
    // It says why and offers the fix there and then (user, 2026-12-09: "say everyone has a shift then; take the role off that
    // shift to create this one; handle every case here").
    val clash = if (start != null && end != null) shiftClash(all, roleChoices, template, name, start!!, end!!, roleIds, forRole) else null
    val edited = template == null || start != template.start || end != template.end || icon != template.icon
    // New hours can't put its people on two shifts at once (user, 2026-12-09).
    val hoursClashes = run {
        val plan = template?.planWhen
        val from = start
        val until = end
        if (template == null || plan == null || from == null || until == null || from == until ||
            (from == template.start && until == template.end)) emptyList()
        else {
            val who = if (splitting) template.people.keys intersect rolePeople else template.people.keys
            all.peopleClashes(template.id, PlanWhen(from, until, plan.weekdays, plan.from, plan.until), who, template.turnShifts)
                .map { (other, ids) -> other to staff.filter { it.id in ids }.sortedBy { it.name.lowercase() } }.filter { it.second.isNotEmpty() }
        }
    }
    var takingOffPeople by remember { mutableStateOf<Pair<ShiftTemplate, List<ShiftStaff>>?>(null) }
    val peopleView = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    // Add shift / Save can always be clicked; what stops it is shown and scrolled to (user, 2026-12-09).
    var tried by remember { mutableStateOf(false) }
    val nameView = remember { BringIntoViewRequester() }
    val hoursView = remember { BringIntoViewRequester() }
    val clashView = remember { BringIntoViewRequester() }
    var askRemove by remember { mutableStateOf(false) }
    var takingOff by remember { mutableStateOf<TakeOff?>(null) }
    val save = save@{
        val from = start ?: return@save
        val until = end ?: return@save
        busy = true; problem = null
        scope.launch {
            if (splitting && template != null && forRole != null) {
                val answer = ShiftTemplates.splitOff(template, forRole, rolePeople, from, until, icon, template)
                busy = false
                if (answer.problem == null) onDone(ShiftTemplates.all.value.ownVersion(template, forRole.id)?.id ?: template.id) else problem = answer.problem
                return@launch
            }
            // A shared shift renamed takes the roles' own versions with it, so they stay its own.
            val owns = template?.let { all.ownVersionsOf(it) }.orEmpty().takeIf { template?.name?.trim() != name.trim() }.orEmpty()
            val (answer, id) = ShiftTemplates.saveShift(template?.id, name.trim(), from, until, roleIds.toList(), icon)
            var later: String? = null
            if (answer == null) for (own in owns) {
                later = ShiftTemplates.save(own.id, name.trim(), own.start, own.end, own.roles.map { it.id }, own.icon)
                if (later != null) break
            }
            busy = false
            if (answer == null && later == null) onDone(id ?: template?.id)
            else problem = answer ?: later
        }
        Unit
    }
    val remove = {
        val id = template?.id
        if (id != null) {
            busy = true; problem = null
            scope.launch {
                val answer = ShiftTemplates.delete(id)
                busy = false
                if (answer == null) onDone(null) else problem = answer
            }
        }
        Unit
    }
    AppDialog(
        when {
            splitting && template != null && forRole != null -> "Change ${template.name} for ${forRole.name}"
            template != null -> "Change shift"
            forRole != null -> "Add ${forRole.name} shift"
            else -> "Add shift"
        }, onDismiss, busy = busy, maxWidth = if (forRole != null) 480.dp else 560.dp,
        subtitle = when {
            splitting && template != null -> "Everyone else keeps ${template.times}."
            forRole != null -> null
            else -> "A usual shift and who it's for"
        },
        buttons = {
            // A shared shift is removed from Shift for anyone, not from inside a role.
            if (template != null && !splitting) KitButton("Remove", { askRemove = true }, style = ButtonStyle.DANGER_OUTLINE, icon = Icons.Outlined.DeleteOutline, enabled = !busy)
            Spacer(Modifier.weight(1f))
            KitButton("Cancel", onDismiss, style = ButtonStyle.SECONDARY, enabled = !busy)
            KitButton(when { splitting && forRole != null -> "Save for ${forRole.name}"; template == null -> "Add shift"; else -> "Save" }, {
                tried = true
                when {
                    name.isBlank() -> scope.launch { nameView.bringIntoView() }
                    start == null || end == null -> scope.launch { hoursView.bringIntoView() }
                    start == end -> Unit
                    clash != null -> scope.launch { clashView.bringIntoView() }
                    hoursClashes.isNotEmpty() -> scope.launch { peopleView.bringIntoView() }
                    splitting && !edited -> onDismiss()
                    else -> save()
                }
                Unit
            }, icon = Icons.Outlined.Check, loading = busy)
        }
    ) {
        problem?.let { Text(it, fontFamily = Inter(), fontSize = 12.5.sp, color = Kit.Danger) }
        TextInput(name, { name = it.take(60) }, Modifier.bringIntoViewRequester(nameView), label = "Name", required = true,
            placeholder = if (forRole != null) "Morning" else "Waiters' morning", icon = Icons.Outlined.Badge, maxLength = 60,
            enabled = !nameLocked, hint = if (nameLocked) "The same name as everyone's ${template?.name}." else null,
            problem = "Give it a name.".takeIf { tried && name.isBlank() })
        FieldPair(
            { m -> ShiftTimeField("Starts", start, m.bringIntoViewRequester(hoursView), problem = "Pick when it starts.".takeIf { tried && start == null }) { start = it } },
            { m ->
                val from = start
                val until = end
                ShiftTimeField("Ends", until, m, hint = if (from != null && until != null && until <= from) "The next day" else null,
                    problem = "Pick when it ends.".takeIf { tried && until == null }, near = from) { end = it }
            }
        )
        val from = start
        val until = end
        val tone = from?.let { dayPartColor(dayPartOf(it)) } ?: Kit.Green
        Text("Icon", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink)
        // Until one is picked it follows the start time (none while there's no start).
        ShiftIconPicker(icon ?: from?.let { startIconKey(it) } ?: "", tone) { icon = it }
        // How it will look: the icon, the name, the times and how long it is (once the hours are picked).
        if (from != null && from == until) Text("Start and end can't be the same.", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Danger)
        ShiftPreview(name, from, until, icon)
        if (forRole == null) {
            Text("For", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink)
            ForToggles(roleChoices, roleIds) { roleIds = it }
        }
        clash?.let { c ->
            ClashBox(c, Modifier.bringIntoViewRequester(clashView), strong = tried, canOpen = onOpen != null) { fix ->
                when (fix) {
                    is LeaveOut -> roleIds = fix.keep.map { it.id }.toSet()
                    is TakeOff -> takingOff = fix
                    is OpenShift -> onOpen?.invoke(fix.shift, fix.inRole)
                    is ChangeHours -> Unit
                }
            }
        }
        if (hoursClashes.isNotEmpty()) PeopleClashBox(hoursClashes, roleChoices, strong = tried, Modifier.bringIntoViewRequester(peopleView), hoursChanged = true,
            onTakeOff = { other, who -> takingOffPeople = other to who })
    }
    takingOffPeople?.let { (other, who) ->
        TakePeopleOffDialog(other, who, onDismiss = { takingOffPeople = null }) { answer -> takingOffPeople = null; problem = answer }
    }

    // Removing asks first: its planned shifts that haven't started go with it.
    if (askRemove && template != null) {
        val owns = all.ownVersionsOf(template).map { it.roles.single() }
        com.saporini.mobile_desktop.core.components.ConfirmDialog(
            "Remove ${template.name}?",
            "Its planned shifts that haven't started go too." + when (owns.size) {
                0 -> ""
                1 -> " ${owns.single().name} keeps its own ${template.name}."
                else -> " ${namesText(owns)} keep their own ${template.name}."
            },
            "Remove", onConfirm = { askRemove = false; remove() }, onDismiss = { askRemove = false }, danger = true)
    }
    // Taking roles off the other shift, so this one can be made (user, 2026-12-09).
    takingOff?.let { fix -> TakeRolesOffDialog(fix, staff, onDismiss = { takingOff = null }) { answer -> takingOff = null; if (answer != null) problem = answer } }
}

/** Asks first, then takes [fix]'s roles off its shift (their people's shifts there that haven't started go); [onDone] gets the refusal, or null. */
@Composable
private fun TakeRolesOffDialog(fix: TakeOff, staff: List<ShiftStaff>, onDismiss: () -> Unit, onDone: (String?) -> Unit) {
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    com.saporini.mobile_desktop.core.components.ConfirmDialog(
        "Take ${namesText(fix.roles)} off ${fix.shift.name}?",
        "${fix.shift.name} will be for ${namesText(fix.left)} only. Its shifts planned for ${namesText(fix.roles)} that haven't started go." +
            if (fix.left.size == 1) " It moves to ${fix.left.single().name}'s shifts." else "",
        "Take them off", busy = busy, onDismiss = onDismiss, onConfirm = {
            busy = true
            scope.launch {
                // Only people none of whose roles stay on it come off its plan.
                val leaving = staff.filter { person -> fix.roles.any { r -> person.roles.any { it.equals(r.name, ignoreCase = true) } } &&
                    fix.left.none { r -> person.roles.any { it.equals(r.name, ignoreCase = true) } } }.map { it.id }.toSet()
                val answer = ShiftTemplates.takeRolesOff(fix.shift, fix.left, leaving)
                busy = false
                onDone(answer)
            }
        })
}

/** "Ana Lika", "Ana Lika and Ben Hoxha", "Ana Lika, Ben Hoxha and 10 more". */
private fun peopleText(people: List<ShiftStaff>): String = when (people.size) {
    0 -> ""
    1 -> people.single().name
    2 -> "${people[0].name} and ${people[1].name}"
    3 -> "${people[0].name}, ${people[1].name} and ${people[2].name}"
    else -> "${people[0].name}, ${people[1].name} and ${people.size - 2} more"
}

/**
 * People who'd work two shifts at the same time (user, 2026-12-09: "it shows you cannot create this shift because these people
 * already work…; make it so clear"): one line on top, then for each other shift its name and hours, who, and the ways out:
 * take them off that shift, or (in the planner) leave them out here. Always red (user, 2026-12-09: "make this red"); a
 * stronger frame once Next or Save was clicked.
 */
@Composable
private fun PeopleClashBox(
    clashes: List<Pair<ShiftTemplate, List<ShiftStaff>>>, roles: List<TemplateRoleDto>, strong: Boolean, modifier: Modifier = Modifier,
    hoursChanged: Boolean = false, creating: Boolean = false,
    onTakeOff: (ShiftTemplate, List<ShiftStaff>) -> Unit, onLeaveOut: ((List<ShiftStaff>) -> Unit)? = null
) {
    val tone = Kit.Danger
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tone.copy(alpha = 0.07f))
            .border(if (strong) 1.5.dp else 1.dp, tone.copy(alpha = if (strong) 0.6f else 0.4f), RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(20.dp), tint = tone)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (creating) "You can't create this shift yet." else "You can't save this shift yet.", fontFamily = Inter(), fontWeight = FontWeight.Bold,
                    fontSize = 13.sp, color = tone)
                Text(if (hoursChanged) "With these hours, the people below would work two shifts at the same time."
                    else "The people below already work another shift at the same time. Take them off it, or leave them out here.",
                    fontFamily = Inter(), fontSize = 12.sp, lineHeight = 16.sp, color = Kit.Ink)
            }
        }
        clashes.forEach { (other, who) ->
            val part = dayPartOf(other.start)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White).border(1.dp, Kit.Border, RoundedCornerShape(10.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(dayPartColor(part).copy(alpha = 0.13f)), Alignment.Center) {
                        Icon(other.picture, null, Modifier.size(17.dp), tint = dayPartColor(part))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("${other.name} · ${other.times}", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Kit.Ink,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(planText(other) ?: weekdaysText(other.weekdays), fontFamily = Inter(), fontSize = 11.5.sp, color = Kit.Muted, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                        who.take(5).forEach { person -> Box(Modifier.clip(CircleShape).background(Color.White).border(1.5.dp, Color.White, CircleShape)) { PersonFace(person, roles, 24.dp) } }
                    }
                    Text(
                        if (who.size == 1) "${peopleText(who)} already works ${other.name} on these days."
                        else "${peopleText(who)} already work ${other.name} on these days.",
                        Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 12.5.sp, lineHeight = 17.sp, color = Kit.Ink
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FixChip(if (who.size == 1) "Take ${who.single().name} off ${other.name}" else "Take them off ${other.name}", Icons.Outlined.PersonRemove) { onTakeOff(other, who) }
                    onLeaveOut?.let { leave -> FixChip(if (who.size == 1) "Leave ${who.single().name} out here" else "Leave them out here", Icons.Outlined.RemoveCircleOutline) { leave(who) } }
                }
            }
        }
    }
}

/** Asks first, then takes [who] off [other]'s plan; [onDone] gets the server's refusal, or null. */
@Composable
private fun TakePeopleOffDialog(other: ShiftTemplate, who: List<ShiftStaff>, onDismiss: () -> Unit, onDone: (String?) -> Unit) {
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val left = other.people.keys - who.map { it.id }.toSet()
    com.saporini.mobile_desktop.core.components.ConfirmDialog(
        "Take ${peopleText(who)} off ${other.name}?",
        (if (who.size == 1) "${who.single().name} stops working ${other.name} ${other.times}." else "They stop working ${other.name} ${other.times}.") +
            " Their ${other.name} shifts that haven't started go." + if (left.isEmpty()) " Nobody is left on ${other.name}, so it's removed." else "",
        if (left.isEmpty()) "Take them off and remove it" else "Take them off", busy = busy, onDismiss = onDismiss, onConfirm = {
            busy = true
            scope.launch {
                // A shift with nobody on it can't stay (user, 2026-12-09: "this state cannot exist").
                val answer = if (left.isEmpty()) ShiftTemplates.delete(other.id) else ShiftTemplates.takePeopleOff(other, who.map { it.id }.toSet())
                busy = false
                onDone(answer)
            }
        })
}

/** A way out of a problem, as a green-outlined pill. */
@Composable
private fun FixChip(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.White).border(1.dp, Kit.Green.copy(alpha = 0.45f), RoundedCornerShape(50))
            .pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, null, Modifier.size(15.dp), tint = Kit.Green)
        Text(text, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green, maxLines = 1)
    }
}

/** "Kitchen", "Kitchen and Cleaner", "Manager, Waiter and Cleaner". */
private fun namesText(roles: List<TemplateRoleDto>) = when (roles.size) {
    0 -> ""
    1 -> roles.single().name
    else -> roles.dropLast(1).joinToString(", ") { it.name } + " and " + roles.last().name
}

/** Which clash to look for: the same name, or the same times (null = both). */
private enum class ClashKind { NAME, TIMES }

/** Why a usual shift can't be saved as it is, and what fixes it there and then. */
private class ShiftClash(val message: String, val fixes: List<ClashFix>)

private sealed interface ClashFix { val label: String }
/** Back to step 1 to pick other hours (the planner's times clash). */
private class ChangeHours(override val label: String) : ClashFix
/** This shift for only [keep] (the roles that clash are left out). */
private class LeaveOut(val keep: List<TemplateRoleDto>, override val label: String) : ClashFix
/** [roles] taken off the other [shift], which stays for [left]. */
private class TakeOff(val shift: ShiftTemplate, val roles: List<TemplateRoleDto>, val left: List<TemplateRoleDto>, override val label: String) : ClashFix
/** The other shift opened to change it, in a role or in Shift for anyone (null). */
private class OpenShift(val shift: ShiftTemplate, val inRole: String?, override val label: String) : ClashFix

private fun takeOffFix(shift: ShiftTemplate, roles: List<TemplateRoleDto>, all: List<TemplateRoleDto>): TakeOff? {
    val left = (if (shift.roles.isEmpty()) all else shift.roles).filter { r -> roles.none { it.id == r.id } }
    return if (left.isEmpty()) null else TakeOff(shift, roles, left, "Take ${namesText(roles)} off ${shift.name}")
}

/**
 * No shift twice for the same people (user, 2026-12-09): a shift for one role (changed for it, or with one role ticked), none
 * with the same name or times as that role's shifts (its own and the shared ones it works); a shared one, none with a shared
 * shift's name, nor its times for a role both are for, nor a role's own shift's name or times for a role this one is for.
 * Null when it can be saved.
 */
private fun shiftClash(
    all: List<ShiftTemplate>, roleChoices: List<TemplateRoleDto>, editing: ShiftTemplate?, name: String, start: LocalTime, end: LocalTime,
    roleIds: Set<String>, forRole: TemplateRoleDto?, only: ClashKind? = null
): ShiftClash? {
    if (start == end) return null
    val sameName = { t: ShiftTemplate -> only != ClashKind.TIMES && name.isNotBlank() && t.name.trim().equals(name.trim(), ignoreCase = true) }
    val sameTimes = { t: ShiftTemplate -> only != ClashKind.NAME && t.start == start && t.end == end }
    val oneRole = forRole ?: roleIds.singleOrNull()?.let { id -> roleChoices.firstOrNull { it.id == id } }
    if (oneRole != null) {
        val r = oneRole
        val theirs = all.forRole(r.id).filter { it.id != editing?.id }
        val other = theirs.firstOrNull(sameName) ?: theirs.firstOrNull(sameTimes) ?: return null
        val byName = sameName(other)
        if (!other.shared) return ShiftClash(
            if (byName) "${r.name} already has a shift called ${other.name} (${other.times}). Pick another name."
            else "${r.name} already has ${other.name} at ${other.times}. Pick other times, or change ${other.name}.",
            listOf(OpenShift(other, r.id, "Open ${other.name}"))
        )
        return ShiftClash(
            if (byName) "${other.name} is a shared shift and ${r.name} already works it (${other.times}). To give ${r.name} other hours, change ${other.name} for ${r.name}."
            else "${r.name} already works ${other.name} at ${other.times}, a shared shift for ${other.forWhom}. Change ${other.name} for ${r.name}, or take ${r.name} off it.",
            listOfNotNull(OpenShift(other, r.id, "Change ${other.name} for ${r.name}"), takeOffFix(other, listOf(r), roleChoices))
        )
    }
    // The roles this one is for (everyone = every paid role).
    val ownOfThis = editing?.let { all.ownVersionsOf(it) }.orEmpty().map { it.id }.toSet()
    val mine = if (roleIds.isEmpty()) roleChoices else roleChoices.filter { it.id in roleIds }
    val keepOf = { out: List<TemplateRoleDto> -> mine.filter { r -> out.none { it.id == r.id } } }
    all.firstOrNull { it.shared && it.id != editing?.id && sameName(it) }?.let { other ->
        return ShiftClash("There's already a shared shift called ${other.name} (${other.times}, for ${other.forWhom}). Pick another name.",
            listOf(OpenShift(other, null, "Open ${other.name}")))
    }
    all.firstOrNull { it.shared && it.id != editing?.id && sameTimes(it) && (roleIds.isEmpty() || it.roles.isEmpty() || it.roles.any { r -> r.id in roleIds }) }?.let { other ->
        val theirs = if (other.roles.isEmpty()) roleChoices else roleChoices.filter { r -> other.roles.any { it.id == r.id } }
        val both = mine.filter { r -> theirs.any { it.id == r.id } }
        val leaveOut = keepOf(both).takeIf { it.isNotEmpty() }?.let { LeaveOut(it, "Leave ${namesText(both)} out") }
        val open = OpenShift(other, null, "Open ${other.name}")
        return when {
            other.roles.isEmpty() && roleIds.isEmpty() -> ShiftClash(
                "Everyone already works ${other.name} at ${other.times}. Pick the roles this one is for, then take them off ${other.name}.", listOf(open))
            other.roles.isEmpty() -> ShiftClash(
                "Everyone already works ${other.name} at ${other.times}, ${namesText(both)} included. Take ${namesText(both)} off ${other.name} to make this one.",
                listOfNotNull(takeOffFix(other, both, roleChoices), open))
            else -> ShiftClash(
                if (both.size == 1) "${namesText(both)} already works ${other.name} at ${other.times}. Leave ${namesText(both)} out here, or take ${namesText(both)} off ${other.name}."
                else "${namesText(both)} already work ${other.name} at ${other.times}. Leave ${namesText(both)} out here, or take ${namesText(both)} off ${other.name}.",
                listOfNotNull(leaveOut, takeOffFix(other, both, roleChoices), open))
        }
    }
    // A role's own shift by the same name would read as this one's own version.
    all.firstOrNull { !it.shared && it.id != editing?.id && it.id !in ownOfThis && sameName(it) && mine.any { r -> r.id == it.roles.single().id } }?.let { other ->
        val role = other.roles.single()
        return ShiftClash("${role.name} already has a shift called ${other.name} (${other.times}). Pick another name.",
            listOf(OpenShift(other, role.id, "Open ${role.name}'s ${other.name}")))
    }
    all.firstOrNull { !it.shared && it.id != editing?.id && sameTimes(it) && !sameName(it) && mine.any { r -> r.id == it.roles.single().id } }?.let { other ->
        val role = other.roles.single()
        return ShiftClash("${role.name} already has ${other.name} at ${other.times}. Leave ${role.name} out here, or change ${role.name}'s ${other.name}.",
            listOfNotNull(keepOf(listOf(role)).takeIf { it.isNotEmpty() }?.let { LeaveOut(it, "Leave ${role.name} out") },
                OpenShift(other, role.id, "Open ${role.name}'s ${other.name}")))
    }
    return null
}

/** What stops the shift from being saved, with its fixes as buttons; a stronger frame once Next or Save was clicked. */
@Composable
private fun ClashBox(clash: ShiftClash, modifier: Modifier, strong: Boolean, canOpen: Boolean, onFix: (ClashFix) -> Unit) {
    // Red, like every clash (user, 2026-12-09: "make this red").
    val tone = Kit.Danger
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tone.copy(alpha = 0.07f))
            .border(if (strong) 1.5.dp else 1.dp, tone.copy(alpha = if (strong) 0.6f else 0.35f), RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(20.dp), tint = tone)
            Text(clash.message, Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 12.5.sp, lineHeight = 17.sp, color = Kit.Ink)
        }
        val fixes = clash.fixes.filter { canOpen || it !is OpenShift }
        if (fixes.isNotEmpty()) FlowRow(Modifier.padding(start = 30.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            fixes.forEach { fix ->
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Color.White).border(1.dp, Kit.Green.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .pointerHoverIcon(PointerIcon.Hand).clickable { onFix(fix) }.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(when (fix) { is LeaveOut -> Icons.Outlined.RemoveCircleOutline; is TakeOff -> Icons.Outlined.PersonRemove; is OpenShift -> Icons.Outlined.Edit
                        is ChangeHours -> Icons.Outlined.Schedule },
                        null, Modifier.size(15.dp), tint = Kit.Green)
                    Text(fix.label, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green, maxLines = 1)
                }
            }
        }
    }
}

/** The icons a usual shift can have, by name (kept on the server). The first three are what one without its own shows. */
private val ShiftIcons = listOf(
    "sunrise" to Icons.Outlined.WbTwilight, "sun" to Icons.Outlined.WbSunny, "moon" to Icons.Outlined.NightsStay, "coffee" to Icons.Outlined.LocalCafe,
    "lunch" to Icons.Outlined.LunchDining, "dinner" to Icons.Outlined.DinnerDining, "restaurant" to Icons.Outlined.Restaurant, "kitchen" to Icons.Outlined.SoupKitchen,
    "bar" to Icons.Outlined.LocalBar, "cleaning" to Icons.Outlined.CleaningServices, "delivery" to Icons.Outlined.DeliveryDining, "event" to Icons.Outlined.Celebration,
    "open" to Icons.Outlined.Storefront, "close" to Icons.Outlined.Lock, "clock" to Icons.Outlined.Schedule, "star" to Icons.Outlined.Star
)

/** The icon a shift without its own shows: the part of the day it starts in. */
private fun startIconKey(start: LocalTime) = when (dayPartOf(start)) {
    DayPart.MORNING -> "sunrise"
    DayPart.AFTERNOON -> "sun"
    DayPart.EVENING -> "moon"
}

/** The icon this shift shows (also on its shifts in Shifts → By person). */
internal val ShiftTemplate.picture: androidx.compose.ui.graphics.vector.ImageVector
    get() = ShiftIcons.firstOrNull { it.first == icon }?.second ?: dayPartIcon(dayPartOf(start))

/** The icons as small tiles, eight a row; the chosen one in the colour of its part of the day. */
@Composable
private fun ShiftIconPicker(chosen: String, tone: Color, perRow: Int = 8, size: Dp? = null, gap: Dp = 8.dp, onPick: (String) -> Unit) {
    // A little smaller on a phone, so six fit a row.
    val tile = size ?: if (LocalNarrowDialog.current) 40.dp else 44.dp
    FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap), maxItemsInEachRow = perRow) {
        ShiftIcons.forEach { (key, picture) ->
            val selected = key == chosen
            val hover = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            val hovered by hover.collectIsHoveredAsState()
            Box(
                Modifier.size(tile).clip(RoundedCornerShape(11.dp)).background(when { selected -> tone.copy(alpha = 0.12f); hovered -> Kit.Canvas; else -> Color.White })
                    .border(if (selected) 1.5.dp else 1.dp, if (selected) tone else Kit.Border, RoundedCornerShape(11.dp))
                    .hoverable(hover).pointerHoverIcon(PointerIcon.Hand).clickable { onPick(key) },
                Alignment.Center
            ) { Icon(picture, key, Modifier.size(if (tile > 48.dp) 23.dp else 20.dp), tint = if (selected) tone else Kit.Muted) }
        }
    }
}

private val WeekdayNames = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

/** The weekdays to tick (0 = Monday), in full when each gets the room. */
@Composable
private fun WeekdayToggles(chosen: Set<Int>, onToggle: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val whole = maxWidth >= 660.dp
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (maxWidth < 420.dp) 4.dp else 8.dp)) {
            WeekdayNames.forEachIndexed { index, name ->
                val selected = index in chosen
                val hover = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                val hovered by hover.collectIsHoveredAsState()
                // A tick circle like the people's and the options', so a day reads as something to tick (user, 2026-10-31).
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (selected) Kit.GreenSoft else if (hovered) Kit.Canvas else Color.White)
                        .border(if (selected) 1.5.dp else 1.dp, if (selected) Kit.Green else if (hovered) Kit.Green.copy(alpha = 0.5f) else Kit.Border, RoundedCornerShape(10.dp))
                        .pointerHoverIcon(PointerIcon.Hand).hoverable(hover).clickable { onToggle(index) }.padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(if (selected) Kit.Green else Color.White)
                        .border(1.5.dp, if (selected) Kit.Green else if (hovered) Kit.Green.copy(alpha = 0.6f) else Kit.Faint, CircleShape), Alignment.Center) {
                        if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(12.dp), tint = Color.White)
                    }
                    Text(if (whole) name else name.take(3), fontFamily = Inter(), fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = if (whole) 12.5.sp else 12.sp,
                        color = if (selected) Kit.Green else Kit.Ink, maxLines = 1)
                }
            }
        }
    }
}

/** When the plan starts: a small button that opens the date picker; never before today. */
@Composable
private fun StartsPicker(date: LocalDate, today: LocalDate, onPick: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, Kit.Border, RoundedCornerShape(8.dp)).clickable { open = true }.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Outlined.CalendarToday, null, Modifier.size(15.dp), tint = Kit.Muted)
            Text(if (date == today) "Starts today" else "Starts ${date.weekdayShort()} ${date.shortDay()}", fontFamily = Inter(), fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp, color = Kit.Ink, maxLines = 1)
            Icon(Icons.Outlined.ExpandMore, null, Modifier.size(15.dp), tint = Kit.Muted)
        }
        DropdownMenu(open, { open = false }, offset = DpOffset(0.dp, 6.dp), shape = RoundedCornerShape(12.dp), containerColor = Color.White, shadowElevation = 8.dp) {
            com.saporini.mobile_desktop.pos.reservations.CompactDatePicker(selectedDate = date, onDateSelected = {
                onPick(maxOf(it, today))
                open = false
            })
        }
    }
}

@Composable
internal fun SmallToggle(text: String, selected: Boolean, modifier: Modifier = Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier.height(32.dp).clip(RoundedCornerShape(50)).background(if (selected) Kit.Green else Color.White)
            .border(1.dp, if (selected) Kit.Green else Kit.Border, RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
    ) {
        icon?.let { Icon(it, null, Modifier.size(14.dp), tint = if (selected) Color.White else Kit.Muted) }
        Text(text, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (selected) Color.White else Kit.Ink, maxLines = 1)
    }
}

// ---------- Shared looks ----------

private val AvatarBackgrounds = listOf(Color(0xFFE4F1E8), Color(0xFFE6EEFB), Color(0xFFFFEBD3), Color(0xFFFBE4EA), Color(0xFFEEE7FB), Color(0xFFE0F2F4))
private val AvatarInks = listOf(Color(0xFF287247), Color(0xFF3C61B5), Color(0xFFB36412), Color(0xFFB34C65), Color(0xFF7350B6), Color(0xFF1F7A83))

/** A person's initials in a soft circle whose colour stays the same for that name. */
@Composable
internal fun ShiftAvatar(name: String, size: Dp = 36.dp) {
    val index = (name.hashCode().toLong().and(0x7fffffff) % AvatarBackgrounds.size).toInt()
    Box(Modifier.size(size).clip(CircleShape).background(AvatarBackgrounds[index]), contentAlignment = Alignment.Center) {
        Text(name.trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.uppercase() }.joinToString("").ifBlank { "?" },
            fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = (size.value * 0.34f).sp, color = AvatarInks[index])
    }
}

internal fun dayPartColor(part: DayPart): Color = when (part) {
    DayPart.MORNING -> Color(0xFFD99A1E)
    DayPart.AFTERNOON -> Kit.Blue
    DayPart.EVENING -> Kit.Purple
}

internal fun dayPartIcon(part: DayPart) = when (part) {
    DayPart.MORNING -> Icons.Outlined.WbTwilight
    DayPart.AFTERNOON -> Icons.Outlined.WbSunny
    DayPart.EVENING -> Icons.Outlined.NightsStay
}
