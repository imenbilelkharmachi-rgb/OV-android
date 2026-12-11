package com.ovigest.feature.reports

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.designsystem.interop.ShareTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Aperçu PDF 100 % hors ligne via android.graphics.pdf.PdfRenderer (framework).
 * Rendu à la demande page par page (largeur écran, zoom ×2), cache mémoire borné
 * (24 Mo) ; PdfRenderer n'étant pas thread-safe, un Mutex sérialise les rendus.
 * Le fichier reste dans le stockage privé ; le partage réutilise ReportExporter.
 */
@HiltViewModel
class ReportPreviewViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val exporter: ReportExporter,
    private val store: ReportStore,
    private val clock: AppClock,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    data class PreviewState(
        val loading: Boolean = true,
        val title: String = "",
        val pageCount: Int = 0,
        val errorKey: String? = null,
        val exported: ExportedReport? = null,
    )

    private val fileName: String = savedStateHandle.toRoute<ReportPreviewRoute>().fileName
    private val mutex = Mutex()
    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val _state = MutableStateFlow(PreviewState())
    val state: StateFlow<PreviewState> = _state

    init {
        viewModelScope.launch {
            val file = exporter.fileOf(fileName)
            if (file == null) {
                _state.update { it.copy(loading = false, errorKey = "error_not_found") }
                return@launch
            }
            val opened = withContext(Dispatchers.IO) {
                runCatching {
                    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val r = PdfRenderer(pfd)
                    descriptor = pfd
                    renderer = r
                    r.pageCount
                }.getOrNull()
            }
            if (opened == null) {
                _state.update { it.copy(loading = false, errorKey = "error_preview_failed") }
                return@launch
            }
            val entry = store.find(fileName)
            val exported = exporter.historyShare(fileName).getOrNull()
            _state.update {
                it.copy(loading = false, title = entry?.title ?: fileName, pageCount = opened, exported = exported)
            }
        }
    }

    /** Rend (ou relit du cache) la page [index] à la largeur [widthPx]. Null si indisponible. */
    suspend fun renderPage(index: Int, widthPx: Int): Bitmap? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val key = "$index@$widthPx"
            cache.get(key)?.let { return@withContext it }
            val r = renderer ?: return@withContext null
            if (index !in 0 until r.pageCount || widthPx <= 0) return@withContext null
            runCatching {
                r.openPage(index).use { page ->
                    val height = (widthPx.toLong() * page.height / page.width).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    cache.put(key, bitmap)
                    bitmap
                }
            }.getOrNull()
        }
    }

    fun shareIntent(): Intent? = _state.value.exported?.let { exporter.shareIntent(it) }

    /** Partage ciblé depuis l'aperçu ; journalisé si l'intent a été lancé. */
    fun shareTo(target: ShareTarget): Boolean {
        val exported = _state.value.exported ?: return false
        val ok = exporter.shareTo(exported, target)
        if (ok) viewModelScope.launch { store.recordShare(fileName, clock.now().toEpochMilli()) }
        return ok
    }

    fun recordChooserShare() {
        viewModelScope.launch { store.recordShare(fileName, clock.now().toEpochMilli()) }
    }

    override fun onCleared() {
        cache.evictAll()
        runCatching { renderer?.close() }
        runCatching { descriptor?.close() }
        super.onCleared()
    }
}