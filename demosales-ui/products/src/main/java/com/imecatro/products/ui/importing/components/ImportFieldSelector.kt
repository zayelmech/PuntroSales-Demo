package com.imecatro.products.ui.importing.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.imecatro.demosales.domain.products.model.ProductImportField
import com.imecatro.demosales.domain.products.model.ProductImportRow
import com.imecatro.demosales.domain.products.model.ProductImportTable
import com.imecatro.demosales.ui.theme.PuntroSalesDemoTheme
import com.imecatro.products.ui.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportFieldSelector(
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
internal fun importFieldLabel(field: ProductImportField): String = stringResource(when (field) {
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

@Preview(name = "Columna relacionada", showBackground = true, locale = "es", widthDp = 380)
@Composable
private fun ImportFieldSelectorPreview() {
    ImportFieldSelectorPreviewContent(selected = 1)
}

@Preview(name = "Sin relacionar", showBackground = true, locale = "es", widthDp = 380)
@Composable
private fun ImportFieldSelectorUnmappedPreview() {
    ImportFieldSelectorPreviewContent(selected = null)
}

@Preview(name = "Selección deshabilitada", showBackground = true, locale = "es", widthDp = 380)
@Composable
private fun ImportFieldSelectorDisabledPreview() {
    ImportFieldSelectorPreviewContent(selected = 1, enabled = false)
}

@Composable
private fun ImportFieldSelectorPreviewContent(selected: Int?, enabled: Boolean = true) {
    PuntroSalesDemoTheme {
        Surface {
            Column(Modifier.padding(16.dp)) {
                ImportFieldSelector(
                    field = ProductImportField.NAME,
                    table = ProductImportTable(
                        fileName = "productos.csv",
                        headers = listOf("ID", "Producto"),
                        rows = listOf(
                            ProductImportRow(2, listOf("101", "Café de especialidad")),
                            ProductImportRow(3, listOf("102", "Té verde"))
                        )
                    ),
                    selected = selected,
                    enabled = enabled,
                    onSelected = {}
                )
            }
        }
    }
}
