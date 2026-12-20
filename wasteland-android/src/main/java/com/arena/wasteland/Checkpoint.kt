package com.arena.wasteland

import android.content.SharedPreferences

internal class Checkpoint(private val snapshot: SharedPreferences) {
    val exists: Boolean get() = snapshot.contains("passage")

    fun capture(source: SharedPreferences) = copy(source, snapshot)

    fun restore(destination: SharedPreferences): Boolean = exists && copy(snapshot, destination)

    private fun copy(source: SharedPreferences, destination: SharedPreferences): Boolean {
        val editor = destination.edit().clear()
        source.all.forEach { (key, value) ->
            when (value) {
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Boolean -> editor.putBoolean(key, value)
                else -> error("Unsupported save value for $key")
            }
        }
        return editor.commit()
    }
}
