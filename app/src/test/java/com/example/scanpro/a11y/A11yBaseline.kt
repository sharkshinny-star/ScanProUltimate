package com.example.scanpro.a11y

/** Findings that are known and accepted for a screen, each with its reason. Empty means every finding fails. */
internal object A11yBaseline {
    fun allows(screen: String, finding: A11yFinding): Boolean = false
}
