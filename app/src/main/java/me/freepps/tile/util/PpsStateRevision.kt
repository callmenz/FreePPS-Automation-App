package me.freepps.tile.util

import java.util.concurrent.atomic.AtomicLong

/** Invalidates asynchronous snapshots when a newer broadcast or user action publishes state. */
internal class PpsStateRevision {
    private val value = AtomicLong(0L)

    fun beginRead(): Long = value.get()

    fun publish(): Long = value.incrementAndGet()

    fun isCurrent(readRevision: Long): Boolean = value.get() == readRevision
}
