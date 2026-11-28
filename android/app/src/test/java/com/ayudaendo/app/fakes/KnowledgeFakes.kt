package com.ayudaendo.app.fakes

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ayudaendo.app.data.knowledge.AssetKnowledgeRepository
import com.ayudaendo.shared.knowledge.KnowledgeContent
import kotlinx.coroutines.runBlocking

/** The real bundled content (Robolectric assets), the same file the app ships. */
fun bundledKnowledge(): KnowledgeContent = runBlocking {
    AssetKnowledgeRepository(ApplicationProvider.getApplicationContext<Context>().assets).content()
}
