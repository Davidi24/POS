# 14. Orders

Status: Not started (Not started → Screens → Development → Hard testing list ready → Done)

## Where it is
- App: POS → Orders (list, details, items window, add item, send to kitchen, close as unpaid), POS → History (reopen).
- Server: orders, items, kitchen sync, bill request, close-unpaid, reopen-for-payment.

## How it is now
- Order status words: Draft, Active, Closed, Cancelled, Voided; food status: Not sent, In preparation, Ready, Partly served, Served.
- Reopening only from History.

## Known gaps
- The order form offers Takeaway even when Takeaway is switched off.

## Decisions to take
- Must a waiter be clocked in to open an order (with Shifts)?
- [x] Can a waiter change another waiter's order? Decided 2026-11-30 (during step 6; user: "go with C", then "I'll go with your
  suggestion"): today anyone with Edit orders can change any open order (the server checks only that it's open). From now on:
  one restaurant setting in Admin Hub → Settings → Orders, "Can waiters change each other's orders?", changed only by the owner
  or a manager: "Yes, and the waiter is told" (the start value: the order shows "Sara changed Marco's order" and Marco gets a
  notification on the floor tablets and in his bell, e.g. "Sara added 2 drinks to T07") or "No, only their own" (others see
  it but can't change it). Either way managers, admins and owners change any order, a waiter hands an order on with Move to
  another waiter (ORDER_TRANSFER), and an order whose waiter has clocked out is open to the others. No private button per
  order (it would leave tables stuck when its waiter is busy or gone).

## PIN or password (check here)
Rule (user, 2026-11-25): a PIN does the job, a password changes the system (server `security/rbac/PinSignIn.PASSWORD_ONLY`,
a PIN sign-in gets its permissions without those). Now for this step: everything in Orders works on PIN, voids, discounts, close as unpaid and reopening included (each with the person's own permission).
- [ ] Going through this step's screens: check each action, PIN or password, and change the list if needed.

## 1. Screens
- To agree with the user when this step starts (mock data where the server isn't ready).

## 2. Development (the feature complete, no tests)
- Starts after the user approves the screens.

## 3. Hard testing list (run later, when the user says)
- To write once development is done.

## DGII printing from an order (to do; user, 2026-11-23)
- The order's Print button offers both receipts: "Preliminary bill" (any time, again and again, order stays open) and "Fiscal
  invoice" (once; then Reprint). After a fiscal invoice the order can't be edited: changes need a credit note. Details and rules in
  `15-payments-and-receipts.md` → "DGII: preliminary bill and fiscal invoice".

## Done
- Nothing yet.
