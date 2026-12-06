// Push fan-out logic for the optional Cloud Functions triggers in index.js
// (requires the Blaze plan). The free default is the Cloudflare Worker in
// worker/src/index.js, which implements the same messages over the Firestore REST API.
// Each message is an FCM *data* message so the app decides (per user settings)
// whether to show it.
const admin = require("firebase-admin");

const MULTICAST_LIMIT = 500;

async function send(db, uids, data) {
  const uniqueUids = [...new Set((uids || []).filter(Boolean))];
  if (!uniqueUids.length) return;

  const docs = await Promise.all(uniqueUids.map((uid) => db.collection("users").doc(uid).get()));
  const recipients = docs
    .map((doc, i) => ({ uid: uniqueUids[i], token: doc.get("fcmToken") }))
    .filter((r) => r.token);
  if (!recipients.length) return;

  const staleUids = [];
  for (let i = 0; i < recipients.length; i += MULTICAST_LIMIT) {
    const batch = recipients.slice(i, i + MULTICAST_LIMIT);
    const result = await admin.messaging().sendEachForMulticast({
      tokens: batch.map((r) => r.token),
      data,
      android: { priority: "high" },
    });
    result.responses.forEach((response, j) => {
      if (response.success) return;
      const code = response.error?.code;
      if (code === "messaging/registration-token-not-registered" || code === "messaging/invalid-registration-token") {
        staleUids.push(batch[j].uid);
      } else {
        console.warn(`Push failed for ${batch[j].uid}: ${response.error?.message}`);
      }
    });
  }

  await Promise.all(staleUids.map((uid) =>
    db.collection("users").doc(uid).set(
      { fcmToken: admin.firestore.FieldValue.delete() },
      { merge: true }
    )
  ));
}

async function group(db, groupId) {
  const snap = await db.collection("groups").doc(groupId).get();
  return snap.exists ? snap : null;
}

async function groupMembers(db, groupId, exceptUid) {
  const g = await group(db, groupId);
  return (g?.get("memberIds") || []).filter((u) => u && u !== exceptUid);
}

async function nameOf(db, uid) {
  if (!uid) return "Someone";
  const u = await db.collection("users").doc(uid).get();
  return u.get("displayName") || "Someone";
}

/** One message to every group member except the person who added the expense. */
async function expenseMessages(db, groupId, expenseId, e) {
  if (!e || e.isDeleted) return [];
  const g = await group(db, groupId);
  if (!g) return [];
  const actor = await nameOf(db, e.createdBy);
  const isDirect = !!g.get("isDirect");
  const groupName = isDirect ? "" : g.get("name") || "";
  return [{
    uids: await groupMembers(db, groupId, e.createdBy),
    data: {
      type: "expense_added",
      title: isDirect ? `${actor} added an expense with you` : `${actor} added "${e.description}"`,
      body: `${e.amount} ${e.currency} in ${isDirect ? "a direct expense" : groupName}`,
      groupId,
      groupName,
      expenseId,
    },
  }];
}

/**
 * The other party is notified: the payee when the payer recorded it, the payer when the
 * payee recorded it, and otherwise the payee.
 */
async function settlementMessages(db, groupId, settlementId, s) {
  if (!s || !s.fromUid || !s.toUid || s.fromUid === s.toUid) return [];
  const from = await nameOf(db, s.fromUid);
  const to = await nameOf(db, s.toUid);
  const g = await group(db, groupId);
  const groupName = g?.get("isDirect") ? "" : g?.get("name") || "";

  const actor = s.createdBy || "";
  const recipients = actor === s.fromUid
    ? [s.toUid]
    : actor === s.toUid
      ? [s.fromUid]
      : [s.toUid];

  return recipients.map((uid) => {
    const recipientIsPayee = uid === s.toUid;
    return {
      uids: [uid],
      data: {
        type: "payment",
        title: recipientIsPayee ? `${from} paid you` : `${to} recorded your payment`,
        body: recipientIsPayee
          ? `${s.amount} ${s.currency} recorded as ${s.method || "a payment"}`
          : `${s.amount} ${s.currency} paid to ${to} recorded as ${s.method || "a payment"}`,
        groupId,
        groupName,
        settlementId,
      },
    };
  });
}

/** Membership changes and expense edits/deletes; additions and payments have their own messages. */
async function activityMessages(db, groupId, a) {
  if (!a) return [];
  const memberEvents = { MEMBER_ADDED: "member_joined", MEMBER_REMOVED: "member_joined" };
  const type = memberEvents[a.type] || (a.type === "EXPENSE_EDITED" || a.type === "EXPENSE_DELETED" ? "expense_edited" : null);
  if (!type) return [];
  const g = await group(db, groupId);
  const actor = await nameOf(db, a.actorUid);
  return [{
    uids: await groupMembers(db, groupId, a.actorUid),
    data: {
      type,
      title: g?.get("name") || "OpenSplit",
      body: `${actor} ${a.message}`,
      groupId,
      groupName: g?.get("name") || "",
      expenseId: a.relatedExpenseId || "",
    },
  }];
}

/** Notify the invitee when a friend invite is sent to an email that already has an account. */
async function friendInviteMessages(db, inv) {
  if (!inv || !inv.email) return [];
  const users = await db.collection("users").where("email", "==", inv.email).limit(1).get();
  if (users.empty) return [];
  return [{
    uids: [users.docs[0].id],
    data: {
      type: "friend_request",
      title: `${inv.inviterName || "Someone"} wants to split expenses with you`,
      body: "Open People to accept or ignore.",
    },
  }];
}

module.exports = {
  send,
  groupMembers,
  nameOf,
  expenseMessages,
  settlementMessages,
  activityMessages,
  friendInviteMessages,
};
