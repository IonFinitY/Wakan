package com.metrolist.shared.utils

// Wakan: the Sentry project behind these reports belongs to Metrolist, so nothing is ever sent.
// Crashes stay on the device, in the crash log screen.
fun isCrashReportingAvailable(): Boolean = false
