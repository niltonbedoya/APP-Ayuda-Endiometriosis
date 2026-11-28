package com.ayudaendo.app

import com.ayudaendo.shared.SharedInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class SharedLinkageTest {
    @Test
    fun androidAppSeesSharedDomain() {
        assertEquals("0.1.0", SharedInfo.CONTRACTS_VERSION)
    }
}
