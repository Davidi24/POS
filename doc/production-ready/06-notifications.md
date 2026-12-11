# 6. Notifications

Status: Hard testing list ready (Not started → Screens → Development → Hard testing list ready → Done)

## Where it is
- App: the bell in every top bar (`NotificationBell`), bottom-left toasts (`BottomToast`), Settings → Notifications.
- Server: notifications, and the "who is told" role lists in settings.

## How it is now
- Toasts pop up for: seating over the limit (`TABLE_SEATING_OVER_LIMIT`), special-case actions (`SPECIAL_CASE_ACTION`), orders closed as unpaid (`ORDER_CLOSED_UNPAID`).
- Who is told is a setting per topic: seating limits, unpaid orders, special cases, bookings (default Owner, Manager).

## This step
- [x] The notification system itself: the list, read and unread, the settings respected (2026-11-30).
- [ ] Each later step checks its own notifications.
- [x] From step 4 (user, 2026-11-21): "My problems" for whoever sent "Report a problem" (where it stands, who has it, the
  answer; told when it's solved), and the support admin told when a ticket is given to them (decide-later step 4 #2, #3).

## Decisions to take
- [x] Tell the owner when a till, tablet or screen is turned away for being on another network (who is told: see the security
  alerts below, Owner, Admin and Manager to start with) ("Bar till tried from another
  network"), so they can allow the new network at once (decided in step 5 on 2026-11-28: "tell the owner in step 6"). Today it
  shows only in Settings → Devices & printing → "Tried from other networks" and in the Audit log.
- [x] Phone notifications (push) or only inside the app? Decided 2026-11-30 (user: "real phone push … but in settings, in
  profile, I decide what notifications to receive, for a waiter for example"): real phone push, arriving even when the app is
  closed (Android, through Google's push service), and inside the app as now. Each person chooses which notifications they get
  in their own Profile (a waiter too), not only the Admin Hub's "who is told".
- [x] What a person's Profile choice switches off. Decided 2026-11-30 (user: "go with C"): Profile → Notifications lists only the
  kinds that person's role can get, one switch each, for the phone only; switched off, the phone stays quiet but the bell in the
  app still keeps it, so nothing is lost. Security alerts (account locked, till paused, till tried from another network) can't
  be muted on the phone (Claude's suggestion, taken as the default since the user didn't object; change it if they do).
- [x] What Settings → Notifications holds (an empty page today). Decided 2026-11-30 (user: "in settings goes the one who
  manages the notifications, who sees what, a configuration kind of thing; in profile settings go personal preferences"):
  Admin Hub → Settings → Notifications is where whoever manages the restaurant sets who is told about what, for every kind (the
  four role lists now on Tables → Seating, Tables → Special cases, Payments and Reservations move there, plus the new kinds);
  Profile → Notifications is each person's own choice. The old pages keep a line "Who is told: … · Change" that opens the
  Notifications page on that kind (Claude's suggestion, taken as the default; change it if the user doesn't want it).
- [x] Tell the chosen roles when an account locks after 8 wrong passwords, and when a till pauses after wrong PINs (10 now,
  the restaurant's setting), with a "Who is told" setting? Decided 2026-11-30 (user: "go with A, like owner, admin and manager;
  of course they take it, but the owner can change who takes it and who not"): yes, as roles; account locked, till paused and
  till tried from another network each tell Owner, Admin and Manager to start with, and the owner changes the roles in Settings
  → Notifications (decide-later step 1 #1; moved here from Settings on 2026-11-24).
- [x] Problem tickets: email on top of the app and the phone? Decided 2026-11-30 (user: "go with C"): a support admin given a
  ticket (or one moved to them) is told in the app, on the phone and by email; the person who reported the problem is told in
  the app and on the phone when it's solved, with the answer and a link to it in "My problems", no email.

- [x] Shared tills and tablets (many people sign in on them with a PIN, and a waiter may have no phone at all). Decided
  2026-11-30 (user: "the phone is more when you want to see your salary… we should not focus on getting it in your own phone";
  "everybody can see the notifications"): (1) work notifications go to the floor, not to one person ("T07 is ready to pick up
  · Marco", "T12 asked for the bill · Sara", "The Hoxha booking has arrived"): every till and tablet of the branch shows them
  with the table and the waiter's name, also as a strip on the locked PIN screen, and whoever signs in can open them; each
  device has a switch in Admin Hub → Devices, "Shows floor notifications" (to leave out the bar or the office till); (2) each
  person's bell keeps what was about their tables and orders, so when Marco signs in on any tablet he sees what he missed;
  (3) the phone is optional: whoever has the app there gets push for what's about them (shifts, pay, and their own work
  notifications if they switch them on in Profile); nothing depends on having a phone; (4) manager notifications (security,
  unpaid, special cases) go only to the chosen roles, on a shared tablet only while one of them is signed in, never on the PIN
  screen. New in this step: "order ready to pick up" as the first floor notification (today only POS → Kitchen Status shows it),
  and "<waiter> changed your order" (from step 14's decision on waiters changing each other's orders).

- [x] Computers and sound. Decided 2026-11-30 (user: "good, I agree with you"): a computer whose app is minimised or behind other
  windows gets the system's own pop-up (a click opens the app on it); nothing while the app is closed (only phones get push).
  Floor notifications play a short sound on tills and tablets, with a switch per device in Admin Hub → Devices beside "Shows
  floor notifications". Phone push needs a Google Firebase project made with the user's account (they'll be guided); Android
  only, there's no iPhone app.

## PIN or password (check here)
Rule (user, 2026-11-25): a PIN does the job, a password changes the system (server `security/rbac/PinSignIn.PASSWORD_ONLY`,
a PIN sign-in gets its permissions without those). Now for this step: reading and opening notifications works on PIN; who is told about what (Admin Hub settings) needs the password.
- [x] Decided 2026-11-30 (user agreed to A): kept as written. On a PIN: read, open and mark notifications read. With the
  password: Settings → Notifications (who sees what) and one's own choices in Profile → Notifications.
- [ ] Going through this step's screens: check each action, PIN or password, and change the list if needed.

## 1. Screens
- [x] The bell agreed with the user on 2026-11-30 after several rounds (two background colours, grey for urgent, the 3D
  picture without a tile, the person on top and the time with the dot under it on the right, a pulsing Urgent after the
  kind, lines between rows, a solid scrollbar over the rows' edge, no band at the bottom).

## 2. Development (the feature complete, no tests)
- [x] Done 2026-11-30 (user: "fill all the develop tickets, finish all the development, don't do hard testing"):
  - Server: V151; who is told about the security alerts (`PATCH …/settings/notifications`) and "Waiters change each other's
    orders" (`PATCH …/settings/order-editing`); security alerts (account locked, till paused, outside the network; urgent, once
    per 10 minutes per thing); food ready and bill asked for (floor + the waiter), booking arrived (floor); someone changing
    another waiter's order (told, or refused with OWN); tickets (support admin told in the app and by email, the reporter told
    when solved; `GET …/requests/mine`); a person's own feed across restaurants (`/notifications/mine`); the floor feed for
    tills (`/public/devices/{d}/floor-notifications`) with each till's "Shows floor notifications" and "Sound"; phone
    registration and the push sending path, quiet until a Firebase project exists. Long words: titles ≤ 150, messages ≤ 600,
    cut at a whole character with "…".
  - App: the real bell in the agreed look (titles two lines, messages three with More / Less, name and table tags capped,
    counts 99+); a click opens the right place and marks what it came for (booking opened in Reservations; order opened and
    flashing in Orders, an unpaid one in History; table pulsing with a pill on Tables; the device's page in Admin Hub →
    Devices; the person's lines in the Audit log; the ticket flashing and opened on the Requests board; the problem framed
    in Profile → My problems); arriving ones pop up bottom left in every workspace with Open / Later, the computer's own
    pop-up when the app isn't in front; the PIN screen of a till shows "On the floor now"; a short sound on tills;
    Settings → Notifications (who is told; the four older lists moved here, the old pages say where); Profile →
    Notifications (phone switches, security locked on, read-only on a PIN) and My problems; Devices → a till's Floor
    notifications card.
  - Left for later: Google Firebase (the user's project and its key; then the Android app registers its token and
    `PushGateway` sends for real); the old pages' "Who is told · Change" link is a plain line pointing to Settings →
    Notifications.

## 3. Hard testing list (run later, when the user says)
- [x] Written once development is done (2026-11-30):
  1. Bell: unread count and "N new" match; Mark all as read clears both; one click marks one read at once and stays read
     after reopening; 0 / 1 / 99 / 100+ unread show right; the kind chips count and filter; Today / Yesterday / dates.
  2. Long words: a 600-character message folds to three lines with More / Less; a 150-character title takes two lines;
     a long person name and "T04 + T05 + T06 + T07 + T08" are cut with "…" and never push the time off; emojis are never
     cut in half; the arrival card stays one size.
  3. Each kind's click opens the right place and marks it: booking review / booking arrived → Reservations with the booking
     open; food ready / bill asked for / someone changed your order → Orders with the order open and its card flashing;
     closed as unpaid → History on that order; unusual seating / no action taken at a table → Tables with the table
     pulsing; till paused / outside network / connect request → Admin Hub → Devices on that device; account locked →
     Audit log searched for that person; ticket given to me → Requests board, the ticket flashing and open; my problem
     solved → Profile → My problems with it framed. Also from inside POS (no second POS opened), from the workspace picker,
     from the Admin Hub, Inventory and Statistics; and a person without the target workspace (nothing breaks).
  4. Who is told: change each list in Settings → Notifications and check only those roles get it; the person who did it
     never gets their own; owners get them wherever their branch is; a role list left empty tells nobody; a PIN sign-in
     can't change the settings.
  5. Security alerts: 8 wrong passwords lock the account and Owner/Admin/Manager are told once (not again within 10
     minutes); 10 wrong PINs pause a till and they're told; a till outside the network (PIN and connecting) tells them;
     urgent rows are grey with the pulsing tag; they reach the phone even with every phone switch off.
  6. Floor: food ready shows on every till of the branch (not other branches), on the PIN screen too, with the waiter's
     name and the table; the waiter also gets it in their own bell (not when they marked it ready themselves); a till with
     "Shows floor notifications" off shows none; "Sound" off is silent; bill asked for and booking arrived the same.
  7. Waiters change each other's orders: TELL → the change works and the waiter is told (once in 5 minutes for a burst);
     OWN → a waiter is refused ("This is Marco's order…") while Marco is clocked in, allowed once he clocks out; a manager
     is never refused and the waiter is told.
  8. Tickets: assigning tells the support admin in the app (outside any restaurant too, through /notifications/mine) and by
     email; taking it yourself tells nobody; solving tells the reporter (not when they solved it themselves); My problems
     shows Open / Assigned / In progress / Solved and the answer; another person's problems never show.
  9. Pop-ups: arriving notifications show bottom left in every workspace, at most three, hide after 6 s (12 s urgent), Open
     goes where the bell would; on a computer with the app behind other windows the system's pop-up shows and a click brings
     the app forward on it.
  10. Profile → Notifications: switches load and save; a failed save goes back with a message; security always on and
      locked; read-only on a PIN.
  11. Leaks and errors: /notifications/mine only ever returns my own; the floor feed refuses a wrong or missing device
      secret (401) and never shows another branch; device floor switches need Manage devices and the password; bad bodies
      on the new PATCH/PUT endpoints answer 400, never 500.
  12. Phones (after Firebase): a registered phone gets a personal notification, a switched-off kind stays quiet, a dead
      token is forgotten; signing out forgets the phone.
- [ ] Run (later, when the user says).

## Done
- Nothing yet.
