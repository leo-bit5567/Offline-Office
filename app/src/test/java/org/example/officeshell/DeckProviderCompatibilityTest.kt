package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test

class DeckProviderCompatibilityTest {
    @Test fun oldProviderRejected() { assertFalse(DeckProviderCompatibility.supportsStrictWasm("91.0.4472.114")); assertFalse(DeckProviderCompatibility.supportsStrictWasm("96.0.4664.45")) }
    @Test fun minimumAndNewerAccepted() { assertTrue(DeckProviderCompatibility.supportsStrictWasm("97.0.4692.71")); assertTrue(DeckProviderCompatibility.supportsStrictWasm("145.0.7632.11")); assertTrue(DeckProviderCompatibility.supportsStrictWasm("97")) }
    @Test fun missingMalformedRejected() { for(value in listOf(null,"", "unknown", "0", "abc97", "97bad", "9999999999999")) assertFalse(DeckProviderCompatibility.supportsStrictWasm(value)) }
}
