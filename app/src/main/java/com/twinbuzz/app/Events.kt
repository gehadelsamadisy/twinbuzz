package com.twinbuzz.app

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet

/** Tiny in-process event bus: the receiver service tells open screens what happened. */
object Events {
    interface Listener {
        fun onPaired(twin: String) {}
        fun onBuzz() {}
        fun onChanged() {}
    }

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val main = Handler(Looper.getMainLooper())

    fun add(l: Listener) = listeners.add(l)
    fun remove(l: Listener) = listeners.remove(l)

    fun paired(twin: String) = main.post { listeners.forEach { it.onPaired(twin) } }
    fun buzz() = main.post { listeners.forEach { it.onBuzz() } }
    fun changed() = main.post { listeners.forEach { it.onChanged() } }
}
