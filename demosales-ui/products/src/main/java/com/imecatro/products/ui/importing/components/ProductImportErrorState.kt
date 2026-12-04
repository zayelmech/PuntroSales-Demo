package com.imecatro.products.ui.importing.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.imecatro.demosales.ui.theme.PuntroSalesDemoTheme
import com.imecatro.products.ui.R

@Composable
internal fun ProductImportErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryEnabled: Boolean = true
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = message,
            modifier = Modifier.widthIn(max = 480.dp),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onRetry, enabled = retryEnabled, modifier = Modifier.widthIn(min = 160.dp)) {
            Text(stringResource(R.string.import_retry))
        }
    }
}

@Preview(name = "Error y reintento", showBackground = true, locale = "es", widthDp = 360, heightDp = 280)
@Composable
private fun ProductImportErrorStatePreview() {
    PuntroSalesDemoTheme {
        Surface {
            ProductImportErrorState(
                message = stringResource(R.string.import_read_error),
                onRetry = {},
                modifier = Modifier.fillMaxSize().padding(24.dp)
            )
        }
    }
}
