# 7. Shifts

Status: Screens (Not started → Screens → Development → Hard testing list ready → Done)

Plan made by Codex on 2026-12-02 (read-only from the code), checked and written here by Claude.

## Where it is
- App: Admin Hub → Shifts (month calendar, day window, Plan shifts), POS → My shift (today, my shifts, pay, team month), the kitchen display's My shift.
- Server: `/shifts`, `/restaurants/{r}/shift-templates`, `/branches/{b}/shift-templates/{id}/plan`, clock in/out, breaks, `/shifts/pay`.

## How it is now
- Usual shifts are made by each restaurant (none to start), each for some paid roles; each branch plans them, which makes real shifts 12 weeks ahead, topped up hourly.
- Admin Hub → Shifts has a month calendar, a day window (table and timeline) and Plan shifts; planned shifts can be added, changed, cancelled or marked missed.
- POS → My shift shows your shifts, clock in/out, breaks, your pay (with SHIFT_PAY_SELF) and a read-only Team month (with SHIFT_TEAM); the kitchen display uses the same My shift.
- Clock-in can start up to `settings.clock_in_early_minutes` before the shift (default 2 hours), never after the planned end; a clock-in without a planned shift is allowed; an open shift is never closed by itself.
- Breaks can be unpaid or paid; only someone with SHIFT_MANAGE records a paid break.
- An hourly wage is copied onto the shift at clock-in; monthly salaries come from the server.
- Who sees the team is SHIFT_TEAM with its role scope (step 3); the old "Staff see the whole team" setting is gone.
- The shift screens use real server data; Salary's team moves and payouts are still in memory (`SalaryPlans`), which is step 17.
- Shift changes go to the audit log; no shift notifications are sent yet.

## This step
- [x] Agree the decisions below, one at a time; tick each one and write its final rule here (all 12, 2026-12-02).
- [ ] Agree the screens first, then build them (mock data only where the server isn't ready).
- [ ] Finish the shift feature on server data, replace this step's MOCKs; Salary's pay setup and payouts stay in step 17.
- [ ] Write the hard testing list after development (the hard testing itself runs at the end, with every step).
- [ ] From step 6: check this step's own notifications.

## Decisions to take
- [x] Must a waiter be clocked in to open an order? Decided 2026-12-02 (user's idea, made critical together): **clock in on the spot.**
  Starting an order when not clocked in opens a small window "You're not clocked in" with ONE button, "Clock in as <name>"
  (the name, so on a shared till the wrong person is easy to see); one tap clocks in and the order opens. No "Not now"
  (it would be tapped every time); closing the window doesn't start the order.
  - Only people paid for their time are asked; owners never (they don't work shifts).
  - The guest never waits: if the clock-in can't happen (no internet, an error), the order opens anyway and the app says why.
    A waiter helping at another branch clocks in at that branch (decision 8).
  - No shift planned that day: the tap still clocks in; the manager sees the shift as "not planned" in the calendar.
  - Breaks: see decision 5 (no break button unless the owner turns breaks on; when on, the window offers "End your break
    and start the order").
  - When: at the first work action of any kind in the POS and on the kitchen display (seat a table, start an order, add
    dishes, take a payment, move a kitchen ticket), not on just looking, and never in office work (Admin Hub, Inventory,
    Statistics). Words: "Clock in so your hours are recorded" + "Clock in as <name>".
  - Reminders only for a real reason, when the person can act: no internet = no reminders, one small line "No internet:
    you'll be clocked in when it's back"; when it's back the app clocks them in by itself from the moment they tapped and
    says "You're clocked in since 18:00". Only if the clock-in is then refused: a strip "You're not clocked in: your hours
    aren't recorded", a reminder every 15 minutes (an Admin Hub setting, default 15), and the manager is told at once.
- [x] Where can people clock in? Decided 2026-12-02: **C, the restaurant's devices and their own phone, but a phone only on the
  restaurant's Wi-Fi** (the networks saved in step 5; off it: "Clock in at the restaurant"). Clocking out from a phone the
  same. No GPS. The owner can switch phones off in Settings (then only tills, tablets and the kitchen display).
- [x] Someone forgets to clock out. Decided 2026-12-02 (user's idea, six rules agreed):
  1. "Forgot" = still clocked in 30 minutes after the planned end (no planned shift: after 12 hours); both Admin Hub settings.
  2. The person is told first: "Your shift ended at 22:00. Are you still working?" Already left: they can write "I left at
     22:00", only a suggestion for the manager.
  3. Then the managers and the owner are told; one of them sets the real time, even hours later, with a reason required.
     Everything is recorded: old time, new time, who, why.
  4. The person is told the time set ("Anna set your clock-out to 22:15").
  5. Nobody fixes their own hours: someone above them does.
  6. Permission "Fix clock-in and clock-out times": the owner always; others only when the owner gives it (off at the start;
     user: "the owner must give it"). Covers clock-in times too (see decision 9).
  - "I'll work more" (user): at the end of the shift the person taps "I'll work more" and picks how long (30 min, 1 h, 2 h);
    when it's up they're asked again; no answer → the "forgot" steps 30 minutes later. Only on the restaurant's Wi-Fi.
    Managers are told ("Marco works 1 more hour, till 23:00"); the shift shows "+1h 10m extra".
  - Setting "Extra time needs a yes from a manager", per role, off by default (user). When on, it applies to everyone in
    that role, hourly or monthly. A role's switch is changed only by someone above it: the waiters' by a manager, admin or
    owner; the managers' by an admin or owner (the admin is above the manager: knows the app and helps the owner).
    How extra time is paid (the law may ask +25% even on a monthly salary) is step 17's question.
- [x] Arriving late or early. Decided 2026-12-02:
  - Late: never refused (decision 1 needs it); the shift shows "40 min late". Not clocked in 15 minutes after the planned
    start (Admin Hub setting): the person gets "Your shift started at 18:00" and the manager "Marco hasn't clocked in"
    (this also catches people who don't come).
  - Early (user): early time does NOT count by default. Switch "Early time needs a yes", per role, ON by default (the
    other switch, "Staying longer needs a yes", is OFF by default: staying is usually the restaurant's need, coming early the
    person's choice). Nothing is blocked: the manager gets "Marco came 40 min early. Count it?" Yes / No; no answer = not
    counted; still approvable later from the calendar until paid. Someone above approves (a manager's early time: admin or
    owner); nobody approves their own. Under 10 minutes early (Admin Hub setting, 10 to start; user: "10 or 15 doesn't
    matter") counts as on time: no request, not counted.
- [x] Breaks. Decided 2026-12-02 (user): **breaks are a setting, off by default.** Off: staff have no break button at all and
  their hours are clock in to clock out. Only when the owner turns breaks on in Settings do staff get a Break button.
  When on, **B (NEEDS A REVIEW, user: "I'm not sure what I'll choose here"; in decide-later.md)**: the owner makes kinds of
  break ("Break, unpaid" to start; e.g. "Meal break, 30 min, unpaid", "Short break, 10 min, paid"); the person taps Break and
  picks the kind (one kind: it just starts); the person never chooses paid or unpaid (today's "paid break" choice goes).
  When a break's time is up: "Your break was 30 min. Back to work?"; the first work action ends it anyway (decision 1).
- [x] Can staff swap shifts? Decided 2026-12-02: **B, the person asks, the other says yes, then the manager says yes.**
  "Take my shift" or "Swap with me"; only people the shift is for (same role) who aren't working then; the other person says
  yes first, then the manager; nobody answers before the shift starts = it stays with the person who asked (never a shift
  with nobody); everything recorded, all three told at each step. Setting "Swaps need a manager's yes", on by default.
- [x] A shift past midnight. Decided 2026-12-02: **A, one shift on the day it started**, shown "18:00 – 02:00 (Sat)"; the
  timeline bar runs past midnight; for pay it belongs to the month it started in (the restaurant day runs to 06:00).
  Shifts record hours by kind (normal, extra, approved early, night, public holiday) so step 17 can pay each kind
  as the owner set (user: "the owner or admin or whoever the owner gives it decides which extra hours are paid extra and
  how much"; in 17-salary.md).
- [x] One person at two branches. Decided 2026-12-02: **B, several branches, never at the same time.**
  - Someone above the person chooses which branches they work at (for example Main + Blloku).
  - Each of those branches' planner lists them, and they can clock in at any of them (at the branch the device belongs to).
  - Never two places at once: on Main 18:00–23:00 means Blloku can't plan them 20:00–24:00 (and no two open clock-ins).
  - One pay: all their hours from every branch count together in Salary (step 17).
  - Helping once without being on a branch's list: if they may sign in on that branch's till (step 5's "who can sign in"),
    they can clock in there; it becomes a "not planned" shift at that branch and its manager is told.
- [x] What may be changed after a shift ended? Decided 2026-12-02 (on top of decision 3's rules: the owner gives the
  permission, a reason is required, everything recorded, nobody fixes their own, the person is told):
  - What can be fixed: clock-in and clock-out times; breaks (only when breaks are on); adding a shift someone worked but
    never clocked in for (e.g. the till was broken); marking a shift "not worked" (never deleted, its history stays).
    The permission is named "Fix worked hours".
  - The planned shift can't be changed once it started (so lateness can't be hidden); only the worked hours are fixed.
  - Already paid for that month: still fixable; the app warns "This month is already paid" and the difference (+ or −)
    shows in Salary for the next pay (step 17).
  - The person sees each change on their shift in My shift: old time, new time, who and why.
- [x] Which shift notifications? Decided 2026-12-02: **B, changes to your shifts and a reminder before each shift.**
  (Late, forgotten clock-outs, early and extra time and swaps are in decisions 1–6.)
  - Changes: "You're on Monday 18:00–23:00", "Your Monday shift moved to 19:00", "Your Monday shift was cancelled", told
    at once. Many at once (a manager plans 3 months) = one message ("You have 20 new shifts"), never one per shift.
  - Reminder (user): the owner chooses when in Admin Hub → Settings → Shifts: Off, 1 hour, 1 day or 2 days before;
    **1 day before to start** ("Tomorrow you work 18:00–23:00"). One reminder per shift: someone working every day would
    get too many with two. A shift changed after its reminder went out gets a new message.
  - Bell and phone; each person can switch the reminders off in Profile → Notifications (the changes always come).
- [x] Someone removed. Decided 2026-12-02: **step 3's rule stays** (their shifts not started yet are removed; worked shifts,
  history and Salary stay), plus:
  - The manager is told what was emptied: "Marco's 6 shifts next week are gone, plan someone else".
  - Removed while clocked in: the shift ends at the moment of removal, so those hours still count for pay.
- [x] Only people who get paid can be put on shifts. Decided 2026-12-02: **yes.** The owner decides who gets paid (user: "even
  admin doesn't mean he is paid; the owner decides who gets paid and who doesn't"): each role is paid or not (Users → the
  role → Pay; Admin not paid to start). An owner who works some days gets a working role as an extra role (e.g. Manager);
  someone helping for free gets a paid role with pay 0, so their hours are still recorded (as decision 1).

## PIN or password (check here)
Rule (user, 2026-11-25): a PIN does the job, a password changes the system (server `security/rbac/PinSignIn.PASSWORD_ONLY`).
Agreed 2026-12-02 (user: "exactly"):
- [x] On a PIN (work on the floor): clock in and out, "I'll work more", "I left at 22:00", breaks (when on); My shift: your
  own shifts, your own pay (SHIFT_PAY_SELF), the Team tab to look at (SHIFT_TEAM and its roles); asking for a swap and
  saying yes to one.
- [x] On a PIN for managers: Yes / No to early time, extra time and swaps (a quick answer during the shift, like voids and
  refunds).
- [x] With the password (changing things): Admin Hub → Shifts (planning, usual shifts, putting people on shifts,
  cancelling, marking missed), fixing worked hours afterwards, shift settings.
- [ ] Going through this step's screens: check each action, PIN or password, and change the list if needed.

## 1. Screens
Built 2026-12-02 with made-up data, nothing sent to the server (user: "build a screen first, no connection with back-end, mock
data … build all the cases we discussed"). Every case opens from **Preview cases** (amber button in POS → My shift and in
Admin Hub → Shifts). Code: `pos/shifts/ShiftMock.kt` (the store, `ShiftMock.on`), `ShiftMockUi.kt`, `ClockInGate.kt` (the
window before work + `ShiftPreviewHost` in `App.kt`), `MyShiftPreview.kt`, `ShiftAnswers.kt`, `FixHoursDialog.kt`,
`SwapDialog.kt`, `ShiftCasesPanel.kt`, `ShiftDetailsMock.kt`, `admin/settings/ShiftRulesSettings.kt`. Made-up shifts have
ids starting `mock-`. The user is inspecting them case by case.

- [ ] Admin Hub → Shifts: month calendar, search, filters, shift states, empty days, the phone calendar. Views By person | Day |
  Week | Month | Year (Day added 2026-12-10: one day across the card, shift cards at most 400 dp and centred; in Year this
  month always has the green frame).
- [ ] Admin Hub → Shifts → day window: roles bar, table and timeline, add a shift, change hours, cancel, mark missed, fix hours.
- [ ] Plan shifts: roles and "anyone", usual shift cards, add / change / remove / import, people, days, how long, taking turns.
- [ ] POS → My shift → Today: where you are now, the planned shift, clock in/out, breaks, the questions before each.
- [ ] POS → My shift → My shifts: past and coming shifts, details, breaks, hours, pay when allowed.
- [ ] POS → My shift → Team: the month, a day's list and timeline, only the roles SHIFT_TEAM allows.
- [ ] Kitchen display → My shift: works for kitchen staff without getting in the way of the kitchen's places.
- [ ] The same screens on a phone: scrolling, the day window, the planner, tabs and buttons.

## 2. Development (the feature complete, no tests)

### Server
- [ ] Go through and finish `pos.pos.shift` (`ShiftService`, `ShiftPlanService`, `ShiftTemplateService`, `ShiftPayService`): clock in/out, breaks, fixes, removal.
- [ ] Build the decisions: late clock-in and forgotten clock-outs, kinds of break, midnight shifts, swaps, two branches, changes after the fact, the order rule.
- [ ] Audit lines for schedule, clock-in, break and fix changes: who changed what and why.
- [ ] Hours recorded by kind on each shift (normal, extra, approved early, night, public holiday), for step 17's pay rules.
- [ ] Shift notifications through step 6's system, to the agreed people and events (push-worthy for the person).
- [ ] A migration only where an agreed change needs stored data or a setting (next free: V152); every new limit is an Admin Hub setting.
- [ ] Nobody on two usual shifts at the same time (user, 2026-12-09: "two people can't work two shifts whose hours overlap; prevent it"): the plan PUT and a usual shift's new hours refuse (409, naming the people and the other shift) when someone on it is on another plan whose days and hours overlap (overnight into the next day counts, back to back doesn't, the shifts it takes turns with don't); the app checks it now (`peopleClashes` in `ShiftPlanning.kt`) and offers to take them off the other shift (`takePeopleOff`).
- [ ] Shared shifts and a role's own version (user, 2026-12-09: "a shift for everyone means two or more; only if I change it inside Waiters it updates only for waiters"): keep on each usual shift the shared shift it was changed from (a parent id, so names can differ; the app links them by name for now, `ownVersion`/`sharedOf` in `ShiftPlanning.kt`), make "change it only for this role" (`splitOff`) and "back to everyone's" (`mergeBack`) one transaction each on the server, and refuse two shifts with the same name or times for the same people (the app checks it in `shiftClash`: a one-role shift against that role's shifts, a shared one against shared shifts and roles' own ones). Plan shifts has no role step any more (2026-12-09): one list with Filters by role or person.
- [ ] Special days on the calendars (user, 2026-12-09: "if it's Valentine's Day or Christmas I want to see it"; the app's `ShiftSpecialDays.kt` is MOCK): one list per branch and date range from the country's public holidays, the restaurant's event nights (`restaurant_events`) and Opening hours' special days (closed / other hours), each with its kind (public holiday, busy night, own event); decide where the busy nights (Valentine's, New Year's Eve) come from and whether the owner can add their own.

- [ ] Taking turns by day or by week (user, 2026-12-09: "day: one day I work this shift, the next day the other; week: one week this shift, the next week the other"; the app's day choice is MOCK, kept in `ShiftTemplates.turnBys` while it runs, and the server still gets `turnEvery` 1): store how a plan swaps (`turn_by` DAY|WEEK on the plan, `ShiftPlanRequest.turnBy`, answered with the shift) and make the shifts that way: by week as today (counted from the Monday of the start), by day counting the days the shift runs, so a person's 1st such day is their starting shift, the 2nd the next shift in turn, and so on. `turnEvery` (2–4 weeks) is no longer offered: drop it or keep it at 1.
- [ ] Drafts of usual shifts (user, 2026-12-09: "if someone starts creating a shift and leaves it in the middle, make it a draft, so I can come back to it"; the app's `ShiftDrafts` is MOCK, in memory while the app runs, per restaurant and branch): keep each draft on the server with who started it, when, everything typed (name, hours, icon, roles, days, length, people and their turns, the shifts it swaps with) and the step it was left on; list, open, change and delete them, and creating the shift removes its draft. Decide whether everyone who plans shifts sees every draft or only their own, and whether old drafts go after a while.
### App
- [ ] `pos/shifts` (`ShiftScreenModel`, the API, the shift screens) on the final server rules, with clear messages when something is refused.
- [ ] `ShiftAdminCalendar`, `ShiftDayPanel`, `ShiftCalendarViews`, `PlanShiftsDialog` and My shift as agreed on computer and phone.
- [ ] My shift's own pay stays on the real `/shifts/pay?mine`; Salary's pay setup, team moves and payouts stay in step 17.
- [ ] Team stays on SHIFT_TEAM and its roles; nothing left of the old whole-team setting.

### Translations
- [ ] Rows for every new text in the app's table (`i18n.py missing`, four languages) and the server's for new messages.

### Docs
- [ ] `AGENTS.md`: the final shift rules, settings, screens, permissions and migration.
- [ ] This file: decisions, what's done, what's left, the hard testing list.

## 3. Hard testing list (run later, when the user says)
Headings for now; the full list is written once development is done.
- [ ] Clock in/out: early and late, without a planned shift, forgotten clock-outs, two open shifts at once.
- [ ] Breaks: kinds, paid and unpaid time, worked time and pay totals.
- [ ] Planning: taking turns, overlaps, midnight shifts, branches, changes, cancelled and missed shifts.
- [ ] Fixing hours: reasons, audit history, who may do it.
- [ ] My shift, own pay, Team roles, PIN or password.
- [ ] Opening an order with and without a shift running, as decided.
- [ ] Shift notifications: the bell, phone push, a person's choices.
- [ ] Removed people, switched-off and unpaid roles, past shifts, planned shifts to come.
- [ ] Computer and phone screens; all four languages.

## Rules to keep in mind
- Step 3: removing a person removes their shifts not started yet; past work and history stay, marked "(removed)".
- SHIFT_SELF = your own shift actions; SHIFT_PAY_SELF = your own pay; SHIFT_TEAM = other people's shifts, limited by roles. In the Admin Hub, SHIFT_READ looks at the schedule and SHIFT_MANAGE plans and fixes.
- Who gets paid: only paid roles can be scheduled; a restaurant's own roles are teams of their own; built-in roles follow the restaurant's pay setting.
- Step 17 owns Salary's pay setup and payouts; My shift only shows a person their own pay.
- Screens are agreed before development; decisions one at a time; no hard testing during the step.

## Done
- 2026-12-02: plan with checkboxes (Codex).
