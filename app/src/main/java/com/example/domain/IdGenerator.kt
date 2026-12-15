package com.example.domain

import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe, strictly monotonic, collision-free 64-bit positive Long identifier generator.
 *
 * Replaces raw `System.currentTimeMillis()` primary keys so rapid saves, imports, recurring
 * generations, split transactions, and bulk vault restores can never produce duplicate IDs
 * within the same millisecond while remaining 100% compatible with existing Room `Long` keys.
 */
object IdGenerator {
    private val lastId = AtomicLong(System.currentTimeMillis())

    /**
     * Generates a strictly increasing positive Long ID guaranteed never to collide even across
     * concurrent threads or tight loops within the same millisecond.
     */
    fun nextId(): Long {
        while (true) {
            val prev = lastId.get()
            val now = System.currentTimeMillis()
            val candidate = if (now > prev) now else prev + 1L
            if (lastId.compareAndSet(prev, candidate)) {
                return candidate
            }
        }
    }

    /**
     * Advances the internal watermark after importing/restoring existing records so newly created
     * IDs never collide with restored historical IDs.
     */
    fun ensureAtLeast(existingId: Long) {
        if (existingId <= 0L) return
        while (true) {
            val prev = lastId.get()
            if (existingId <= prev) return
            if (lastId.compareAndSet(prev, existingId)) return
        }
    }
}
