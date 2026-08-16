package com.algorithmx.q_base.core.designsystem.components.question.pipeline

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun PipelineActionRow(
    onAskAi: (() -> Unit)?,
    onDeepThink: () -> Unit,
    isDeepThinkLoading: Boolean,
    isPushingDeepThink: Boolean,
    onFindAnswersInResources: () -> Unit,
    isResourceLinking: Boolean,
    isReadingAnswer: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. Ask AI Button
        if (onAskAi != null) {
            FilledTonalButton(
                onClick = onAskAi,
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Ask AI", fontWeight = FontWeight.Bold)
            }
        }

        // 2. Deep Think Button
        FilledTonalButton(
            onClick = onDeepThink,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.glowingBorder(isDeepThinkLoading || isPushingDeepThink, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        ) {
            Icon(
                imageVector = Icons.Rounded.Psychology,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Deep Think", fontWeight = FontWeight.Medium)
        }

        // SHELVED FOR V1.0: Advanced Resource Linking
        // 3. Find Answers in Resources Button
        // FilledTonalButton(
        //     onClick = onFindAnswersInResources,
        //     shape = MaterialTheme.shapes.medium,
        //     modifier = Modifier.glowingBorder(isResourceLinking || isReadingAnswer, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium),
        //     colors = ButtonDefaults.filledTonalButtonColors(
        //         containerColor = MaterialTheme.colorScheme.tertiary,
        //         contentColor = MaterialTheme.colorScheme.onTertiary
        //     )
        // ) {
        //     Icon(
        //         imageVector = Icons.Rounded.Search,
        //         contentDescription = null,
        //         modifier = Modifier.size(18.dp)
        //     )
        //     Spacer(modifier = Modifier.width(6.dp))
        //     Text("Find answers in resources", fontWeight = FontWeight.Medium)
        // }
    }
}
