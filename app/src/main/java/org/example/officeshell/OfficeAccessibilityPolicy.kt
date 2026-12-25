package org.example.officeshell

/** A single, complete spoken label for a named document action. */
object OfficeAccessibilityPolicy {
    fun actionLabel(action: String, filename: String): String =
        if (filename.isBlank()) action else "$action $filename"
}
