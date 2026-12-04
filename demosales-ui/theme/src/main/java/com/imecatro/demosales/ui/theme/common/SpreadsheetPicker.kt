package com.imecatro.demosales.ui.theme.common

import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

enum class SpreadsheetPickerError { UNSUPPORTED_FILE, UNREADABLE_FILE }

/** Owns only the platform picker and its read grant; it never renders or wraps screen content. */
@Composable
fun rememberSpreadsheetPicker(
    onDocumentSelected: (String) -> Unit,
    onError: (SpreadsheetPickerError) -> Unit,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnDocumentSelected by rememberUpdatedState(onDocumentSelected)
    val currentOnError by rememberUpdatedState(onError)
    var checking by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !checking) {
            checking = true
            scope.launch(Dispatchers.Main.immediate) {
                try {
                    val supported = withContext(ioDispatcher) {
                        val resolver = context.contentResolver
                        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }.orEmpty()
                        val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                        val compatible = extension in supportedExtensions ||
                            (extension.isEmpty() && resolver.getType(uri) in supportedMimeTypes)
                        if (compatible) {
                            // Some providers grant access for this session only.
                            try { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                            catch (_: SecurityException) { }
                        }
                        compatible
                    }
                    if (supported) currentOnDocumentSelected(uri.toString())
                    else currentOnError(SpreadsheetPickerError.UNSUPPORTED_FILE)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    currentOnError(SpreadsheetPickerError.UNREADABLE_FILE)
                } finally {
                    checking = false
                }
            }
        }
    }
    return { if (!checking) launcher.launch(arrayOf(ALL_FILE_TYPES)) }
}

private const val ALL_FILE_TYPES = "*/*"
private val supportedExtensions = setOf("csv", "xls", "xlsx")
private val supportedMimeTypes = setOf(
    "text/csv",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
)
