package com.paypercut.checkout.core

/**
 * Marks API meant only for Paypercut's own apps. It is unsupported for integrations and may
 * change or be removed in any release without notice.
 */
@RequiresOptIn(
    message = "Internal Paypercut API: unsupported for integrations and may change without notice.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS, AnnotationTarget.PROPERTY)
annotation class InternalPaypercutApi
