package com.imecatro.products.ui.importing.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.imecatro.demosales.ui.theme.PuntroSalesDemoTheme
import com.imecatro.demosales.ui.theme.common.rememberShimmerProgress
import com.imecatro.demosales.ui.theme.common.shimmerEffect
import com.imecatro.products.ui.R

@Composable
internal fun ProductImportLoadingState(modifier: Modifier = Modifier) {
    val progress = rememberShimmerProgress()
    val colors = listOf(
        MaterialTheme.colorScheme.surfaceContainerHighest,
        MaterialTheme.colorScheme.surfaceContainerLow,
        MaterialTheme.colorScheme.surfaceContainerHighest
    )
    val placeholder = Modifier.clip(RoundedCornerShape(6.dp)).shimmerEffect(progress, colors)
    val loadingDescription = stringResource(R.string.import_loading)

    LazyColumn(
        modifier = modifier.semantics {
            contentDescription = loadingDescription
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        userScrollEnabled = false
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth(0.65f).height(24.dp).then(placeholder))
                Box(Modifier.fillMaxWidth(0.4f).height(16.dp).then(placeholder))
                Box(Modifier.fillMaxWidth(0.45f).height(16.dp).then(placeholder))
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { Box(Modifier.fillMaxWidth().height(14.dp).then(placeholder)) }
                Box(Modifier.fillMaxWidth(0.7f).height(14.dp).then(placeholder))
            }
        }
        items(6) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().height(56.dp).then(placeholder))
                Box(Modifier.fillMaxWidth(0.6f).height(12.dp).then(placeholder))
            }
        }
    }
}

@Preview(name = "Formulario cargando", showBackground = true, locale = "es", widthDp = 411, heightDp = 620)
@Composable
private fun ProductImportLoadingStatePreview() {
    PuntroSalesDemoTheme {
        Surface {
            ProductImportLoadingState(Modifier.fillMaxSize())
        }
    }
}
