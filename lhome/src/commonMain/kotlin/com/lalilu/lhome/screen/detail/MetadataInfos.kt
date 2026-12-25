/*
 * Copyright (c) 2026 lalilu. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.lalilu.lhome.screen.detail

import androidx.compose.animation.animateBounds
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lalilu.component.AdaptiveLookaheadScope
import com.lalilu.extensions.LocalToaster
import com.lalilu.lhome.lhome.generated.resources.*
import com.lalilu.lmedia.domain.model.LAudio
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MetadataInfos(
    modifier: Modifier,
    song: LAudio,
    columns: Int,
    horizontalPadding: Dp,
) {
    val groups = remember(song) { song.metadataGroups() }
    // Take the hit area from the existing gutters so text keeps its alignment and wrap width.
    val insetX = 10.dp
    val insetY = if (columns == 1) 4.dp else 8.dp
    val itemPadding = PaddingValues(horizontal = insetX, vertical = insetY)
    val rowSpacing = 2.dp
    val groupSpacing = (if (columns == 3) 40.dp else 32.dp) - insetY * 2
    AdaptiveLookaheadScope lookahead@{
        Column(
            modifier = modifier
                .padding(horizontal = horizontalPadding - insetX)
                .padding(top = 24.dp - insetY),
            verticalArrangement = Arrangement.spacedBy(groupSpacing)
        ) {
            groups.forEach { fields ->
                Column(verticalArrangement = Arrangement.spacedBy(rowSpacing)) {
                    val (rows, cells) = remember(fields) { fields.partition { it.fullWidth } }
                    if (cells.isNotEmpty()) {
                        Grid(
                            modifier = Modifier.fillMaxWidth().animateBounds(this@lookahead),
                            config = {
                                // A long unbroken tag must wrap inside its share of the row.
                                repeat(columns) { column(minmax(0.dp, 1.fr)) }
                                columnGap(24.dp - insetX * 2)
                                rowGap(rowSpacing)
                            }
                        ) {
                            cells.forEach { field ->
                                MetadataItem(Modifier.fillMaxWidth().animateBounds(this@lookahead), field, itemPadding)
                            }
                        }
                    }
                    rows.forEach { field ->
                        MetadataItem(Modifier.fillMaxWidth().animateBounds(this@lookahead), field, itemPadding)
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun MetadataItem(modifier: Modifier, field: MetadataField, contentPadding: PaddingValues) {
    val clipboard = LocalClipboardManager.current
    val toast = LocalToaster.current
    val copied = stringResource(Res.string.song_copied)
    val hint = stringResource(Res.string.song_copy_hint)
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .combinedClickable(
                onLongClick = {
                    clipboard.setText(AnnotatedString(field.value))
                    toast?.show(copied)
                },
                onClick = { toast?.show(hint) }
            )
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = field.label?.let { stringResource(it) } ?: field.key,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
        )
        Text(
            text = field.value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
