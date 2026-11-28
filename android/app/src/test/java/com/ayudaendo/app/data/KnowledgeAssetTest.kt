package com.ayudaendo.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.data.knowledge.AssetKnowledgeRepository
import com.ayudaendo.app.domain.knowledge.SearchKnowledgeUseCase
import com.ayudaendo.shared.knowledge.ReviewStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** P7-S1: the app ships `shared/contracts/catalog/knowledge/es-ES.json` itself, decoded strictly by the shared mirror. */
@RunWith(AndroidJUnit4::class)
class KnowledgeAssetTest {
    private val repository = AssetKnowledgeRepository(ApplicationProvider.getApplicationContext<Context>().assets)

    @Test
    fun theBundledContentDecodesWithEverySheetAndArticle() = runTest {
        val content = repository.content()

        assertEquals("es-ES", content.locale)
        assertEquals(8, content.supplements.size)
        assertEquals(6, content.articles.size)
        // P7-S2: nothing is clinically reviewed before Phase 10.
        assertTrue((content.supplements.map { it.review } + content.articles.map { it.review }).all { it.status == ReviewStatus.DRAFT })
    }

    @Test
    fun theContentIsLoadedOnce() = runTest {
        assertSame(repository.content(), repository.content())
    }

    @Test
    fun foldedQueriesFindTheRealContent() = runTest {
        val search = SearchKnowledgeUseCase(repository)

        assertEquals("turmeric_curcumin", search("curcuma").supplements.first().id)
        assertEquals("sleep_and_pain", search("SUENO").articles.first().id)
        assertEquals(14, search("").let { it.articles.size + it.supplements.size })
    }
}
