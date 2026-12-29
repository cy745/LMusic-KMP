package com.lalilu.lmusic

interface Platform {
    val name: String
    val prefersTouch: Boolean get() = false
}

expect fun getPlatform(): Platform
