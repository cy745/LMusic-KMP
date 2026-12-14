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

package com.lalilu.lmedia.sortable

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.intl.Locale
import com.lalilu.common.ext.PlatformCollator
import com.lalilu.lmedia.component.addedDay
import com.lalilu.lmedia.component.addedMillisOrNull
import com.lalilu.lmedia.lmedia_core.generated.resources.*
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single
import kotlin.time.Clock
import kotlin.time.ExperimentalTime


@Named("sort_rule_normal")
@Single(binds = [SortAction::class])
class SortRuleNormal : SortAction {
    override fun key(): String = "sort_rule_normal"

    @Composable
    override fun getActionInfo(): ActionInfo = ActionInfo(
        title = stringResource(Res.string.sort_preset_by_normal),
        subTitle = "根据歌曲添加时间"
    )
}

@OptIn(ExperimentalTime::class)
@Named("sort_rule_add_time")
@Single(binds = [SortAction::class])
class AddTime : SortAction {
    override fun key(): String = "sort_rule_add_time"

    @Composable
    override fun getActionInfo(): ActionInfo = ActionInfo(
        title = stringResource(Res.string.sort_preset_by_add_time),
        subTitle = "会显示添加时间分组"
    )

    override suspend fun <T> doSortInternal(
        items: List<T>,
        config: SortConfig
    ): SortResult<T> {
        val timeStrJustNow = getString(Res.string.group_identity_time_just_now)
        val timeStrMinutesAgo = getString(Res.string.group_identity_time_minutes_ago)
        val timeStrHoursAgo = getString(Res.string.group_identity_time_hours_ago)
        val now = Clock.System.now().toEpochMilliseconds()
        val zone = TimeZone.currentSystemDefault()
        val order = if (config.reverse) naturalOrder<Long>() else reverseOrder<Long>()
        val sorted = items.map { item ->
            val time = (item as? Sortable ?: item!!.toFallbackSortable())
                .getValueBy<Long>(Sortable.COMPARE_KEY_CREATE_TIME)
            item to time?.addedMillisOrNull()
        }.sortedWith(compareBy(nullsLast(order)) { it.second })

        fun label(time: Long?): String {
            if (time == null) return "—"
            val elapsed = now - time
            return when {
                elapsed < 0 -> time.addedDay(zone)
                elapsed < 300_000 -> timeStrJustNow
                elapsed < 3_600_000 -> timeStrMinutesAgo.replace("%d", (elapsed / 60_000).toString())
                elapsed < 86_400_000 -> timeStrHoursAgo.replace("%d", (elapsed / 3_600_000).toString())
                else -> time.addedDay(zone)
            }
        }

        val grouped = sorted.groupBy({ label(it.second) }, { it.first })
        return SortResult(grouped.map { (day, songs) -> SortedGroup(GroupId.Time(day), songs) })
    }
}

@Named("sort_rule_title")
@Single(binds = [SortAction::class])
class Title : SortAction {
    override fun key(): String = "sort_rule_title"
    private val collator by lazy { PlatformCollator(localeTag = Locale.current.toLanguageTag()) }

    @Composable
    override fun getActionInfo(): ActionInfo = ActionInfo(
        title = stringResource(Res.string.sort_preset_by_title),
        subTitle = "标题首字符排序"
    )

    override suspend fun <T> doSortInternal(
        items: List<T>,
        config: SortConfig
    ): SortResult<T> {
        val sorted = items.map { item ->
            val title = (item as? Sortable ?: item!!.toFallbackSortable())
                .getValueBy<String>(Sortable.COMPARE_KEY_TITLE).orEmpty().trimStart()
            item to title
        }.sortedWith { (_, a), (_, b) ->
            if (config.reverse) collator.compare(b, a) else collator.compare(a, b)
        }

        val grouped = sorted.groupBy(
            keySelector = { (_, title) -> title.firstOrNull()?.takeUnless { it.isSurrogate() }?.uppercase() ?: "#" },
            valueTransform = { it.first }
        )
        return SortResult(grouped.map { (initial, songs) -> SortedGroup(GroupId.FirstLetter(initial), songs) })
    }
}

@Named("sort_rule_duration")
@Single(binds = [SortAction::class])
class Duration : SortAction {
    override fun key(): String = "sort_rule_duration"

    @Composable
    override fun getActionInfo(): ActionInfo = ActionInfo(
        title = stringResource(Res.string.sort_preset_by_song_duration),
        subTitle = "根据歌曲时长排序"
    )

    override suspend fun <T> doSortInternal(
        items: List<T>,
        config: SortConfig
    ): SortResult<T> {
        val comparator = compareByDescending<T> {
            (it as? Sortable ?: it!!.toFallbackSortable()).getValueBy<Long>(Sortable.COMPARE_KEY_DURATION) ?: -1L
        }
        val sorted = items.sortedWith(if (config.reverse) comparator.reversed() else comparator)

        return SortResult.flat(sorted)
    }
}


@Named("sort_rule_shuffle")
@Single(binds = [SortAction::class])
class Shuffle : SortAction {
    override fun key(): String = "sort_rule_shuffle"

    @Composable
    override fun getActionInfo(): ActionInfo = ActionInfo(
        title = stringResource(Res.string.sort_preset_by_shuffle),
        subTitle = "每次进入都会打乱顺序"
    )

    override suspend fun <T> doSortInternal(
        items: List<T>,
        config: SortConfig
    ): SortResult<T> {
        val shuffled = items.shuffled()
            .let { if (config.reverse) it.asReversed() else it }

        return SortResult.flat(shuffled)
    }
}

/**
 * 元素内歌曲数量排序
 */
@Named("sort_rule_items_count")
@Single(binds = [SortAction::class])
class ItemsCount : SortAction {
    override fun key(): String = "sort_rule_items_count"

    @Composable
    override fun getActionInfo(): ActionInfo = ActionInfo(
        title = stringResource(Res.string.sort_preset_by_item_count),
        subTitle = "根据歌曲数量排序"
    )

    override suspend fun <T> doSortInternal(
        items: List<T>,
        config: SortConfig
    ): SortResult<T> {
        val sorted = items
            .sortedByDescending { (it as? Sortable ?: it!!.toFallbackSortable()).getValueBy(Sortable.COMPARE_KEY_ITEMS_COUNT) ?: 0 }
            .let { if (config.reverse) it.asReversed() else it }

        return SortResult.flat(sorted)
    }
}


@Named("sort_rule_album")
@Single(binds = [SortAction::class])
class Album : SortAction {
    override fun key(): String = "sort_rule_album"

    @Composable
    override fun getActionInfo(): ActionInfo = ActionInfo(
        title = stringResource(Res.string.sort_preset_by_disk_and_track),
        subTitle = "专辑的原始顺序"
    )

    override suspend fun <T> doSortInternal(
        items: List<T>,
        config: SortConfig
    ): SortResult<T> {
        val grouped = items.groupBy {
            (it as? Sortable ?: it!!.toFallbackSortable()).getValueBy<String>(Sortable.COMPARE_KEY_DISK_NUMBER)
                ?.substringBefore('/')?.trim()?.toIntOrNull()
                ?: -1
        }

        val discs = grouped.entries.sortedBy { it.key }
        return SortResult((if (config.reverse) discs.asReversed() else discs).map { map ->
            val track = compareBy<T> {
                (it as? Sortable ?: it!!.toFallbackSortable()).getValueBy<String>(Sortable.COMPARE_KEY_TRACK_NUMBER)
                    ?.substringBefore('/')?.trim()?.toIntOrNull()
                    ?: 0
            }
            val list = map.value.sortedWith(if (config.reverse) track.reversed() else track)

            val extras: List<ItemExtraData> = list
                .takeIf { !config.hideItemExtra }
                ?.map {
                    val trackNum = (it as? Sortable ?: it!!.toFallbackSortable()).getValueBy<String>(Sortable.COMPARE_KEY_TRACK_NUMBER)
                        ?.substringBefore('/')?.trim()?.toIntOrNull()
                        ?: 0
                    ItemExtraData.TrackNumber(trackNum)
                } ?: emptyList()

            SortedGroup(
                groupId = map.key.takeIf { it >= 0 }?.let { GroupId.DiskNumber(it) },
                extras = extras,
                items = list
            )
        })
    }
}
