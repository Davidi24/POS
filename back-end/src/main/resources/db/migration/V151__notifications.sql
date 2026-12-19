-- Step 6, notifications (decided 2026-11-30, doc/production-ready/06-notifications.md).

-- What a notification shows besides its words: whose table or order it is (or who did it), the table, whether every till
-- and tablet on the floor shows it (FLOOR, no one person) and whether it's urgent (security alerts can't be muted).
ALTER TABLE notifications ADD COLUMN person_name varchar(100);
ALTER TABLE notifications ADD COLUMN table_label varchar(40);
ALTER TABLE notifications ADD COLUMN audience varchar(10) NOT NULL DEFAULT 'PERSONAL' CHECK (audience IN ('PERSONAL', 'FLOOR'));
ALTER TABLE notifications ADD COLUMN urgent boolean NOT NULL DEFAULT false;
CREATE INDEX idx_notifications_floor ON notifications (branch_id, created_at DESC) WHERE audience = 'FLOOR';

-- Who is told about the security alerts (Admin Hub → Settings → Notifications), as the four older lists are: roles,
-- Owner, Admin and Manager to start with (decided 2026-11-30).
ALTER TABLE settings ADD COLUMN account_locked_alert_roles varchar(500) NOT NULL DEFAULT 'OWNER,ADMIN,MANAGER';
ALTER TABLE settings ADD COLUMN till_paused_alert_roles varchar(500) NOT NULL DEFAULT 'OWNER,ADMIN,MANAGER';
ALTER TABLE settings ADD COLUMN outside_network_alert_roles varchar(500) NOT NULL DEFAULT 'OWNER,ADMIN,MANAGER';

-- A till or tablet on the floor shows floor notifications (and plays a sound for them) unless switched off.
ALTER TABLE devices ADD COLUMN shows_floor_notifications boolean NOT NULL DEFAULT true;
ALTER TABLE devices ADD COLUMN floor_sound boolean NOT NULL DEFAULT true;

-- Phones that get push notifications (Google's push service), one row per signed-in phone.
CREATE TABLE push_devices (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token varchar(500) NOT NULL,
    platform varchar(20) NOT NULL DEFAULT 'ANDROID',
    device_name varchar(100),
    created_at timestamptz NOT NULL DEFAULT now(),
    last_seen_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_push_devices_token UNIQUE (token)
);
CREATE INDEX idx_push_devices_user ON push_devices (user_id);

-- Step 14's decision: can waiters change each other's orders? TELL = yes, and the waiter is told; OWN = only their own.
ALTER TABLE settings ADD COLUMN waiters_change_others_orders varchar(10) NOT NULL DEFAULT 'TELL'
    CHECK (waiters_change_others_orders IN ('TELL', 'OWN'));
