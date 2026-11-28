package com.ayudaendo.app.data.knowledge

import android.content.res.AssetManager
import com.ayudaendo.app.domain.port.KnowledgeRepository
import com.ayudaendo.shared.knowledge.KnowledgeContent
import com.ayudaendo.shared.knowledge.KnowledgeJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The curated content bundled from `shared/contracts/catalog/knowledge/` (see `build.gradle.kts`, no copy is kept in
 * `android/`). Read and strictly decoded once, on first use, off the main thread.
 */
class AssetKnowledgeRepository(private val assets: AssetManager, private val path: String = DEFAULT_PATH) : KnowledgeRepository {
    private val decoded: KnowledgeContent by lazy {
        KnowledgeJson.decode(assets.open(path).use { it.readBytes().decodeToString() })
    }

    override suspend fun content(): KnowledgeContent = withContext(Dispatchers.IO) { decoded }

    companion object {
        const val DEFAULT_PATH = "knowledge/es-ES.json"
    }
}
