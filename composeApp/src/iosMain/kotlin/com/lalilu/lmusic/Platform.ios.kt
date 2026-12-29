package com.lalilu.lmusic

import platform.UIKit.UIDevice

class IOSPlatform: Platform {
    override val prefersTouch = true
    override val name: String = UIDevice.currentDevice.systemName() + " " + UIDevice.currentDevice.systemVersion
}

actual fun getPlatform(): Platform = IOSPlatform()
