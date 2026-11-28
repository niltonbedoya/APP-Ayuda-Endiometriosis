package com.ayudaendo.shared.interop

import com.ayudaendo.shared.knowledge.KnowledgeJson
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.fail

/** The Swift facade decodes the real curated file exactly as [KnowledgeJson.decode] does, and a defect is null. */
class SwiftInteropKnowledgeTest {
    private val text: String by lazy {
        val dir = System.getProperty("knowledgeDir") ?: fail("System property 'knowledgeDir' is not set")
        File(dir, "es-ES.json").readText(Charsets.UTF_8)
    }

    @Test
    fun theRealFileDecodesLikeTheStrictDecoder() {
        assertEquals(KnowledgeJson.decode(text), assertNotNull(SwiftInterop.decodeKnowledge(text)))
    }

    @Test
    fun anUnknownKeyInTheRealFileIsNull() {
        assertNull(SwiftInterop.decodeKnowledge(text.replaceFirst("\"locale\"", "\"dose_mg\":1,\"locale\"")))
    }
}
