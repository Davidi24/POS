# 17. Salary

Status: Not started (Not started → Screens → Development → Hard testing list ready → Done)

## Where it is
- App: Admin Hub → Salary (team cards, team page, pay dialogs, pay setup).
- Server: `staff_pay_rates` (hourly or monthly), `PUT /shifts/pay-rates/{user}`, `/shifts/pay`, role pay settings.

## How it is now
- Pay = worked minutes × the shift's wage + tips on orders the person created; or a monthly salary.

## Known gaps (MOCK, in memory: `SalaryPlans`)
- Moving a person to another team, and payouts (Pay / Mark as not paid). Marking paid sends no money.

## Decisions to take
- [ ] Extra time (from step 7, 2026-12-02): shifts record extra time ("I'll work more", early clock-ins). How is it paid, for
  hourly and for monthly pay? The law may ask extra (around +25%) even on a monthly salary: check with the accountant.
- [ ] Extra pay rules (user, 2026-12-02, from step 7): "the owner or admin or whoever the owner gives it decides which extra hours
  are paid extra and how much". Kinds the shifts record: extra time, approved early time, night hours (from–to, e.g.
  22:00–06:00), public holidays; each with its own "+ %" (0 = not extra). Who sets them: Owner, Co-Owner and Admin, others
  only when the owner gives the permission. Check the law's minimums with the accountant.
- [x] Paid or not per person (user, 2026-12-02, from step 7 decision 12): each person gets a "Paid / Not paid" switch that
  starts as their role's and the owner can change for that one person (e.g. two Admins: one employee, one family member
  not paid), so no new role is needed. Build it here (Salary lists, the shift roster and "only people who get paid can be
  put on shifts" follow the person's switch).
- [ ] Hours fixed after a month was paid (from step 7, decision 9, 2026-12-02): the fix is allowed and the difference (+ or −)
  goes into the next pay. Build it here: show it in Salary as "to settle", paid or taken back with the next payout.

## PIN or password (check here)
Rule (user, 2026-11-25): a PIN does the job, a password changes the system (server `security/rbac/PinSignIn.PASSWORD_ONLY`,
a PIN sign-in gets its permissions without those). Now for this step: all of Salary needs the password; seeing your own pay in My shift works on PIN.
- [ ] Going through this step's screens: check each action, PIN or password, and change the list if needed.

## 1. Screens
- To agree with the user when this step starts (mock data where the server isn't ready).

## 2. Development (the feature complete, no tests)
- Starts after the user approves the screens.

## 3. Hard testing list (run later, when the user says)
- To write once development is done.

## Done
- Nothing yet.
