package com.ayudaendo.shared

import kotlin.test.Test
import kotlin.test.assertTrue

class SharedInfoTest {
    @Test
    fun contractsVersionIsSemver() {
        assertTrue(Regex("""\d+\.\d+\.\d+""").matches(SharedInfo.CONTRACTS_VERSION))
    }
}
