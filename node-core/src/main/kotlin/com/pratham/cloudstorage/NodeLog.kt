package com.pratham.cloudstorage

/** System log output. The phone sends it to logcat; without a [sink] it is dropped. Never log secrets or node IDs. */
object NodeLog {
    enum class Level { DEBUG, INFO, WARN, ERROR }

    fun interface Sink {
        fun log(level: Level, tag: String, message: String, error: Throwable?)
    }

    @Volatile var sink: Sink? = null

    fun d(tag: String, message: String) { sink?.log(Level.DEBUG, tag, message, null) }
    fun i(tag: String, message: String) { sink?.log(Level.INFO, tag, message, null) }
    fun w(tag: String, message: String, error: Throwable? = null) { sink?.log(Level.WARN, tag, message, error) }
    fun e(tag: String, message: String, error: Throwable? = null) { sink?.log(Level.ERROR, tag, message, error) }
}
