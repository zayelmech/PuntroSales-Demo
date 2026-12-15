package com.imecatro.products.ui.importing.screens

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.imecatro.demosales.domain.products.model.ProductImportResult
import com.imecatro.demosales.ui.theme.PuntroSalesDemoTheme
import com.imecatro.products.ui.R

@Composable
internal fun ProductImportSuccessScreen(result: ProductImportResult, onViewProducts: () -> Unit) {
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

@Preview(name = "Importación lista", showBackground = true, locale = "es", device = "spec:width=411dp,height=891dp")
@Composable
private fun ProductImportSuccessScreenPreview() {
    PuntroSalesDemoTheme {
        ProductImportSuccessScreen(ProductImportResult(inserted = 24, updated = 6), onViewProducts = {})
    }
}

@Preview(name = "Reimportación lista — oscuro", showBackground = true, locale = "es",
    device = "spec:width=411dp,height=891dp", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProductImportSuccessScreenDarkPreview() {
    PuntroSalesDemoTheme {
        ProductImportSuccessScreen(ProductImportResult(inserted = 0, updated = 30), onViewProducts = {})
    }
}
