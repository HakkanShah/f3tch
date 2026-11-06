package com.f3tch.core.network

/**
 * The APIs f3tch talks to, with their self-imposed limits.
 *
 * ### Why f3tch rate-limits itself rather than reacting to 429s
 *
 * Google's quotas are **per project**, not per device or per user. A handful
 * of users with 50,000 Drive files would exhaust the project's quota for
 * everyone else if each client simply hammered the API until told to stop. So
 * the limits below are deliberately well under the documented ceilings, and
 * they are enforced client-side before a request is made.
 *
 * [requestsPerSecond] is the sustained rate; [burst] lets a sync pass fire a
 * short run of page requests back to back, which is what makes a delta sync
 * finish quickly without raising the average.
 *
 * [dailyBudget] is the second line of defence: a bug that retries in a loop
 * can stay inside a per-second limit while still burning a million calls a
 * day. The budget makes the worst case bounded rather than merely slow.
 */
enum class ApiHost(
    val host: String,
    val requestsPerSecond: Double,
    val burst: Int,
    val dailyBudget: Int,
) {
    /**
     * Drive's documented limit is far higher, but a metadata sync only needs
     * to page through changes. Two per second finishes a 10,000-file initial
     * index in under a minute of wall time spread across batches.
     */
    GOOGLE_DRIVE(
        host = "www.googleapis.com",
        requestsPerSecond = 2.0,
        burst = 6,
        dailyBudget = 2_000,
    ),

    /**
     * Gmail charges per-request *quota units*, not just requests —
     * `messages.list` is 5 units and `messages.get` is 5, against a 15,000
     * unit/user/minute ceiling. One request per second with a small burst
     * keeps a metadata sync at roughly 300 units/minute, two orders of
     * magnitude inside the limit.
     */
    GMAIL(
        host = "gmail.googleapis.com",
        requestsPerSecond = 1.0,
        burst = 4,
        dailyBudget = 1_500,
    ),

    /** Token exchange and refresh. Low volume, but must never be blocked. */
    GOOGLE_OAUTH(
        host = "oauth2.googleapis.com",
        requestsPerSecond = 1.0,
        burst = 3,
        dailyBudget = 200,
    ),
    ;

    companion object {
        private val byHost = entries.associateBy(ApiHost::host)
        fun forHost(host: String): ApiHost? = byHost[host]
    }
}
