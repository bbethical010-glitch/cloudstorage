package com.pratham.cloudstorage.ui_v2.components.weather

/**
 * The Weather core element (owner decision 2026-12-14): your cloud's weather is its status. Every state maps to a
 * signal the app really has (REDESIGN_PLAN "Final 2026-12-14"); none is invented.
 */
enum class WeatherState(val title: String, val line: String, val hint: String) {
    Off("Off", "Your cloud is resting", "Tap it to turn it on"),
    Starting("Starting", "Waking up…", "This takes a few seconds"),
    On("On", "Your cloud is on", "Tap it to turn it off"),
    Busy("Moving files", "Moving files", "Your files are on their way"),
    Waiting("Reconnecting", "Getting back online…", "Your files are safe. Nothing to do."),
    Local("Home Wi-Fi only", "Only on your Wi-Fi", "Enablit online is taking a short break"),
    NoFolder("Folder missing", "Can't find your folder", "Plug the USB drive back in"),
    Offline("No internet", "Waiting for internet", "Turn on Wi-Fi or mobile data"),
    Needs("Needs you", "Needs your help", "One quick fix below"),
}
