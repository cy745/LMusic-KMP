package com.lalilu.lplayer

import com.lalilu.common.kv.KVContext
import com.lalilu.lplayer.extensions.PlayMode

object LPlayerKV : KVContext("lplayer") {
    val originalOutputRequested = obtain("originalOutputRequested", false)
    val contentCacheEnabled = obtain("contentCacheEnabled", true)
    val contentCacheQuotaMiB = obtain("contentCacheQuotaMiB", "512")
    val autoPlayWhenRestart = obtain("autoPlayWhenRestart", false)
    val handleBecomeNoisy = obtain("handleBecomeNoisy", true)
    val handleAudioFocus = obtain("handleAudioFocus", true)
    val historyPlaybackQueue = obtain("historyPlaybackQueue", "")
    val historyPositionResetRequested = obtain("historyPositionResetRequested", false)
    val immersiveCover = obtain("immersiveCover", false)
    val playMode = obtain("playMode", PlayMode.ListRecycle.name)
}
