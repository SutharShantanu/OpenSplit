package com.opensplit.domain.model

import com.google.firebase.Timestamp

/** Splitup identity of a synced expense or settlement. */
data class SplitupRef(
    val id: Long = 0,
    /** Splitup `updatedAt`; a pull rewrites the doc only when this changes. */
    val updatedAt: String = "",
    /** Original OpenSplit category, so a round-trip through Splitup's 10 categories is not lossy. */
    val category: String? = null,
    /** "standin": a payment between two other members, stored in Splitup as an expense. */
    val kind: String? = null,
    /** The creator chose to keep this item in OpenSplit only; never pushed. */
    val localOnly: Boolean = false,
    /** Idempotency key while a push is not yet acknowledged; also kept when a push was rejected. */
    val pending: String? = null,
    /** Edit refused because Splitup changed meanwhile; waits in the review list. */
    val conflict: Boolean = false,
    /** Why Splitup rejected the last push ("Not synced"); null when fine. */
    val error: String? = null
)

/** Link from an OpenSplit group to a Splitup group. Only [linkedBy] syncs it. */
data class SplitupLink(
    val groupId: Long = 0,
    val linkedBy: String = "",
    /** Newest Splitup activity id already pulled. */
    val activityCursor: String? = null,
    val lastSyncAt: Timestamp? = null,
    /** Splitup person id -> OpenSplit uid (real or guest). */
    val people: Map<String, String> = emptyMap()
)
