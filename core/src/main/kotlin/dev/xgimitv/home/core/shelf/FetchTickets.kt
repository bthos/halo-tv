package dev.xgimitv.home.core.shelf

import java.util.concurrent.ConcurrentHashMap

/**
 * Which fetch of a source may still write its result. A fetch takes a ticket when it starts; anything that replaces or
 * drops the source supersedes it, and an older answer is then thrown away. Readable from any thread.
 */
class FetchTickets<K : Any> {
    private val latest = ConcurrentHashMap<K, Int>()

    /** For a background refresh: it joins the current state and replaces nothing. */
    fun current(key: K): Int = latest[key] ?: 0

    /** For a new list, address or switch-off: every earlier ticket is void. */
    fun supersede(key: K): Int = (current(key) + 1).also { latest[key] = it }

    fun isCurrent(key: K, ticket: Int): Boolean = current(key) == ticket
}
