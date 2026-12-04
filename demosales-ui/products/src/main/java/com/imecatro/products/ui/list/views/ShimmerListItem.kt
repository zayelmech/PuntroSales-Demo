package com.imecatro.products.ui.list.views

import androidx.compose.foundation.layout.*
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.imecatro.demosales.ui.theme.common.rememberShimmerProgress
import com.imecatro.demosales.ui.theme.common.shimmerEffect

@Composable
fun ShimmerListItem(
    modifier: Modifier
) {
    val progress = rememberShimmerProgress()
    ElevatedCard(
        modifier = Modifier
            .padding(2.dp, 2.dp)
            .fillMaxWidth(0.9f),
        elevation = CardDefaults.cardElevation(0.5.dp)
    ) {
        Row(modifier = modifier) {
            Box(
                modifier = Modifier
                    .size(100.dp)
                    .padding(5.dp)
                    .shimmerEffect(progress)
            )
            //Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(20.dp)
                        .shimmerEffect(progress)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.5f)
                        .height(20.dp)
                        .shimmerEffect(progress)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.5f)
                        .height(20.dp)
                        .shimmerEffect(progress)
                )
            }
        }
    }
}
