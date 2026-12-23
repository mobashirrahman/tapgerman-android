package com.tapgerman.reader.words

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tapgerman.reader.R
import com.tapgerman.reader.known.KnowledgeRecord
import com.tapgerman.reader.known.KnownWords
import com.tapgerman.reader.ui.components.LingoCard
import com.tapgerman.reader.ui.theme.LingoTheme
import com.tapgerman.reader.ui.theme.Space

/** What the app takes the learner's German to be, and the two ways to make that more accurate. */
@Composable
fun KnowledgeCard(
    record: KnowledgeRecord,
    onCheckLevel: () -> Unit,
    onUpdateFromAnki: () -> Unit,
) {
    val level = record.level
    LingoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            Text(
                text = stringResource(R.string.knowledge_title),
                style = LingoTheme.emphasized.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (level != null) {
                    stringResource(R.string.knowledge_level, level)
                } else {
                    stringResource(R.string.knowledge_unchecked, KnownWords.DEFAULT_LEVEL)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (record.ankiSyncedAt != null) {
                Text(
                    text = stringResource(
                        R.string.knowledge_anki_counts,
                        record.ankiKnown.size,
                        record.ankiLearning.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                FilledTonalButton(onClick = onCheckLevel) {
                    Text(stringResource(if (level == null) R.string.knowledge_check else R.string.knowledge_recheck))
                }
                TextButton(onClick = onUpdateFromAnki) {
                    Text(stringResource(R.string.knowledge_from_anki))
                }
            }
        }
    }
}
