# Splitup Sync Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Keep a linked OpenSplit group in sync with a Splitup group: pull everything, push the
creator's own expense and settlement changes, settlements both ways.

**Architecture:** On-device only. A small MCP client (OkHttp, JSON-RPC over streamable HTTP) talks
to Splitup. A puller writes Splitup data into Firestore under deterministic ids. Decorating
repositories catch the creator's own writes in linked groups and queue them in a local outbox,
which a WorkManager job sends. One sync screen (creator only) holds connect, link, reconcile,
review and "Sync now".

**Tech Stack:** Kotlin, Jetpack Compose, Firestore, OkHttp 4.10, WorkManager, `org.json`
(Android built-in), EncryptedSharedPreferences, Robolectric for tests.

**Spec:** `docs/superpowers/specs/2026-12-09-splitup-sync-design.md`

## Global Constraints

- No new dependencies. No server. No Firestore rule changes (current rules already let members
  write group fields, expenses and settlements).
- Splitup endpoint `https://splitup.sunnydx.dev/mcp`; headers `MCP-Protocol-Version: 2025-06-18`,
  `Accept: application/json, text/event-stream`, `Authorization: Bearer <token>`.
- OAuth: `/oauth/register`, `/oauth/authorize`, `/oauth/token`, `/oauth/revoke`; PKCE S256; public
  client; scope `splitup.read splitup.write`; redirect `opensplit://splitup/callback`.
- Money: Splitup `minor` ints are the truth. Push amounts are decimal strings built with
  `BigDecimal.valueOf(minor, digits)`, never from Double arithmetic.
- Deterministic doc ids: expense `splitup-<id>`, settlement `splitup-<id>`.
- Pull never enqueues a push. Only `group.createdBy` sees sync UI and only their device pushes.
- `idempotency_key`: 8–64 chars of `A-Za-z0-9_-`, generated once per outbox entry.
- Live tests only in Splitup group id 20 ("OpenSplit sync test") and a fresh OpenSplit test group.
  RK Expenses (Splitup id 6) is read-only until the user approves the real link.
- Commits as SutharShantanu, no Claude co-author line.
- Build: `export JAVA_HOME=~/.jdks/jdk-21.0.12.1+1`; tests `./gradlew :app:testDebugUnitTest`.

## Review Focus

- Edit refused because a friend changed the expense in Splitup meanwhile: the user's edit must
  survive and the expense shows "Changed in Splitup — review"; never force-overwrite. Test in Task 7.
- App killed or offline between local write and push: the outbox entry must survive and send
  exactly once (same idempotency key). Test in Task 7.
- Settlement between two other members pushed as a stand-in expense must come back on pull as
  the same Settlement, not as a new expense. Test in Task 6.
- 1/3 splits (₹100 among 3): per-person amounts must equal Splitup's `owes` minor units exactly,
  and balances must sum to zero. Test in Task 3.
- Activity cursor not found (more new activity than the page budget): must fall back to full
  sync, not silently skip changes. Test in Task 6.

---

### Task 1: Sync fields on models, settlement undo

**Files:**
- Create: `app/src/main/java/com/opensplit/domain/model/SplitupRef.kt`
- Modify: `domain/model/Expense.kt`, `domain/model/Settlement.kt`, `domain/model/Group.kt`,
  `domain/repository/Repositories.kt:84-87`, `data/repository/SettlementRepositoryImpl.kt`,
  `ui/screens/SettlementHistoryScreen.kt`
- Test: `app/src/test/java/com/opensplit/domain/model/FirestoreFieldNamesTest.kt`

**Interfaces:**
- Produces:
  - `data class SplitupRef(val id: Long = 0, val updatedAt: String = "", val category: String? = null, val kind: String? = null /* "standin" */, val localOnly: Boolean = false, val pending: String? = null /* idempotency key while unacknowledged */, val conflict: Boolean = false)`
  - `data class SplitupLink(val groupId: Long = 0, val linkedBy: String = "", val activityCursor: String? = null, val lastSyncAt: Timestamp? = null, val people: Map<String, String> = emptyMap() /* splitupPersonId -> uid */)`
  - `Expense.splitup: SplitupRef? = null`, `Settlement.splitup: SplitupRef? = null`,
    `Settlement.isDeleted: Boolean = false` (same `@PropertyName("isDeleted")` pair as `Expense`),
    `Group.splitup: SplitupLink? = null`. These must be model fields: `updateExpense` writes the
    whole object, so an unmodelled field would be wiped on every edit.
  - `SettlementRepository.undoSettlement(groupId: String, settlementId: String): Result<Unit>` —
    sets `isDeleted = true` with `.enqueue()`.
  - `getSettlementsForGroup` emits only `!isDeleted` settlements, so every balance path drops
    undone settlements without touching `BalanceCalculator`.

- [ ] **Step 1: Failing tests** in `FirestoreFieldNamesTest`: `Settlement(isDeleted = true)`
  serialises with key `isDeleted` (not `deleted`); `Expense(splitup = SplitupRef(id = 42))` and
  `Group(splitup = SplitupLink(groupId = 6))` round-trip through the test's existing mapper.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*FirestoreFieldNamesTest'` — FAIL (unresolved fields).
- [ ] **Step 3: Add the fields and `undoSettlement`;** filter deleted in the settlement flow.
- [ ] **Step 4: Add "Undo settlement"** to each row in `SettlementHistoryScreen` (confirm dialog
  "Undo this settlement? Balances go back to before it."), calling `undoSettlement`, and log an
  activity entry like the existing settlement activity.
- [ ] **Step 5: Run the full unit suite** — PASS.
- [ ] **Step 6: Commit** `feat(settle): add settlement undo and Splitup sync fields`

### Task 2: Splitup MCP client

**Files:**
- Create: `app/src/main/java/com/opensplit/data/splitup/SplitupClient.kt`
- Test: `app/src/test/java/com/opensplit/data/splitup/SplitupClientTest.kt` (Robolectric, for `org.json`)

**Interfaces:**
- Produces:
  - `class SplitupClient(http: OkHttpClient, token: suspend () -> String, refresh: suspend () -> Boolean)`
  - `suspend fun call(tool: String, args: JSONObject = JSONObject()): JSONObject` — posts
    `{"jsonrpc":"2.0","id":n,"method":"tools/call","params":{"name":tool,"arguments":args}}`,
    reads the `data:` line, returns `JSONObject(result.content[0].text)`.
  - `sealed class SplitupError : Exception { Unauthorized; Conflict(msg); Validation(msg); Network(cause) }`
    — 401 → `refresh()` once then retry, else `Unauthorized`; `result.isError` with text containing
    "changed since" → `Conflict`; other `isError` → `Validation`; IOException/5xx → `Network`.
  - `internal fun parseSse(body: String): JSONObject` — last `data:` line; also accepts a plain JSON body.

- [ ] **Step 1: Failing tests** using an OkHttp `Interceptor` with canned responses (no new dep):
  `parseSse("event: message\ndata: {\"id\":1}\n\n")` gives id 1; a `whoami` call returns the parsed
  text object; 401 then 200 calls `refresh` once and succeeds; `isError` "Expense changed since …"
  throws `Conflict`; 500 throws `Network`.
- [ ] **Step 2: Run** `--tests '*SplitupClientTest'` — FAIL.
- [ ] **Step 3: Implement.** **Step 4: Run** — PASS.
- [ ] **Step 5: Commit** `feat(splitup): add MCP client`

### Task 3: Mapping between Splitup and OpenSplit

**Files:**
- Create: `app/src/main/java/com/opensplit/data/splitup/SplitupMapper.kt`
- Test: `app/src/test/java/com/opensplit/data/splitup/SplitupMapperTest.kt` (Robolectric)

**Interfaces:**
- Consumes: `SplitupRef`, `SplitupLink.people` (Task 1).
- Produces (object `SplitupMapper`):
  - `fun toExpense(json: JSONObject /* get_expense */, groupId: String, people: Map<String,String>): Expense`
    — id `splitup-<id>`; amounts = `minor / 10^digits` with digits from `CurrencyFormatter`'s minor
    units; `paidBy` when one payer else `multiPayer`; `splits` from `shares[].owes`; `splitType`
    from `split.method` (equal/exact/percent/shares/items → EQUAL/EXACT/PERCENTAGE/SHARES/ITEMIZED);
    date = local noon of `YYYY-MM-DD`; `isDeleted` from `deleted`; `splitup = SplitupRef(id, updatedAt, category)`.
  - `fun toSettlement(json: JSONObject, groupId: String, people: Map<String,String>): Settlement`
    — for `type: payment`.
  - `fun addExpenseArgs(e: Expense, group: Long, toPerson: (String) -> String, key: String): JSONObject`
    — always `split.method = "exact"` with `values` from `e.splits` (exact amounts keep balances
    identical); `payers` when `multiPayer`, else `paid_by`.
  - `fun editExpenseArgs(old: Expense, new: Expense, splitupId: Long, expectedUpdatedAt: String, toPerson: (String) -> String): JSONObject` — only changed fields.
  - `fun paymentArgs(s: Settlement, me: String, group: Long, toPerson: (String) -> String, key: String): Pair<String, JSONObject>`
    — `"record_payment"` with `direction` `i_paid`/`they_paid` when `me` is payer or payee;
    otherwise `"add_expense"` stand-in: description `"Payment: <from name> → <to name>"`, `paid_by`
    from, exact split of the full amount to `to`, category `general`.
  - `fun toSplitupCategory(openSplit: String): String`, `fun toOpenSplitCategory(splitup: String, original: String?): String`
    — fixed table over the 10 Splitup values; unknown → `general`; pull keeps the original
    OpenSplit name from `SplitupRef.category` when it maps to the same Splitup value.
  - Methods: cash/upi/bank/other ↔ CASH/UPI/BANK_TRANSFER/OTHER.

- [ ] **Step 1: Failing tests:** ₹100 equal among 3 (owes minor 3334/3333/3333) → splits
  33.34/33.33/33.33 summing to 100.00; JPY minor 1000 → 1000.0; push of 33.33 builds `"33.33"`;
  multi-payer → `payers`; `deleted:true` → `isDeleted`; payment me→Zeeshan → `record_payment` +
  `i_paid`; payment Zeeshan→flame → `add_expense` stand-in with exact split to flame; OpenSplit food
  category round-trips; unknown OpenSplit category → `general`.
- [ ] **Step 2: Run** — FAIL. **Step 3: Implement.** **Step 4: Run** — PASS.
- [ ] **Step 5: Commit** `feat(splitup): map expenses and payments`

### Task 4: Sign-in and token storage

**Files:**
- Create: `app/src/main/java/com/opensplit/data/splitup/SplitupAuth.kt`
- Modify: `AndroidManifest.xml` (intent-filter on `MainActivity` for `opensplit://splitup/callback`),
  `MainActivity.kt:160-195` (route that URI to `SplitupAuth.complete`), `di/AppContainer.kt`
- Test: `app/src/test/java/com/opensplit/data/splitup/SplitupAuthTest.kt` (Robolectric)

**Interfaces:**
- Produces:
  - `class SplitupAuth(context: Context, http: OkHttpClient)` — tokens in EncryptedSharedPreferences
    file `"splitup_tokens"` (same setup and corrupt-file recovery as
    `UserPreferencesRepositoryImpl.secureKeys`), keys namespaced by Firebase uid.
  - `suspend fun startSignIn(): Uri` — registers once (`client_name` "OpenSplit",
    `token_endpoint_auth_method` none, cache `client_id`), makes PKCE verifier + S256 challenge and
    `state`, returns the authorize URL; caller opens it with `Intent.ACTION_VIEW`.
  - `suspend fun complete(callback: Uri): Result<Unit>` — checks `state`, exchanges the code.
  - `suspend fun accessToken(): String`, `suspend fun refresh(): Boolean`,
    `suspend fun disconnect()` (calls `/oauth/revoke`, clears), `val connected: StateFlow<Boolean>`.
  - `AppContainer.splitupAuth`, `AppContainer.splitupClient` (lazy).

- [ ] **Step 1: Failing tests:** S256 of the RFC 7636 verifier
  `dBjftJeZ4CVP-mJ92K1RmT2hp8zKXzYI5HmkvFqqYZk` equals `E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM`;
  `complete` with wrong `state` fails without a token request; token response saves access +
  refresh; `disconnect` clears.
- [ ] **Step 2: Run** — FAIL. **Step 3: Implement.** **Step 4: Run** — PASS.
- [ ] **Step 5: Commit** `feat(splitup): OAuth sign-in with PKCE`

### Task 5: Link reconciliation (pure)

**Files:**
- Create: `app/src/main/java/com/opensplit/data/splitup/SplitupReconciler.kt`
- Test: `app/src/test/java/com/opensplit/data/splitup/SplitupReconcilerTest.kt`

**Interfaces:**
- Consumes: `Expense`, `Settlement` from Task 3 mapping.
- Produces:
  - `data class Reconciliation(val matched: List<Pair<Expense, Expense>> /* local to remote */, val matchedSettlements: List<Pair<Settlement, Settlement>>, val splitupOnly: List<Expense>, val splitupOnlySettlements: List<Settlement>, val localOnly: List<Expense>, val localOnlySettlements: List<Settlement>)`
  - `fun reconcile(local: List<Expense>, localSettlements: List<Settlement>, remote: List<Expense>, remoteSettlements: List<Settlement>): Reconciliation`
    — key: same calendar date + same amount in minor units + same payer (multi-payer: same payer
    map); description similarity breaks ties; one-to-one; deleted locals ignored. Settlements:
    date + amount + from + to. Remote stand-ins are already mapped to Settlements by Task 3/6.
  - `fun matchPeople(members: List<User>, splitupPeople: List<Pair<String, String>> /* id, name */): Map<String, String?>`
    — case- and whitespace-insensitive name match, null when none.

- [ ] **Step 1: Failing tests:** identical expense matches; same amount + payer one day apart does
  not; two identical local "Zepto Groceries ₹255" vs one remote → one matched, one localOnly;
  deleted local ignored; "zeeshan  beg" matches "Zeeshan Beg"; unknown name → null.
- [ ] **Step 2: Run** — FAIL. **Step 3: Implement.** **Step 4: Run** — PASS.
- [ ] **Step 5: Commit** `feat(splitup): reconcile existing group on link`

### Task 6: Pull

**Files:**
- Create: `app/src/main/java/com/opensplit/data/splitup/SplitupPuller.kt`
- Test: `app/src/test/java/com/opensplit/data/splitup/SplitupPullerTest.kt`

**Interfaces:**
- Consumes: `SplitupClient.call`, `SplitupMapper`, `SplitupLink`.
- Produces:
  - `interface SplitupStore { suspend fun expense(groupId: String, id: String): Expense?; suspend fun settlementBySplitupId(groupId: String, splitupId: Long): Settlement?; suspend fun write(groupId: String, expenses: List<Expense>, settlements: List<Settlement>); suspend fun saveLink(groupId: String, link: SplitupLink) }`
    with `FirestoreSplitupStore` writing directly to `groups/{id}/expenses|settlements` (batches of
    400, `.enqueue()`), never through the repositories, so pulls never reach the outbox.
  - `class SplitupPuller(client: SplitupClient, store: SplitupStore)`
  - `suspend fun fetchAll(splitupGroup: Long): List<JSONObject>` — `search_expenses(group, type: all,
    limit: 100)` paged backwards by `to` = oldest date seen, deduped by id, then `get_expense` per
    id. Read-only (also used by the link preview).
  - `suspend fun pull(groupId: String, link: SplitupLink): SplitupLink` — incremental via
    `list_activity(group, limit: 50)` newest first until `activityCursor`; at most 10 pages, else
    full sync. Before mapping an expense, `settlementBySplitupId` decides if it is a known stand-in
    (then update that Settlement). Writes only items whose `updatedAt` differs from the stored one.
    Returns the link with the new cursor and `lastSyncAt`.

- [ ] **Step 1: Failing tests** with a fake client (canned JSON) and in-memory store: first pull
  writes all; second pull with same `updatedAt` writes nothing; edited item rewritten; deleted item
  written with `isDeleted = true`; cursor missing after 10 pages falls back to full sync; payment
  becomes Settlement `splitup-<id>`; stand-in expense id known locally updates that Settlement and
  creates no Expense.
- [ ] **Step 2: Run** — FAIL. **Step 3: Implement.** **Step 4: Run** — PASS.
- [ ] **Step 5: Commit** `feat(splitup): pull Splitup changes into linked groups`

### Task 7: Outbox and push

**Files:**
- Create: `app/src/main/java/com/opensplit/data/splitup/SplitupOutbox.kt`,
  `app/src/main/java/com/opensplit/data/splitup/SplitupPusher.kt`,
  `app/src/main/java/com/opensplit/data/splitup/SyncingRepositories.kt`
- Modify: `di/AppContainer.kt` (wrap `expenseRepository` and `settlementRepository`)
- Test: `app/src/test/java/com/opensplit/data/splitup/SplitupPusherTest.kt`

**Interfaces:**
- Consumes: Tasks 1–3, 6.
- Produces:
  - `data class OutboxEntry(val key: String, val groupId: String, val op: String /* add|edit|delete|restore|pay|undo */, val docId: String, val before: Expense? = null, val attempts: Int = 0)`
  - `class SplitupOutbox(file: File)` — JSON list in `filesDir/splitup_outbox.json`, written
    atomically (temp file + rename); `add`, `all`, `remove(key)`, `bump(key)`.
    `// ponytail: one JSON file, fine for one user's queue; move to Room if it grows.`
  - `class SyncingExpenseRepository(inner: ExpenseRepository, groups: GroupRepository, me: () -> String?, outbox: SplitupOutbox, kick: () -> Unit) : ExpenseRepository by inner`
    and `SyncingSettlementRepository` the same way. Override `addExpense`, `updateExpense`,
    `deleteExpense`, `restoreExpense`, `addSettlement`, `undoSettlement`: call `inner`, then enqueue
    only when the group has `splitup`, `me == group.splitup.linkedBy`, and the doc is not
    `localOnly`. New expenses get `splitup.pending = key` before the inner write.
  - `class SplitupPusher(client, store, outbox, puller)` — `suspend fun drain(): Int` (entries left):
    add → `add_expense` with key, then write the doc as `splitup-<id>` and delete the temporary doc;
    edit → `edit_expense` with `expected_updated_at`; `Conflict` → re-pull that expense, keep the
    user's version in the entry, set `SplitupRef.conflict = true`, leave entry parked (not retried
    until resolved in the review list); delete → `delete_expense(confirm: true)`; restore →
    `restore_expense`; pay → `paymentArgs`; undo → `undo_payment(expense_id)`, or `delete_expense`
    for stand-ins. `Validation` → mark "Not synced" (`pending` kept, entry removed). `Network` →
    keep, `bump`. After a successful drain, `puller.pull`.

- [ ] **Step 1: Failing tests:** add enqueues for linker only (not another member, not an
  unlinked group, not `localOnly`); a re-created pusher (simulated crash) re-sends the same key;
  ack replaces temp doc with `splitup-<id>`; conflict sets `conflict = true` and keeps the user's
  edit; network error keeps the entry; store writes from the puller create no entries; undo of a
  stand-in calls `delete_expense`.
- [ ] **Step 2: Run** — FAIL. **Step 3: Implement.** **Step 4: Run** — PASS.
- [ ] **Step 5: Commit** `feat(splitup): push the creator's changes through an outbox`

### Task 8: Background sync

**Files:**
- Create: `app/src/main/java/com/opensplit/data/work/SplitupSyncWorker.kt`
- Modify: `OpenSplitApp.kt:50-65`, `MainActivity.kt` (enqueue on resume)

**Interfaces:**
- Produces: `SplitupSyncWorker.periodic(context)` (15 min, network required, unique
  `"splitup-sync"`, KEEP), `SplitupSyncWorker.now(context)` (one-time, network required, unique
  `"splitup-sync-now"`, REPLACE). `doWork`: skip if not connected; `pusher.drain()`, then
  `puller.pull` for each group where `splitup.linkedBy == me`; `Result.retry()` on `Network`.

- [ ] **Step 1: Implement**; wire Task 7's `kick` to `SplitupSyncWorker.now`.
- [ ] **Step 2: Build** `./gradlew :app:assembleDebug` — succeeds, no new warnings.
- [ ] **Step 3: Commit** `feat(splitup): background sync worker`

### Task 9: Sync screen, chip, review list, read-only rule

**Files:**
- Create: `app/src/main/java/com/opensplit/ui/screens/SplitupSyncScreen.kt`,
  `app/src/main/java/com/opensplit/ui/viewmodel/SplitupSyncViewModel.kt`
- Modify: `ui/screens/GroupDetailScreen.kt` (settings sheet ~line 1092, header chip),
  `ui/screens/ExpenseDetailScreen.kt` (~line 91, edit/delete gating),
  `ui/navigation/OpenSplitNavGraph.kt`, `ui/viewmodel/ViewModelFactory.kt`, `res/values/strings.xml`
- Test: `app/src/test/java/com/opensplit/ui/SplitupSyncScreenTest.kt`

**Interfaces:**
- Consumes: everything above.
- Screen steps: Not connected ("Connect Splitup") → pick Splitup group (same currency only) →
  match people (dropdown per Splitup member, prefilled by `matchPeople`; unmatched default
  "Add as guest" = `ImportedMember.id("splitup${groupId}", name)`, so existing guest name
  resolution works unchanged) → preview (counts matched / Splitup-only / OpenSplit-only, both
  balances side by side, Link / Cancel; nothing written before Link) → linked (last sync, Sync now,
  Review list, Unlink, Disconnect).
- On Link: write matched locals as `splitup-<id>` with Splitup's values (delete old doc ids),
  write Splitup-only items, mark OpenSplit-only items per the user's choice, save `SplitupLink`.
- Review list: OpenSplit-only expenses and settlements; expenses in the linked group created by
  other members with no `splitup` ref and not `localOnly`; conflicted expenses ("Use Splitup's" /
  "Send mine"). Rows offer "Send to Splitup", "Keep local only" (default), "Delete".
- "Splitup sync" entry and the review list only when `group.createdBy == currentUid`. All members
  see the "Synced with Splitup" chip.
- Expenses with `splitup` set: edit and delete hidden for non-creators, with note "Edit in Splitup".

- [ ] **Step 1: Failing tests:** non-creator sees no "Splitup sync" entry; preview shows the three
  counts from a fake `Reconciliation`; "Keep local only" is each row's default; non-creator sees
  "Edit in Splitup" instead of "Edit expense" on a synced expense.
- [ ] **Step 2: Run** — FAIL. **Step 3: Implement.** **Step 4: Run full suite** — PASS.
- [ ] **Step 5: Commit** `feat(splitup): sync screen and review list`

### Task 10: Live verification

- [ ] **Step 1:** Install a release-signed build on the phone (debug builds fail Google sign-in).
- [ ] **Step 2:** Create OpenSplit group "Sync test"; link to Splitup group 20. Cycle: add in
  OpenSplit → appears in Splitup; edit in Splitup → updates OpenSplit; edit in OpenSplit → updates
  Splitup; concurrent edit → conflict shown; delete both ways; settle and undo both ways;
  airplane-mode add → sent once when back online. Check Splitup has no duplicate.
- [ ] **Step 3:** RK dry run: open the link flow for RK Expenses up to the preview, screenshot the
  counts and the OpenSplit-only list, press Cancel, confirm nothing changed on either side. Report
  to the user. Link RK only after the user says so.
- [ ] **Step 4:** Remind the user to delete Splitup group 20 on the website and revoke the
  personal access token.
