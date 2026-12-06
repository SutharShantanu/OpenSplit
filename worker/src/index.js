// Free push fan-out for OpenSplit on Cloudflare Workers.
// A cron trigger (every minute) reads new Firestore documents over the REST API and
// sends FCM HTTP v1 data messages to the other group members. No Cloud Functions,
// Blaze plan, GitHub Actions or other billable service is involved.
//
// Deploy:  npx wrangler deploy
// Secret:  npx wrangler secret put FIREBASE_SERVICE_ACCOUNT   (service-account JSON)
// Local:   FIRESTORE_EMULATOR_HOST + FIREBASE_PROJECT_ID env vars (skips Google auth
//          and FCM sends; used by the emulator test).

const DATABASE = "(default)";
const STATE_DOC = "system/pushNotifications";
const PAGE_SIZE = 50;
// Workers Free allows 50 subrequests per invocation; keep headroom for a checkpoint write.
const SUBREQUEST_BUDGET = 45;
const FIRESTORE_SCOPE = "https://www.googleapis.com/auth/datastore";
const MESSAGING_SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

class BudgetExceeded extends Error {}

let cachedToken = null;

const SOURCES = [
  { key: "expenses", collectionId: "expenses", allDescendants: true, field: "createdAt", build: expenseMessages },
  { key: "settlements", collectionId: "settlements", allDescendants: true, field: "createdAt", build: settlementMessages },
  { key: "activity", collectionId: "activity", allDescendants: true, field: "timestamp", build: activityMessages },
  { key: "invites", collectionId: "invites", allDescendants: false, field: "createdAt", build: friendInviteMessages },
];

function serviceAccount(env) {
  if (!env.FIREBASE_SERVICE_ACCOUNT) {
    throw new Error("FIREBASE_SERVICE_ACCOUNT secret is missing");
  }
  return JSON.parse(env.FIREBASE_SERVICE_ACCOUNT);
}

function base64url(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function base64urlText(text) {
  return base64url(new TextEncoder().encode(text));
}

function pemBytes(pem) {
  const clean = pem
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const binary = atob(clean);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

async function accessToken(ctx) {
  if (ctx.emulator) return null;
  if (cachedToken && Date.now() < cachedToken.expiresAt - 60_000) return cachedToken.token;

  const sa = serviceAccount(ctx.env);
  const issuedAt = Math.floor(Date.now() / 1000);
  const header = base64urlText(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = base64urlText(JSON.stringify({
    iss: sa.client_email,
    scope: `${FIRESTORE_SCOPE} ${MESSAGING_SCOPE}`,
    aud: sa.token_uri || "https://oauth2.googleapis.com/token",
    iat: issuedAt,
    exp: issuedAt + 3600,
  }));
  const unsigned = `${header}.${claims}`;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemBytes(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(unsigned)
  );
  const assertion = `${unsigned}.${base64url(new Uint8Array(signature))}`;

  spend(ctx);
  const response = await fetch(sa.token_uri || "https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!response.ok) {
    throw new Error(`OAuth token request failed: ${response.status} ${await response.text()}`);
  }
  const body = await response.json();
  cachedToken = {
    token: body.access_token,
    expiresAt: Date.now() + (body.expires_in || 3600) * 1000,
  };
  return cachedToken.token;
}

function createContext(env) {
  const emulator = env.FIRESTORE_EMULATOR_HOST || "";
  const sa = emulator ? null : serviceAccount(env);
  const projectId = env.FIREBASE_PROJECT_ID || sa?.project_id;
  if (!projectId) throw new Error("Set FIREBASE_SERVICE_ACCOUNT (or FIREBASE_PROJECT_ID)");
  return { env, emulator, projectId, left: SUBREQUEST_BUDGET, sent: 0 };
}

function spend(ctx) {
  if (ctx.left <= 0) throw new BudgetExceeded("subrequest budget exhausted");
  ctx.left--;
}

function documentsPath(ctx) {
  return `projects/${ctx.projectId}/databases/${DATABASE}/documents`;
}

function firestoreRoot(ctx) {
  const host = ctx.emulator ? `http://${ctx.emulator}` : "https://firestore.googleapis.com";
  return `${host}/v1/${documentsPath(ctx)}`;
}

async function fsFetch(ctx, url, init = {}) {
  const headers = new Headers(init.headers || {});
  if (!ctx.emulator) {
    headers.set("Authorization", `Bearer ${await accessToken(ctx)}`);
  }
  if (init.body) headers.set("Content-Type", "application/json");
  spend(ctx);
  return fetch(url, { ...init, headers });
}

function normalizeTimestamp(value) {
  return value.replace(/(\.\d{3})\d+/, "$1");
}

function parseValue(value) {
  if (value === null || value === undefined) return null;
  if (value.stringValue !== undefined) return value.stringValue;
  if (value.integerValue !== undefined) return Number(value.integerValue);
  if (value.doubleValue !== undefined) return value.doubleValue;
  if (value.booleanValue !== undefined) return value.booleanValue;
  if (value.timestampValue !== undefined) return new Date(normalizeTimestamp(value.timestampValue));
  if (value.nullValue !== undefined) return null;
  if (value.arrayValue) return (value.arrayValue.values || []).map(parseValue);
  if (value.mapValue) return parseFields(value.mapValue.fields || {});
  return null;
}

function parseFields(fields = {}) {
  const out = {};
  for (const [key, value] of Object.entries(fields)) out[key] = parseValue(value);
  return out;
}

function documentInfo(name) {
  const parts = name.split("/");
  return parts.slice(parts.indexOf("documents") + 1);
}

async function getDoc(ctx, path) {
  const response = await fsFetch(ctx, `${firestoreRoot(ctx)}/${path}`, { method: "GET" });
  if (response.status === 404) return null;
  if (!response.ok) {
    throw new Error(`GET ${path}: ${response.status} ${(await response.text()).slice(0, 200)}`);
  }
  return parseFields((await response.json()).fields || {});
}

async function batchGet(ctx, paths) {
  const unique = [...new Set(paths)];
  const result = new Map();
  if (!unique.length) return result;
  const documents = unique.map((path) => `${documentsPath(ctx)}/${path}`);
  const response = await fsFetch(ctx, `${firestoreRoot(ctx)}:batchGet`, {
    method: "POST",
    body: JSON.stringify({ documents }),
  });
  if (!response.ok) {
    throw new Error(`batchGet: ${response.status} ${(await response.text()).slice(0, 200)}`);
  }
  for (const row of await response.json()) {
    if (!row.found) continue;
    result.set(documentInfo(row.found.name).join("/"), parseFields(row.found.fields || {}));
  }
  return result;
}

async function querySource(ctx, source, since) {
  const body = {
    structuredQuery: {
      from: [source.allDescendants
        ? { collectionId: source.collectionId, allDescendants: true }
        : { collectionId: source.collectionId }],
      where: {
        fieldFilter: {
          field: { fieldPath: source.field },
          op: "GREATER_THAN",
          value: { timestampValue: since.toISOString() },
        },
      },
      orderBy: [{ field: { fieldPath: source.field }, direction: "ASCENDING" }],
      limit: PAGE_SIZE,
    },
  };
  const response = await fsFetch(ctx, `${firestoreRoot(ctx)}:runQuery`, {
    method: "POST",
    body: JSON.stringify(body),
  });
  if (!response.ok) {
    throw new Error(`query: ${response.status} ${(await response.text()).slice(0, 200)}`);
  }
  const rows = await response.json();
  return rows
    .filter((row) => row.document)
    .map((row) => ({
      path: documentInfo(row.document.name),
      data: parseFields(row.document.fields || {}),
    }));
}

async function findUserByEmail(ctx, email) {
  const body = {
    structuredQuery: {
      from: [{ collectionId: "users" }],
      where: {
        fieldFilter: {
          field: { fieldPath: "email" },
          op: "EQUAL",
          value: { stringValue: email },
        },
      },
      limit: 1,
    },
  };
  const response = await fsFetch(ctx, `${firestoreRoot(ctx)}:runQuery`, {
    method: "POST",
    body: JSON.stringify(body),
  });
  if (!response.ok) {
    throw new Error(`user lookup: ${response.status} ${(await response.text()).slice(0, 200)}`);
  }
  const row = (await response.json()).find((item) => item.document);
  if (!row) return null;
  return { path: documentInfo(row.document.name), data: parseFields(row.document.fields || {}) };
}

async function saveState(ctx, key, iso) {
  const response = await fsFetch(
    ctx,
    `${firestoreRoot(ctx)}/${STATE_DOC}?updateMask.fieldPaths=${encodeURIComponent(key)}`,
    { method: "PATCH", body: JSON.stringify({ fields: { [key]: { timestampValue: iso } } }) }
  );
  if (!response.ok) {
    throw new Error(`state write: ${response.status} ${(await response.text()).slice(0, 200)}`);
  }
}

async function initializeState(ctx) {
  const now = new Date().toISOString();
  const fields = {
    expenses: { timestampValue: now },
    settlements: { timestampValue: now },
    activity: { timestampValue: now },
    invites: { timestampValue: now },
    initializedAt: { timestampValue: now },
  };
  const mask = Object.keys(fields)
    .map((key) => `updateMask.fieldPaths=${encodeURIComponent(key)}`)
    .join("&");
  const response = await fsFetch(ctx, `${firestoreRoot(ctx)}/${STATE_DOC}?${mask}`, {
    method: "PATCH",
    body: JSON.stringify({ fields }),
  });
  if (!response.ok) {
    throw new Error(`state init: ${response.status} ${(await response.text()).slice(0, 200)}`);
  }
}

/** Returns the parsed state, or null after initializing it on the first run. */
async function loadState(ctx) {
  const state = await getDoc(ctx, STATE_DOC);
  if (state) return state;
  await initializeState(ctx);
  return null;
}

async function group(ctx, groupId) {
  return getDoc(ctx, `groups/${groupId}`);
}

async function users(ctx, uids) {
  const unique = [...new Set((uids || []).filter(Boolean))];
  const found = await batchGet(ctx, unique.map((uid) => `users/${uid}`));
  const result = {};
  for (const uid of unique) result[uid] = found.get(`users/${uid}`) || null;
  return result;
}

function targets(people, uids) {
  return uids
    .filter((uid) => uid && people[uid]?.fcmToken)
    .map((uid) => ({ uid, token: people[uid].fcmToken }));
}

/** One message to every group member except the person who added the expense. */
async function expenseMessages(ctx, doc) {
  const expense = doc.data;
  if (!expense || expense.isDeleted) return [];
  const groupId = doc.path[1];
  const g = await group(ctx, groupId);
  if (!g) return [];
  const memberIds = (g.memberIds || []).filter(Boolean);
  const people = await users(ctx, memberIds);
  const actor = people[expense.createdBy]?.displayName || "Someone";
  const isDirect = !!g.isDirect;
  const groupName = isDirect ? "" : g.name || "";
  return [{
    targets: targets(people, memberIds.filter((uid) => uid !== expense.createdBy)),
    data: {
      type: "expense_added",
      title: isDirect
        ? `${actor} added an expense with you`
        : `${actor} added "${expense.description}"`,
      body: `${expense.amount} ${expense.currency} in ${isDirect ? "a direct expense" : groupName}`,
      groupId,
      groupName,
      expenseId: doc.path[3],
    },
  }];
}

/**
 * The other party is notified: the payee when the payer recorded it, the payer when the
 * payee recorded it, and otherwise the payee.
 */
async function settlementMessages(ctx, doc) {
  const settlement = doc.data;
  if (!settlement || !settlement.fromUid || !settlement.toUid || settlement.fromUid === settlement.toUid) {
    return [];
  }
  const groupId = doc.path[1];
  const g = await group(ctx, groupId);
  const groupName = g?.isDirect ? "" : g?.name || "";
  const people = await users(ctx, [settlement.fromUid, settlement.toUid, settlement.createdBy]);
  const from = people[settlement.fromUid]?.displayName || "Someone";
  const to = people[settlement.toUid]?.displayName || "Someone";
  const actor = settlement.createdBy || "";
  const recipients = actor === settlement.fromUid
    ? [settlement.toUid]
    : actor === settlement.toUid
      ? [settlement.fromUid]
      : [settlement.toUid];

  return recipients.map((uid) => {
    const recipientIsPayee = uid === settlement.toUid;
    return {
      targets: targets(people, [uid]),
      data: {
        type: "payment",
        title: recipientIsPayee ? `${from} paid you` : `${to} recorded your payment`,
        body: recipientIsPayee
          ? `${settlement.amount} ${settlement.currency} recorded as ${settlement.method || "a payment"}`
          : `${settlement.amount} ${settlement.currency} paid to ${to} recorded as ${settlement.method || "a payment"}`,
        groupId,
        groupName,
        settlementId: doc.path[3],
      },
    };
  });
}

/** Membership changes and expense edits/deletes; additions and payments have their own sources. */
async function activityMessages(ctx, doc) {
  const activity = doc.data;
  if (!activity) return [];
  const memberEvents = { MEMBER_ADDED: "member_joined", MEMBER_REMOVED: "member_joined" };
  const type = memberEvents[activity.type]
    || (activity.type === "EXPENSE_EDITED" || activity.type === "EXPENSE_DELETED" ? "expense_edited" : null);
  if (!type) return [];
  const groupId = doc.path[1];
  const g = await group(ctx, groupId);
  const memberIds = (g?.memberIds || []).filter(Boolean);
  const people = await users(ctx, [...memberIds, activity.actorUid]);
  const actor = people[activity.actorUid]?.displayName || "Someone";
  return [{
    targets: targets(people, memberIds.filter((uid) => uid !== activity.actorUid)),
    data: {
      type,
      title: g?.name || "OpenSplit",
      body: `${actor} ${activity.message}`,
      groupId,
      groupName: g?.name || "",
      expenseId: activity.relatedExpenseId || "",
    },
  }];
}

/** Notify the invitee when a friend invite is sent to an email that already has an account. */
async function friendInviteMessages(ctx, doc) {
  const invite = doc.data;
  if (!invite || !invite.email) return [];
  const user = await findUserByEmail(ctx, invite.email);
  if (!user) return [];
  const uid = user.path[1];
  return [{
    targets: targets({ [uid]: user.data }, [uid]),
    data: {
      type: "friend_request",
      title: `${invite.inviterName || "Someone"} wants to split expenses with you`,
      body: "Open People to accept or ignore.",
    },
  }];
}

async function sendFcm(ctx, token, data) {
  if (ctx.emulator) return { ok: true };
  const auth = await accessToken(ctx);
  const payload = {
    message: {
      token,
      data: Object.fromEntries(Object.entries(data).map(([key, value]) => [key, String(value ?? "")])),
      android: { priority: "high" },
    },
  };
  spend(ctx);
  const response = await fetch(
    `https://fcm.googleapis.com/v1/projects/${ctx.projectId}/messages:send`,
    {
      method: "POST",
      headers: { Authorization: `Bearer ${auth}`, "Content-Type": "application/json" },
      body: JSON.stringify(payload),
    }
  );
  if (response.ok) return { ok: true };
  const text = await response.text();
  if (response.status === 404 || /registration token/i.test(text) || /UNREGISTERED/.test(text)) {
    return { ok: false, stale: true };
  }
  console.warn(`FCM send failed (${response.status}): ${text.slice(0, 200)}`);
  return { ok: false };
}

async function deleteToken(ctx, uid) {
  const response = await fsFetch(
    ctx,
    `${firestoreRoot(ctx)}/users/${uid}?updateMask.fieldPaths=fcmToken`,
    { method: "PATCH", body: JSON.stringify({ fields: {} }) }
  );
  if (!response.ok) {
    console.warn(`Could not clear stale fcmToken for ${uid}: ${response.status}`);
  }
}

async function deliver(ctx, message) {
  if (!message || !message.targets.length) return;
  if (!ctx.emulator) await accessToken(ctx);
  // Keep one subrequest for the checkpoint write, and never send a partial batch.
  if (ctx.left < message.targets.length + 1) {
    throw new BudgetExceeded("not enough subrequests for this notification");
  }
  const stale = [];
  for (const target of message.targets) {
    const result = await sendFcm(ctx, target.token, message.data);
    if (result.ok) ctx.sent++;
    else if (result.stale) stale.push(target.uid);
  }
  for (const uid of stale) {
    if (ctx.left < 1) break;
    await deleteToken(ctx, uid);
  }
}

async function run(env) {
  const ctx = createContext(env);
  const state = await loadState(ctx);
  if (!state) {
    console.log("Initialized push checkpoints; no backlog will be sent.");
    return { initialized: true };
  }

  const summary = {};
  for (const source of SOURCES) {
    const since = state[source.key];
    if (!(since instanceof Date) || !Number.isFinite(since.getTime())) {
      await saveState(ctx, source.key, new Date().toISOString());
      continue;
    }

    let latest = since.getTime();
    let count = 0;
    let rows;
    try {
      rows = await querySource(ctx, source, since);
    } catch (e) {
      if (e instanceof BudgetExceeded) {
        console.log(`${source.key}: subrequest budget reached; continuing next minute`);
        break;
      }
      console.error(`${source.key}: query failed: ${e.message}`);
      continue;
    }

    let exhausted = false;
    for (const doc of rows) {
      if (ctx.left < 3) {
        exhausted = true;
        break;
      }
      try {
        const messages = await source.build(ctx, doc);
        for (const message of messages) await deliver(ctx, message);
      } catch (e) {
        if (e instanceof BudgetExceeded) {
          // Do not advance past this document: retry it next minute (extra sends are
          // better than dropping the notification).
          exhausted = true;
          break;
        }
        console.warn(`[${source.key}] ${doc.path.join("/")}: ${e.message}`);
      }
      const timestamp = doc.data[source.field];
      const millis = timestamp instanceof Date ? timestamp.getTime() : NaN;
      if (Number.isFinite(millis) && millis > latest) latest = millis;
      count++;
    }
    if (exhausted) {
      console.log(`${source.key}: subrequest budget reached; continuing next minute`);
    }

    if (latest > since.getTime()) {
      try {
        await saveState(ctx, source.key, new Date(latest).toISOString());
      } catch (e) {
        console.error(`${source.key}: checkpoint write failed: ${e.message}`);
      }
    }
    summary[source.key] = count;
    console.log(`[${source.key}] ${count} new document(s)`);
  }
  summary.sent = ctx.sent;
  return summary;
}

export default {
  async scheduled(controller, env, ctx) {
    await run(env);
  },

  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "GET") {
      return new Response("OpenSplit push worker is running.\n");
    }
    if (request.method === "POST" && url.pathname === "/run") {
      const expected = env.MANUAL_RUN_SECRET;
      const provided = (request.headers.get("Authorization") || "").replace(/^Bearer\s+/i, "");
      if (!expected || provided !== expected) {
        return new Response("Unauthorized\n", { status: 401 });
      }
      try {
        const summary = await run(env);
        return Response.json(summary);
      } catch (e) {
        return Response.json({ error: e.message }, { status: 500 });
      }
    }
    return new Response("Not found\n", { status: 404 });
  },
};

export { run };
