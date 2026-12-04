package com.imecatro.products.ui.importing.screens

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.imecatro.demosales.domain.products.model.ProductImportField
import com.imecatro.demosales.domain.products.model.ProductImportRow
import com.imecatro.demosales.domain.products.model.ProductImportTable
import com.imecatro.demosales.ui.theme.LocalCurrencyCode
import com.imecatro.demosales.ui.theme.PuntroSalesDemoTheme
import com.imecatro.demosales.ui.theme.architect.error
import com.imecatro.demosales.ui.theme.architect.isLoading
import com.imecatro.products.ui.R
import com.imecatro.products.ui.importing.components.ImportFieldSelector
import com.imecatro.products.ui.importing.components.ProductImportErrorState
import com.imecatro.products.ui.importing.components.ProductImportLoadingState
import com.imecatro.products.ui.importing.state.ProductImportUiState
import com.imecatro.products.ui.importing.viewmodel.ProductImportViewModel

@Composable
fun ProductImportScreenImpl(
    documentUri: String,
    viewModel: ProductImportViewModel,
    onBack: () -> Unit,
    onViewProducts: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currency = LocalCurrencyCode.current
    LaunchedEffect(documentUri) { viewModel.load(documentUri) }
    // Consume system Back during the transaction, matching the disabled toolbar button.
    BackHandler(enabled = state.isImporting) { }
    // From success, open the updated product list even when import was started from Sales.
    BackHandler(enabled = state.result != null, onBack = onViewProducts)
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
    val error = state.error
    state.result?.let { result ->
        ProductImportSuccessScreen(result, onViewProducts)
        return
    }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.import_title)) }, navigationIcon = {
                IconButton(onClick = onBack, enabled = !state.isImporting) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.import_back))
                }
            })
        },
        bottomBar = {
            if (state.table != null && error == null) {
                Surface(tonalElevation = 3.dp) {
                    Button(onClick = onImport, enabled = !state.isLoading && ProductImportField.NAME in state.mapping,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                        if (state.isImporting) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                        }
                        Text(stringResource(if (state.isImporting) R.string.import_saving else R.string.import_action))
                    }
                }
            }
        }
    ) { padding ->
        when {
            state.isReadingFile -> ProductImportLoadingState(Modifier.fillMaxSize().padding(padding))
            error != null && state.table == null -> ProductImportErrorState(
                message = error.message,
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp)
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                error?.let { error ->
                    item {
                        ProductImportErrorState(
                            message = error.message,
                            onRetry = onImport,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            retryEnabled = !state.isLoading && ProductImportField.NAME in state.mapping
                        )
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
                        ImportFieldSelector(field, table, state.mapping[field], !state.isImporting) { onMatch(field, it) }
                    }
                }
            }
        }
    }
}

@Preview(name = "Correspondencias", showBackground = true, locale = "es", device = "spec:width=411dp,height=891dp")
@Composable
private fun ProductImportScreenPreview() {
    ProductImportPreview(previewProductImportState())
}

@Preview(name = "Correspondencias — oscuro", showBackground = true, locale = "es",
    device = "spec:width=411dp,height=891dp", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProductImportScreenDarkPreview() {
    ProductImportPreview(previewProductImportState())
}

@Preview(name = "Leyendo archivo", showBackground = true, locale = "es", device = "spec:width=411dp,height=891dp")
@Composable
private fun ProductImportLoadingPreview() {
    ProductImportPreview(ProductImportUiState(isReadingFile = true))
}

@Preview(name = "Leyendo archivo — oscuro", showBackground = true, locale = "es",
    device = "spec:width=411dp,height=891dp", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProductImportLoadingDarkPreview() {
    ProductImportPreview(ProductImportUiState(isReadingFile = true))
}

@Preview(name = "Importando", showBackground = true, locale = "es", device = "spec:width=411dp,height=891dp")
@Composable
private fun ProductImportSavingPreview() {
    ProductImportPreview(previewProductImportState().copy(isImporting = true))
}

@Preview(name = "Nombre sin relacionar", showBackground = true, locale = "es", device = "spec:width=411dp,height=891dp")
@Composable
private fun ProductImportMissingNamePreview() {
    val state = previewProductImportState()
    ProductImportPreview(state.copy(mapping = state.mapping - ProductImportField.NAME))
}

@Preview(name = "Error en una fila", showBackground = true, locale = "es", device = "spec:width=411dp,height=891dp")
@Composable
private fun ProductImportValidationErrorPreview() {
    ProductImportPreview(previewProductImportState(invalidPrice = true).copy(
        errorMessage = stringResource(R.string.import_invalid_number, 3, stringResource(R.string.import_field_price))
    ))
}

@Preview(name = "Error al leer archivo", showBackground = true, locale = "es", device = "spec:width=411dp,height=891dp")
@Composable
private fun ProductImportReadErrorPreview() {
    ProductImportPreview(ProductImportUiState(errorMessage = stringResource(R.string.import_read_error)))
}

@Preview(name = "Error al leer archivo — oscuro", showBackground = true, locale = "es",
    device = "spec:width=411dp,height=891dp", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProductImportReadErrorDarkPreview() {
    ProductImportPreview(ProductImportUiState(errorMessage = stringResource(R.string.import_read_error)))
}

@Composable
private fun ProductImportPreview(state: ProductImportUiState) {
    PuntroSalesDemoTheme {
        ProductImportScreen(
            state = state,
            onBack = {},
            onMatch = { _, _ -> },
            onImport = {},
            onRetry = {},
            onViewProducts = {}
        )
    }
}

private fun previewProductImportState(invalidPrice: Boolean = false) = ProductImportUiState(
    table = ProductImportTable(
        fileName = "productos.xlsx",
        sheetName = "Inventario",
        headers = listOf("ID", "Producto", "Precio", "Unidad", "Existencias", "Código de barras"),
        rows = listOf(
            ProductImportRow(2, listOf("101", "Café de especialidad", "149.50", "pz", "24", "750000000001")),
            ProductImportRow(3, listOf("102", "Té verde", if (invalidPrice) "abc" else "79.00", "pz", "12", "750000000002"))
        )
    ),
    mapping = mapOf(
        ProductImportField.ID to 0,
        ProductImportField.NAME to 1,
        ProductImportField.PRICE to 2,
        ProductImportField.UNIT to 3,
        ProductImportField.STOCK to 4,
        ProductImportField.BARCODE to 5
    )
)
