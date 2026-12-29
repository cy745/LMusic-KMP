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
package com.lalilu.lmusic

import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.RegistrySettings
import com.russhwolf.settings.Settings

@OptIn(ExperimentalSettingsImplementation::class)
internal actual fun persistentAppSettings(): Settings {
    WindowsSession.portableData?.let { return DesktopFileSettings(it / "settings.json") }
    val root = if (lowIntegrityProcess) "Software\\AppDataLow" else "Software"
    return RegistrySettings("$root\\LMusic\\Native")
}
