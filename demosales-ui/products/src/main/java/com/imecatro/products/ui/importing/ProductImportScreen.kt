package com.imecatro.products.ui.importing

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.imecatro.demosales.domain.products.model.*
import com.imecatro.demosales.ui.theme.LocalCurrencyCode
import com.imecatro.products.ui.R

@Composable
fun ProductImportScreenImpl(
    documentUri: String,
    viewModel: ProductImportViewModel,
    onBack: () -> Unit,
    onViewProducts: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val currency = LocalCurrencyCode.current
    LaunchedEffect(documentUri) { viewModel.load(documentUri) }
    BackHandler(state.importing) { }
    BackHandler(state.result != null, onViewProducts)
    ProductImportScreen(state, onBack, viewModel::match, { viewModel.import(currency) },
        { viewModel.load(documentUri) }, onViewProducts)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductImportScreen(
    state: ProductImportUiState,
    onBack: () -> Unit,
    onMatch: (ProductImportField, Int?) -> Unit,
    onImport: () -> Unit,
    onRetry: () -> Unit,
    onViewProducts: () -> Unit
) {
    state.result?.let { result ->
        ProductImportSuccessScreen(result, onViewProducts)
        return
    }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.import_title)) }, navigationIcon = {
                IconButton(onClick = onBack, enabled = !state.importing) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.import_back))
                }
            })
        },
        bottomBar = {
            if (state.table != null) {
                Surface(tonalElevation = 3.dp) {
                    Button(onClick = onImport, enabled = !state.importing && ProductImportField.NAME in state.mapping,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                        if (state.importing) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                        }
                        Text(stringResource(if (state.importing) R.string.import_saving else R.string.import_action))
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.loading) item { CircularProgressIndicator() }
            state.error?.let { error ->
                item {
                    Text(importErrorMessage(error), color = MaterialTheme.colorScheme.error)
                    if (state.table == null) TextButton(onClick = onRetry) { Text(stringResource(R.string.import_retry)) }
                }
            }
            state.table?.let { table ->
                item {
                    Text(table.fileName, style = MaterialTheme.typography.titleMedium)
                    table.sheetName?.let { Text(stringResource(R.string.import_sheet, it)) }
                    Text(stringResource(R.string.import_row_count, table.rows.size))
                }
                item {
                    Text(stringResource(R.string.import_instructions))
                    Text(stringResource(R.string.import_identity_help), style = MaterialTheme.typography.bodySmall)
                }
                items(ProductImportField.entries, key = { it.name }) { field ->
                    ImportFieldSelector(field, table, state.mapping[field], !state.importing) { onMatch(field, it) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportFieldSelector(
    field: ProductImportField,
    table: ProductImportTable,
    selected: Int?,
    enabled: Boolean,
    onSelected: (Int?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (enabled) expanded = !expanded }) {
            OutlinedTextField(
                value = selected?.let { "${it + 1}. ${table.headers[it]}" } ?: stringResource(R.string.import_ignore),
                onValueChange = {}, readOnly = true, enabled = enabled,
                label = { Text(importFieldLabel(field)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled)
            )
            ExposedDropdownMenu(expanded, { expanded = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.import_ignore)) },
                    onClick = { onSelected(null); expanded = false })
                table.headers.forEachIndexed { index, header ->
                    DropdownMenuItem(text = { Text("${index + 1}. $header") },
                        onClick = { onSelected(index); expanded = false })
                }
            }
        }
        if (selected != null) {
            val samples = table.rows.take(3).map { it.cells.getOrNull(selected).orEmpty() }.filter(String::isNotBlank)
            Text(stringResource(R.string.import_sample, samples.joinToString(" · ").take(180)),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        }
    }
}

@Composable
private fun ProductImportSuccessScreen(result: ProductImportResult, onViewProducts: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Icons.Default.CheckCircle, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.import_done), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.import_summary, result.inserted, result.updated), Modifier.padding(vertical = 16.dp))
            Button(onClick = onViewProducts) { Text(stringResource(R.string.import_view_products)) }
        }
    }
}

@Composable
private fun importFieldLabel(field: ProductImportField): String = stringResource(when (field) {
    ProductImportField.ID -> R.string.import_field_id
    ProductImportField.NAME -> R.string.import_field_name
    ProductImportField.PRICE -> R.string.import_field_price
    ProductImportField.UNIT -> R.string.import_field_unit
    ProductImportField.STOCK -> R.string.import_field_stock
    ProductImportField.BARCODE -> R.string.import_field_barcode
    ProductImportField.CURRENCY -> R.string.import_field_currency
    ProductImportField.DETAILS -> R.string.import_field_details
    ProductImportField.CATEGORY -> R.string.import_field_category
})

@Composable
private fun importErrorMessage(error: Throwable): String {
    if (error !is ProductImportException) return stringResource(R.string.import_save_error)
    return when (error.reason) {
        ProductImportError.UNSUPPORTED_FILE -> stringResource(R.string.import_unsupported)
        ProductImportError.INVALID_FILE -> stringResource(R.string.import_read_error)
        ProductImportError.EMPTY_FILE -> stringResource(R.string.import_empty)
        ProductImportError.FILE_TOO_LARGE -> stringResource(R.string.import_too_large)
        ProductImportError.INVALID_MAPPING -> stringResource(R.string.import_mapping_error)
        ProductImportError.MISSING_NAME -> stringResource(R.string.import_missing_name, error.row ?: 0)
        ProductImportError.INVALID_NUMBER -> stringResource(R.string.import_invalid_number, error.row ?: 0, importFieldLabel(error.field ?: ProductImportField.PRICE))
        ProductImportError.AMBIGUOUS_PRODUCT -> stringResource(R.string.import_ambiguous)
    }
}
