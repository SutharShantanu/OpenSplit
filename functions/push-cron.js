#!/usr/bin/env node
// Free push fan-out: polls Firestore for documents created since the last run and
// sends the same FCM data messages as the Cloud Functions triggers in index.js.
// Run by .github/workflows/push-notifications.yml every 5 minutes; no Blaze plan,
// Cloud Functions, or other paid service is involved.
//
// Requires FIREBASE_SERVICE_ACCOUNT = the service-account JSON (one line or raw).
const admin = require("firebase-admin");
const core = require("./push-core");

const PAGE_SIZE = 100;
const STATE_DOC = "system/pushNotifications";

const rawCredentials = process.env.FIREBASE_SERVICE_ACCOUNT;
if (!rawCredentials) {
  console.error(
    "FIREBASE_SERVICE_ACCOUNT is not set. Add the service-account JSON as a repository secret."
  );
  process.exit(1);
}

let credential;
try {
  credential = admin.credential.cert(JSON.parse(rawCredentials));
} catch (e) {
  console.error("FIREBASE_SERVICE_ACCOUNT is not valid service-account JSON:", e.message);
  process.exit(1);
}

admin.initializeApp({ credential });
const db = admin.firestore();
const now = () => admin.firestore.Timestamp.now();

const SOURCES = [
  {
    key: "expenses",
    field: "createdAt",
    query: (since) => db.collectionGroup("expenses")
      .where("createdAt", ">", since)
      .orderBy("createdAt")
      .limit(PAGE_SIZE),
    messages: (doc) => core.expenseMessages(
      db, doc.ref.parent.parent.id, doc.id, doc.data()
    ),
  },
  {
    key: "settlements",
    field: "createdAt",
    query: (since) => db.collectionGroup("settlements")
      .where("createdAt", ">", since)
      .orderBy("createdAt")
      .limit(PAGE_SIZE),
    messages: (doc) => core.settlementMessages(
      db, doc.ref.parent.parent.id, doc.id, doc.data()
    ),
  },
  {
    key: "activity",
    field: "timestamp",
    query: (since) => db.collectionGroup("activity")
      .where("timestamp", ">", since)
      .orderBy("timestamp")
      .limit(PAGE_SIZE),
    messages: (doc) => core.activityMessages(
      db, doc.ref.parent.parent.id, doc.data()
    ),
  },
  {
    key: "invites",
    field: "createdAt",
    query: (since) => db.collection("invites")
      .where("createdAt", ">", since)
      .orderBy("createdAt")
      .limit(PAGE_SIZE),
    messages: (doc) => core.friendInviteMessages(db, doc.data()),
  },
];

async function main() {
  const state = await db.doc(STATE_DOC).get();
  if (!state.exists) {
    // First run: start "now" so historical documents don't produce a notification flood.
    const initial = Object.fromEntries(SOURCES.map((source) => [source.key, now()]));
    await db.doc(STATE_DOC).set({ ...initial, initializedAt: initial.expenses });
    console.log("Initialized push checkpoints; no backlog will be sent.");
    return;
  }

  let failed = false;
  for (const source of SOURCES) {
    const since = state.get(source.key);
    if (!since) {
      await db.doc(STATE_DOC).set({ [source.key]: now() }, { merge: true });
      continue;
    }
    let latest = since;
    try {
      const snapshot = await source.query(since).get();
      for (const doc of snapshot.docs) {
        try {
          const messages = await source.messages(doc);
          for (const message of messages) await core.send(db, message.uids, message.data);
        } catch (e) {
          console.warn(`[${source.key}] ${doc.ref.path}: ${e.message}`);
        }
        const timestamp = doc.get(source.field);
        if (timestamp && timestamp.toMillis() > latest.toMillis()) latest = timestamp;
      }
      if (latest.toMillis() !== since.toMillis()) {
        await db.doc(STATE_DOC).set({ [source.key]: latest }, { merge: true });
      }
      console.log(`[${source.key}] ${snapshot.size} new document(s)`);
    } catch (e) {
      failed = true;
      console.error(`[${source.key}] query failed: ${e.message}`);
    }
  }
  if (failed) process.exitCode = 1;
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
