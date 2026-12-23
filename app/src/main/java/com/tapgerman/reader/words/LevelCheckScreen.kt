package com.tapgerman.reader.words

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tapgerman.reader.R
import com.tapgerman.reader.ui.LevelCheckUi
import com.tapgerman.reader.ui.theme.Gutter
import com.tapgerman.reader.ui.theme.LingoTheme
import com.tapgerman.reader.ui.theme.Space

/**
 * One word at a time, know it or not, easiest first.
 *
 * Both answers sit at the bottom under the thumb and never move, because the check is a rhythm of
 * up to forty-eight taps. The made-up words are announced rather than sprung on the learner: the
 * point is an honest estimate, not a trick.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LevelCheckScreen(
    check: LevelCheckUi,
    contentPadding: PaddingValues,
    onAnswer: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.level_title)) },
            navigationIcon = {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.level_cancel),
                    )
                }
            },
        )
        LinearProgressIndicator(
            progress = { check.progress },
            modifier = Modifier.fillMaxWidth(),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Gutter.standard, vertical = Space.lg),
        ) {
            Text(
                text = stringResource(R.string.level_question),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Space.huge))
            Text(
                text = check.word,
                style = LingoTheme.reading.headline,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        Row(
            modifier = Modifier.padding(horizontal = Gutter.standard, vertical = Space.lg),
            horizontalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            OutlinedButton(
                onClick = { onAnswer(false) },
                modifier = Modifier.weight(1f).height(56.dp),
            ) {
                Text(stringResource(R.string.level_no))
            }
            Button(
                onClick = { onAnswer(true) },
                modifier = Modifier.weight(1f).height(56.dp),
            ) {
                Text(stringResource(R.string.level_yes))
            }
        }
    }
}
