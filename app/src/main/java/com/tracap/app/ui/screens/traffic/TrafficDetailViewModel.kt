package com.tracap.app.ui.screens.traffic

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.core.rules.CookieManager
import com.tracap.data.dao.NoteDao
import com.tracap.data.entity.NoteEntity
import com.tracap.data.export.CodeGenerator
import com.tracap.data.export.CurlExporter
import com.tracap.data.model.CookieEntry
import com.tracap.data.model.TrafficEntry
import com.tracap.data.repository.TrafficRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TrafficDetailViewModel @Inject constructor(
    private val repository: TrafficRepository,
    private val noteDao: NoteDao,
    private val cookieManager: CookieManager,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val entryId: Long = savedStateHandle.get<Long>("id") ?: 0L

    val entry: StateFlow<TrafficEntry?> =
        repository.observeEntry(entryId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val notes: StateFlow<List<NoteEntity>> =
        noteDao.observeForTraffic(entryId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun responseCookies(): List<CookieEntry> = entry.value?.let { cookieManager.fromResponse(it) } ?: emptyList()

    fun asCurl(): String = entry.value?.let { CurlExporter.toCurl(it) } ?: ""

    fun asCode(language: CodeGenerator.Language): String =
        entry.value?.let { CodeGenerator.generate(it, language) } ?: ""

    fun addNote(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch { noteDao.upsert(NoteEntity(trafficId = entryId, text = text)) }
    }
}
