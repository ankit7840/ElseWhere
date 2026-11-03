package com.example.elsewhere.data.ble

/**
 * Who is still within Bluetooth range in a chat, judged by whether a connection is up.
 *
 * Links drop for a second or two all the time (a reconnect, a crowd moving between phones), so
 * someone only counts as out of range once every connection has been down for [graceMillis].
 * Callers ask [expire] after that delay; it reports the change once. Synchronized because GATT
 * callbacks arrive on Binder threads.
 */
internal class PresenceTracker(private val graceMillis: Long) {

    enum class Change { WentAway, CameBack }

    private class Entry(var connections: Int, var since: Long, var away: Boolean)

    private val entries = mutableMapOf<String, Entry>()

    /** A connection for [key] came up. Returns [Change.CameBack] if they had been reported away. */
    @Synchronized
    fun connected(key: String, nowMillis: Long): Change? {
        val entry = entries.getOrPut(key) { Entry(0, nowMillis, false) }
        entry.connections++
        val cameBack = entry.away
        entry.away = false
        entry.since = nowMillis
        return if (cameBack) Change.CameBack else null
    }

    /** A connection for [key] dropped. Once none are left, the grace period starts. */
    @Synchronized
    fun disconnected(key: String, nowMillis: Long) {
        val entry = entries[key] ?: return
        entry.connections = (entry.connections - 1).coerceAtLeast(0)
        if (entry.connections == 0) entry.since = nowMillis
    }

    /** Call [graceMillis] after a drop. Returns [Change.WentAway] once, if they are still gone. */
    @Synchronized
    fun expire(key: String, nowMillis: Long): Change? {
        val entry = entries[key] ?: return null
        if (entry.connections > 0 || entry.away || nowMillis - entry.since < graceMillis) return null
        entry.away = true
        return Change.WentAway
    }

    /** When [key] went out of range, or null while in range (or never seen). */
    @Synchronized
    fun awaySince(key: String): Long? = entries[key]?.takeIf { it.away }?.since

    @Synchronized
    fun forget(key: String) {
        entries.remove(key)
    }

    @Synchronized
    fun clear() = entries.clear()
}
