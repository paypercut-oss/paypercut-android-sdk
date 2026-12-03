package com.paypercut.checkout.core.transport

/** Optional ids are sent trimmed, and only when they hold a value; a blank one is treated as absent. */
internal fun String?.nonBlankOrNull(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
