package kz.lexi.data.repository

import kz.lexi.core.common.AppResult

/** Recent successful replies in memory. Failures and empty results are always requested again. */
internal class ReplyCache<K : Any, V : Any>(
    private val now: () -> Long,
    private val limit: Int = 50,
    private val lifetimeMs: Long = 30 * 60_000,
) {
    private class Entry<V>(val value: V, val savedAt: Long)

    private val entries = object : LinkedHashMap<K, Entry<V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Entry<V>>) = size > limit
    }

    suspend fun get(key: K, load: suspend () -> AppResult<V>): AppResult<V> {
        val saved = synchronized(entries) {
            entries[key]?.takeIf { now() - it.savedAt < lifetimeMs } ?: null.also { entries.remove(key) }
        }
        if (saved != null) return AppResult.Success(saved.value)
        return load().also {
            if (it is AppResult.Success) synchronized(entries) { entries[key] = Entry(it.value, now()) }
        }
    }
}
