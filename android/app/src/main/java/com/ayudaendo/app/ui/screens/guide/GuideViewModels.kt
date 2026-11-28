package com.ayudaendo.app.ui.screens.guide

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.knowledge.FindKnowledgeItemUseCase
import com.ayudaendo.app.domain.knowledge.KnowledgeSearchResult
import com.ayudaendo.app.domain.knowledge.SearchKnowledgeUseCase
import com.ayudaendo.app.domain.knowledge.profileNotes
import com.ayudaendo.app.domain.safety.ObserveProfileDisclaimersUseCase
import com.ayudaendo.shared.knowledge.KnowledgeArticle
import com.ayudaendo.shared.knowledge.KnowledgeSupplement
import com.ayudaendo.shared.model.Disclaimer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

/** [result] is null while the content loads or when it could not be read ([failed]). */
data class GuideUiState(
    val loading: Boolean = true,
    val query: String = "",
    val result: KnowledgeSearchResult? = null,
    val failed: Boolean = false,
)

interface GuideActions {
    fun onQueryChange(query: String)

    fun openSheet(id: String)

    fun openArticle(id: String)

    fun back()
}

object NoGuideActions : GuideActions {
    override fun onQueryChange(query: String) = Unit

    override fun openSheet(id: String) = Unit

    override fun openArticle(id: String) = Unit

    override fun back() = Unit
}

/**
 * The guide list. P7-S5: the query lives only in this view model's memory, never in saved state, storage, logs or a
 * request; it is gone when the screen closes.
 */
class GuideViewModel(private val search: SearchKnowledgeUseCase) : ViewModel() {
    private val _query = MutableStateFlow("")

    /** Echoed straight to the search field, so typing never waits for the search. */
    val query: StateFlow<String> = _query

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<GuideUiState> = _query
        .mapLatest { query ->
            val result = searchOrNull(query)
            GuideUiState(loading = false, query = query, result = result, failed = result == null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), GuideUiState())

    fun onQueryChange(query: String) {
        _query.value = query
    }

    private suspend fun searchOrNull(query: String): KnowledgeSearchResult? = try {
        search(query)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Unreadable bundled content: a calm message, never a crash. Not logged.
        null
    }
}

/** A sheet detail. [profileNotes] are the SAF-5 topics both the profile and the sheet have, shown first. */
data class GuideSheetUiState(
    val loading: Boolean = true,
    val sheet: KnowledgeSupplement? = null,
    val profileNotes: List<Disclaimer> = emptyList(),
)

class GuideSheetViewModel(
    find: FindKnowledgeItemUseCase,
    observeDisclaimers: ObserveProfileDisclaimersUseCase,
    id: String,
) : ViewModel() {
    val state: StateFlow<GuideSheetUiState> = combine(
        flow { emit(findOrNull { find.sheet(id) }) },
        // A failed profile read counts as an empty profile, the same rule as every other screen.
        observeDisclaimers().catch { emit(emptyList()) },
    ) { sheet, disclaimers ->
        GuideSheetUiState(loading = false, sheet = sheet, profileNotes = sheet?.profileNotes(disclaimers).orEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), GuideSheetUiState())
}

data class GuideArticleUiState(val loading: Boolean = true, val article: KnowledgeArticle? = null)

class GuideArticleViewModel(find: FindKnowledgeItemUseCase, id: String) : ViewModel() {
    val state: StateFlow<GuideArticleUiState> = flow { emit(GuideArticleUiState(loading = false, article = findOrNull { find.article(id) })) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), GuideArticleUiState())
}

private suspend fun <T> findOrNull(block: suspend () -> T?): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

private const val STOP_TIMEOUT_MS = 5_000L
