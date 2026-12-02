package com.imecatro.products.ui.importing

import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.products.model.ProductsQuery
import com.imecatro.demosales.domain.products.repository.ProductsPagingRepository
import com.imecatro.products.ui.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class ProductImportEntryViewModel @Inject constructor(
    repository: ProductsPagingRepository,
    coroutines: CoroutineProvider
) : ViewModel() {
    // null until Room has answered: never flash the import prompt for an existing catalog.
    val isCatalogEmpty = repository.observeCount(ProductsQuery()).map<Int, Boolean?> { it == 0 }
        .catch { emit(null) }.flowOn(coroutines.io)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** The system picker grants access only to the selected document. */
@Composable
fun ProductImportEntryPoint(
    onDocumentSelected: (String) -> Unit,
    viewModel: ProductImportEntryViewModel,
    content: @Composable (launchPicker: () -> Unit, isCatalogEmpty: Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val unsupportedMessage = stringResource(R.string.import_unsupported)
    val readErrorMessage = stringResource(R.string.import_read_error)
    val isEmpty by viewModel.isCatalogEmpty.collectAsStateWithLifecycle()
    var checking by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !checking) {
            checking = true
            scope.launch {
                try {
                    val supported = withContext(Dispatchers.IO) {
                        val resolver = context.contentResolver
                        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }.orEmpty()
                        val extension = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
                        extension in setOf("csv", "xlsx", "xls") ||
                            (extension.isEmpty() && resolver.getType(uri) in setOf("text/csv", "application/vnd.ms-excel",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                    }
                    if (supported) {
                        // Some providers offer temporary grants only; those are sufficient for this session.
                        try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                        catch (_: SecurityException) { }
                        onDocumentSelected(uri.toString())
                    } else snackbar.showSnackbar(unsupportedMessage)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { snackbar.showSnackbar(readErrorMessage) }
                finally { checking = false }
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        content({ if (!checking) launcher.launch(arrayOf("*/*")) }, isEmpty == true)
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}
