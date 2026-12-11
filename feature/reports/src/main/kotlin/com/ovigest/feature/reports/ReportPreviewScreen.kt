package com.ovigest.feature.reports

import android.content.ActivityNotFoundException
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ovigest.core.designsystem.component.ErrorText
import com.ovigest.core.designsystem.interop.ShareTarget

/**
 * Lecteur PDF intégré (hors ligne) : pages rendues à la demande, zoom ×2 avec
 * défilement horizontal, partage direct (sélecteur, WhatsApp, Gmail) depuis l'aperçu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportPreviewScreen(
    onBack: () -> Unit,
    viewModel: ReportPreviewViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var zoomed by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        state.title.ifBlank { stringResource(R.string.reports_preview_title) },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.reports_preview_back))
                    }
                },
                actions = {
                    IconButton(onClick = { zoomed = !zoomed }) {
                        Icon(
                            if (zoomed) Icons.Filled.ZoomOut else Icons.Filled.ZoomIn,
                            contentDescription = stringResource(if (zoomed) R.string.reports_preview_zoom_out else R.string.reports_preview_zoom_in),
                        )
                    }
                    IconButton(
                        onClick = {
                            val intent = viewModel.shareIntent() ?: return@IconButton
                            try {
                                context.startActivity(intent)
                                viewModel.recordChooserShare()
                            } catch (_: ActivityNotFoundException) {
                            }
                        },
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.reports_history_share))
                    }
                },
            )
        },
        bottomBar = {
            if (state.pageCount > 0) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AssistChip(
                        onClick = { viewModel.shareTo(ShareTarget.WHATSAPP) },
                        label = { Text(stringResource(R.string.reports_preview_share_whatsapp)) },
                    )
                    AssistChip(
                        onClick = { viewModel.shareTo(ShareTarget.GMAIL) },
                        label = { Text(stringResource(R.string.reports_preview_share_gmail)) },
                    )
                }
            }
        },
    ) { padding ->
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.errorKey != null -> Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                ErrorText(state.errorKey)
            }
            else -> {
                val density = LocalDensity.current
                val configuration = LocalConfiguration.current
                val screenWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }
                val pageWidthPx = if (zoomed) screenWidthPx * 2 else screenWidthPx
                val scrollState = rememberScrollState()
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding)
                        .then(if (zoomed) Modifier.horizontalScroll(scrollState) else Modifier),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.pageCount) { index ->
                        Column {
                            PdfPageImage(viewModel, index, pageWidthPx)
                            Text(
                                stringResource(R.string.reports_preview_page, index + 1, state.pageCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageImage(viewModel: ReportPreviewViewModel, index: Int, widthPx: Int) {
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, viewModel, index, widthPx) {
        value = viewModel.renderPage(index, widthPx)
    }
    val density = LocalDensity.current
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier
                .width(with(density) { widthPx.toDp() })
                .height(with(density) { (widthPx.toLong() * bmp.height / bmp.width).toInt().toDp() }),
        )
    } else {
        Box(Modifier.fillMaxWidth().height(420.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}