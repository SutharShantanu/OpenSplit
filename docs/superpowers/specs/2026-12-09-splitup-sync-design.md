# Splitup ↔ OpenSplit group sync — design

Date: 2026-12-09
Status: draft v2 (updated with the user's answers), awaiting approval

## Intent

The user keeps using both Splitup (https://splitup.sunnydx.dev, a Splitwise-like web app) and
OpenSplit. "RK Expenses" exists in both apps: the OpenSplit copy came from a CSV export and has
three real OpenSplit members (the user, Zeeshan Beg, flame lame), 166 expenses. A few expenses exist
only in OpenSplit and were never added to Splitup. The user wants OpenSplit to
stay in sync with Splitup the way Google contact sync stays in sync across devices: quietly, in the
background, without re-entering anything. They also want to add, edit, delete and settle up from
OpenSplit and have that land in Splitup.

Splitup stays the source of truth. OpenSplit is a synced mirror that can also send the user's own
changes back.

## Goals

- Link one or more Splitup groups to OpenSplit groups. First target: "RK Expenses" (Splitup id 6,
  3 members, INR, 167 expenses).
- Pull: new, edited and deleted Splitup expenses and settle-up payments appear in the linked
  OpenSplit group, with exact per-person paid/owed amounts, so OpenSplit balances match Splitup's.
- Push: in a linked group, the user's add / edit / delete expense and record settle-up in OpenSplit
  are sent to Splitup.
- Background sync on the phone (periodic + on app open + manual "Sync now"), offline-first:
  local changes queue and are sent when online.
- No duplicates, ever: retries and two devices syncing at once must converge to one copy.
- Free: no paid service, no new server.

## Non-goals (v1)

- Syncing groups that are not linked, or Splitup direct (1:1, non-group) expenses.
- Recurring bills, receipt scanning, comments and attachments (stay OpenSplit-only).
- Creating Splitup groups or changing Splitup group membership from OpenSplit.

## Anti-goals (failure even if it "works")

- Spamming the user's Splitup friends: no write to Splitup that the user didn't make themselves in
  OpenSplit. Pull must never trigger a push (no echo loops).
- Silently overwriting a friend's change in Splitup with a stale OpenSplit copy.
- Money drift: per-person amounts off by a paisa from Splitup.
- Duplicate expenses after retries, crashes or two devices.

## Constraints and facts (verified 2026-12-09)

Splitup has no REST API. Its only programmatic surface is an MCP server:

- Endpoint `POST https://splitup.sunnydx.dev/mcp`, JSON-RPC 2.0, streamable HTTP. Responses come as
  `text/event-stream` (`data:` line holds the JSON). Stateless calls work without `initialize` /
  session id. Header `MCP-Protocol-Version: 2025-06-18`.
- Auth: `Authorization: Bearer <token>`. OAuth 2.1 authorization server at the same origin:
  `/oauth/authorize`, `/oauth/token`, `/oauth/register` (dynamic client registration),
  `/oauth/revoke`; `authorization_code` + `refresh_token`, PKCE `S256`, public clients allowed
  (`token_endpoint_auth_method: none`). Scopes `splitup.read splitup.write`. Personal access tokens
  from the Connections page also work.
- Tool results: `result.content[0].text` is a JSON string.
- Money is `{currency, minor, amount, formatted}`; `minor` is integer minor units. Writes take
  decimal strings in major units ("1250.50").
- Relevant tools:
  - `whoami` → user id/name/email, default currency, canWrite.
  - `list_groups`, `get_group(group, expense_limit)` → members (id, name, balances), expenseCount.
  - `search_expenses(group, from, to, type, limit≤100, …)` → newest first; items have id, date,
    description, amount, category, type (`expense`/`payment`), group, paidBy, updatedAt. No
    "updated since" filter.
  - `get_expense(expense_id)` → adds `deleted`, `createdBy`, `createdAt`, `shares[]` (person,
    paid, owes), `split{method, among}`, `settlement`, `history[]`.
  - `list_activity(limit, group)` → newest first: id, at, type, summary, by, group, expenseId.
    Includes edits, deletes and payments by anyone.
  - `add_expense(group, description, amount, currency, date, paid_by|payers,
    split{method, among|values|items}, category, notes, idempotency_key)`.
  - `edit_expense(expense_id, expected_updated_at, …only changed fields)` — refuses if the expense
    changed since `expected_updated_at`.
  - `delete_expense(expense_id, confirm: true)` (soft delete), `restore_expense`.
  - `record_payment(person, group, direction i_paid|they_paid, amount, currency, date, method
    cash|upi|bank|other, reference, note, idempotency_key)`, `undo_payment(batch_id|expense_id, confirm)`.
  - Categories enum: general, food, groceries, transport, home, utilities, travel, shopping,
    entertainment, health.
- Writes notify the people involved and show "via <client name>" in Splitup's activity feed.

OpenSplit side (existing code to build on):

- Firestore: `groups/{id}` (`Group.memberIds`), `groups/{id}/expenses/{id}` (`Expense`), settlements
  (`Settlement`: fromUid, toUid, amount, method CASH/UPI/BANK_TRANSFER/OTHER).
- Guest members already exist for CSV imports: `GroupCsvImporter` uses pseudo-uids
  `csv-guest:<group>:<name>` in `memberIds` and resolves them to display names. Reuse this pattern.
- WorkManager is already used (`DebtReminderWorker`, `RecurringExpenseWorker`); OkHttp is a dependency.
- Expense repository flows start with an empty placeholder then the Firestore snapshot.

## Approaches considered

1. **A — Splitup → OpenSplit read-only mirror.** Safest, but the user wants to enter expenses in
   OpenSplit. Rejected.
2. **B — full two-way sync of everything** (any OpenSplit member's change, all fields). Highest risk
   of overwriting friends' changes and of noisy notifications. Rejected.
3. **C+ (chosen by the user, extended to edits/deletes/settle-ups)** — pull everything from Splitup;
   push only the current user's own add / edit / delete / settle-up in linked groups, guarded by
   Splitup's `expected_updated_at` and `idempotency_key`. Splitup remains the source of truth.

Where it runs (builder's call, stated to the user):

- **On-device (chosen):** WorkManager job on the phone, OAuth token in encrypted storage. Free, no
  server, matches how Android account sync works.
- Cloudflare Worker cron (the repo already has `worker/`): syncs while the phone is off, but stores
  the user's Splitup refresh token server-side and needs Firestore admin writes. Rejected for v1.

## Design

### Who sees sync

- OpenSplit has no admin role. The group's `createdBy` is treated as its admin for sync.
- Only the creator sees the Splitup connection, the link controls, "Sync now" and the review list.
  Other members see only a read-only "Synced with Splitup" chip.
- The OpenSplit account is suthar.shantanu.07@gmail.com (moved from the old account on
  2026-12-09); it owns RK Expense. The Splitup account is separate; linking does not require the
  emails to match.

### Connection

- Settings → "Connected services" → "Splitup": sign in via browser (Custom Tab or `ACTION_VIEW`),
  OAuth authorization code + PKCE. The app registers itself once with `/oauth/register` as a public
  client named "OpenSplit" with redirect `opensplit://splitup/callback` (exact scheme left to the
  builder; must be registered in the manifest). Request `splitup.read splitup.write`.
- Store access + refresh token in the app's existing encrypted preferences, per OpenSplit user.
  Refresh on 401. "Disconnect" revokes via `/oauth/revoke` and clears tokens; synced data stays.
- After sign-in, call `whoami` and remember the Splitup user id ("me").

### Linking a group

- Entry point: OpenSplit group → group settings → "Splitup sync" (creator only). Pick a Splitup
  group from `list_groups`. Only groups the user created, with matching currency, can be linked.
  A new OpenSplit group can also be created from a Splitup group.
- Linking an existing group runs a one-time reconciliation before any sync (see below). Nothing is
  written to either side until the user confirms the reconciliation screen.
- Store the link on the OpenSplit group doc: `splitup: {groupId, linkedBy, activityCursor,
  lastFullSyncAt}`. A group links to at most one Splitup group.
- Linked groups show a small "Synced with Splitup" chip and last-sync time.

### People

- Store a person map on the link: `splitup.people: {<splitupPersonId>: <openSplitUid>}`.
- The current user's Splitup id (`whoami`) maps to their Firebase uid.
- At link time, each other Splitup member is matched to an existing OpenSplit member (real uid or
  `csv-guest:`) by name, shown to the user to confirm or change. RK: Zeeshan Beg → his real uid,
  flame lame → their real uid.
- A Splitup member with no match becomes a guest uid `splitup:<splitupPersonId>` in
  `Group.memberIds`, displayed with the Splitup name. Guest resolution must handle this prefix
  wherever `csv-guest:` is handled today.
- Pushing works for any mapped person, real or guest.

### Reconciliation when linking an existing group

Goal: link RK Expense without creating duplicates and without losing OpenSplit-only expenses.

- Pull the full Splitup group (expenses and payments) without writing.
- Match each Splitup item to an OpenSplit item by date + amount (minor units) + payer, with the
  description as a tie-breaker. One-to-one: each OpenSplit item matches at most one Splitup item.
- Matched: the OpenSplit doc is re-keyed to `splitup-<id>` (or gets `splitup.id` set) and takes
  Splitup's values for shares and category. Splitup wins.
- Only in Splitup: imported as new synced items.
- Only in OpenSplit: shown in a review list, each with "Send to Splitup", "Keep local only" or
  "Delete". Default is "Keep local only"; nothing is pushed without a tap. "Keep local only" items
  get `splitup.localOnly = true` and are never pushed later.
- Before linking, the screen shows counts (matched / Splitup-only / OpenSplit-only) and
  OpenSplit's and Splitup's balances side by side. The user confirms or cancels. Cancel leaves
  both sides unchanged.

### Model mapping

| Concept | Splitup | OpenSplit |
|---|---|---|
| Expense id | int `42` | doc id `splitup-42` (deterministic) |
| Local-first add | — | random doc id with `splitupPending{idempotencyKey}`; replaced by `splitup-<id>` once acknowledged |
| Amount | `minor` int | Double = minor / 10^digits (digits from `CurrencyFormatter`'s currency minor units) |
| Push amount | decimal string | `BigDecimal` built from minor units, never from Double arithmetic |
| Payers | `paidBy[]` / `shares[].paid` | single → `paidBy`; several → `multiPayer` |
| Owed | `shares[].owes` | `splits[].amount` (exact amounts from Splitup, whatever the method) |
| Split method | equal/exact/percent/shares/items | EQUAL/EXACT/PERCENTAGE/SHARES/ITEMIZED (kept for display/editing) |
| Category | 10 enum values | Fixed two-way map; unknown OpenSplit category → `general`; original Splitup value kept in `splitup.category` so round-trips are not lossy |
| Date | `YYYY-MM-DD` | Timestamp at local noon of that date |
| Deleted | `deleted: true` / activity | `isDeleted = true` |
| Payment | expense with `type: payment` | `Settlement` (doc id `splitup-<id>`); cash/upi/bank/other ↔ CASH/UPI/BANK_TRANSFER/OTHER |
| Version | `updatedAt` | `splitup.updatedAt` on the synced doc |

Every synced doc carries `source: "splitup"` and `splitup: {id, updatedAt}`.

### Pull (Splitup → OpenSplit)

- Full sync (first link, or when the cursor is lost): page `search_expenses(group, type: all,
  limit: 100)` backwards by date (`to` = oldest date seen; dedupe by id across page edges), then
  `get_expense` per id for shares. Upsert by deterministic doc id.
- Incremental sync: `list_activity(group, limit: 50)` newest first, read back until the stored
  `activityCursor` (last seen activity id); collect affected `expenseId`s; `get_expense` each; upsert
  or mark deleted. If the cursor isn't found within a bounded number of pages, fall back to full sync.
- Upsert only when `splitup.updatedAt` changed. Synced writes never enqueue a push.
- Triggers: periodic WorkManager (15 min, network required), app foreground, manual "Sync now",
  and right after a successful push.

### Push (OpenSplit → Splitup) — the user's own actions in linked groups only

- Durable outbox (Room or a Firestore subcollection — builder's call) processed by a WorkManager
  job; survives restarts and offline periods.
- Add: write locally first ("Syncing…"), outbox `add_expense` with a stable `idempotency_key`
  (8–64 chars, generated once per expense). On success, replace the local doc with `splitup-<id>`
  and re-pull it.
- Edit: `edit_expense` with only changed fields plus `expected_updated_at`. If refused because it
  changed: re-pull, keep the user's edit as a draft, mark the expense "Changed in Splitup — review".
  Never force.
- Delete: `delete_expense(confirm: true)` after the user's normal delete confirmation.
- Settlements sync both ways no matter where they were recorded or who paid whom.
  - Pull: every Splitup payment in the group (`type: payment`) becomes an OpenSplit `Settlement`,
    including payments between two other members.
  - Push, payment involving the user: `record_payment(person, group, direction, amount, method,
    note, idempotency_key)`.
  - Push, payment between two other members (e.g. Zeeshan → flame lame): Splitup's
    `record_payment` only takes payments to or from the signed-in user (verified 2026-12-09 from
    its tool schema). Send it as a stand-in expense instead: `add_expense(description:
    "Payment: Zeeshan Beg → flame lame", paid_by: Zeeshan, split: exact {flame lame: amount},
    category: general, idempotency_key)`. This moves balances exactly like a payment. The OpenSplit
    `Settlement` stores `splitup.id` of that expense and `splitup.kind = "standin"`, and the pull
    maps it back to the same settlement (never to a second expense). Undo deletes the stand-in
    with `delete_expense`.
- Settlement undo, both ways. Splitup supports `undo_payment`; OpenSplit has no settlement undo
  today. Add `isDeleted: Boolean = false` to `Settlement`, exclude deleted settlements from every
  balance and history calculation, and add an "Undo settlement" action. Undo in OpenSplit →
  `undo_payment`. A payment undone in Splitup → pulled as `isDeleted = true`.
- Failures: validation errors → "Not synced" with Retry / Edit / Delete; network/5xx → retry with
  backoff; 401 → refresh token, then ask to reconnect.
- Echo protection: the pull after a push sees the same `updatedAt` → no-op.

### Changes made by other OpenSplit members

- Other members (Zeeshan, flame lame) can still add expenses in the linked group in OpenSplit.
  These are not pushed from their devices (they have no Splitup connection). They go to the
  creator's review list ("Added in OpenSplit by Zeeshan"), where the creator can send them to
  Splitup or keep them local.
- Synced expenses (`source: "splitup"`) are read-only for members other than the creator, with a
  note "Edit in Splitup". This avoids edits that would be overwritten by the next pull.

### Multiple devices

- Deterministic ids make concurrent pulls idempotent; pushes are enqueued only on the acting device
  and protected by idempotency keys.

## Testing

- Unit tests (no network): money conversion both ways (1/3 splits, 0-digit currencies), category
  round-trip, Splitup JSON → Expense/Settlement mapping, activity cursor logic, outbox state
  machine, SSE `data:` parsing.
- Live test only in the user's Splitup group "OpenSplit sync test" (Splitup id 20, only the user,
  INR) and a fresh OpenSplit test group — never RK Expenses, on either side, until the user approves
  linking it.
- Reconciliation tested first with a dry-run report against RK (read-only on both sides): counts
  and the OpenSplit-only list, shown to the user before the real link. Cycle on the phone: add in OpenSplit → appears in Splitup; edit in
  Splitup → updates OpenSplit; edit in OpenSplit → updates Splitup; concurrent edit → conflict
  shown; delete both ways; idempotent retry. Settle-up needs a second member: builder checks what
  Splitup allows in a 1-member group and reports before touching any real friend.
- Splitup's tools can't delete groups; the user removes the test group on the website afterwards.

## Left to the builder

- Outbox storage, redirect scheme, screen layouts and status visuals, category name table details,
  page sizes and backoff values.

## Confirmed by the user

- Pull everything; push the user's own add / edit / delete / settle-up and settlement undo.
- Settlement undo kept in OpenSplit because Splitup supports it.
- Settlements sync both ways no matter where they were recorded, including payments between two
  other members.
- Only the creator sees sync options.
- The RK friends are already real OpenSplit members; they are mapped, not turned into guests.
