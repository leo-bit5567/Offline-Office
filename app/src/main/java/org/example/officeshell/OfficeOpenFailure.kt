package org.example.officeshell

/** Finite startup outcomes from the bundled editor. Never trust arbitrary JS
 * exception strings or document identifiers as either diagnostics or policy. */
internal enum class OfficeOpenFailure(val reason:String,val fallback:Boolean=false) {
    OPEN_URL("The editor rejected the local document route."),
    OPEN_FETCH("The local WebView could not read the staged document.",true),
    OPEN_STREAM("The local WebView could not receive the document bytes.",true),
    OPEN_LENGTH("The local WebView received an incomplete document.",true),
    OPEN_LIMIT("The document exceeds this device's safe editor limits."),
    OPEN_ZIP("The file is not a supported, complete Office ZIP package."),
    OPEN_PACKAGE("Required Office package parts are missing or invalid."),
    OPEN_UNSAFE("The document contains unsupported or unsafe Office parts."),
    OPEN_ENCODING("The document uses an unsupported XML encoding."),
    OPEN_MOUNT("The document reader could not create an editable view on this device."),
    OPEN_READONLY("The editor could not safely open this document for editing."),
    OPEN_PROTOCOL("The bundled editor did not expose its local open interface."),
    OPEN_TRANSFER("The private document transfer did not complete."),
    OPEN_FAILED("This Office document could not be opened safely.");
    fun message(label:String)= "$label: $reason Your original is unchanged. ($name)"
    companion object {
        fun parse(raw:String):OfficeOpenFailure=entries.firstOrNull{it.name==raw}?:OPEN_FAILED
    }
}
