package com.pratham.cloudstorage

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DebugEventLogger {
    private val _events = MutableStateFlow<List<String>>(emptyList())
    val events: StateFlow<List<String>> = _events.asStateFlow()

    private val dateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun log(event: String) {
        val timestamp = dateFormat.format(Date())
        val formattedEvent = "[$timestamp] $event"
        android.util.Log.d("RelayDebug", formattedEvent)
        _events.update { current ->
            (current + formattedEvent).takeLast(200) // Keep last 200 events
        }
    }

    fun clear() {
        _events.value = emptyList()
    }
}
