package com.ayudaendo.app.domain.port

import com.ayudaendo.shared.knowledge.KnowledgeContent

/**
 * The curated supplement sheets and articles (P7-S1), read-only and bundled with the app. It only hands content out:
 * nothing is ever written or sent through it, so a search query cannot leave the search (P7-S5).
 */
interface KnowledgeRepository {
    suspend fun content(): KnowledgeContent
}
