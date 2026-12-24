package org.example.officeshell

/** 'wasm-unsafe-eval' was implemented by Chromium 97; never relax CSP to unsafe-eval. */
object DeckProviderCompatibility {
    private const val MIN_STRICT_WASM_MAJOR = 97
    fun supportsStrictWasm(versionName: String?): Boolean = versionName
        ?.let { Regex("^([0-9]+)(?:\\.|$)").find(it)?.groupValues?.get(1)?.toIntOrNull() }
        ?.let { it >= MIN_STRICT_WASM_MAJOR } ?: false
}
