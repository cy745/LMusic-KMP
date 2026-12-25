package com.lalilu.lmusic.screen

import androidx.navigation3.runtime.NavBackStack
import co.touchlab.kermit.Logger
import com.lalilu.navigation.DefaultHandler
import com.lalilu.navigation.NavIntent
import com.lalilu.navigation.Screen
import com.lalilu.navigation.ScreenWrapper

/** Stable decision names shared by logs, SidebarNavigationTest and docs/ui/sidebar-navigation.md. */
internal enum class SidebarRule {
    PIN_CURRENT, PIN_HOME, PIN_RETURN, PIN_FROM_HOME, PIN_REPLACE, PIN_UNRESOLVED,
    VISIT_CURRENT, VISIT_RETURN, VISIT_CLOSE, VISIT_MERGE, VISIT_IGNORED,
}

private val logger = Logger.withTag("SidebarNavigation")

private inline fun List<Screen>.traceNavigation(path: String?, index: Int, apply: () -> SidebarRule): SidebarRule {
    val before = size
    val rule = apply()
    logger.i { "rule=$rule path=${path?.substringBefore('?') ?: "-"} index=$index depth=$before->$size" }
    return rule
}

internal fun NavBackStack<Screen>.openPin(pin: SidebarPin): SidebarRule {
    // Home always refers to the original root. Other pins reuse the nearest matching visit.
    val index = if (pin.route.path == "/home") 0 else indexOfLast { it.sidebarRoute() == pin.route }
    return traceNavigation(pin.route.path, index) {
        when {
            isEmpty() -> SidebarRule.PIN_UNRESOLVED
            index == lastIndex -> SidebarRule.PIN_CURRENT
            index >= 0 -> {
                subList(index + 1, size).clear()
                if (index == 0) SidebarRule.PIN_HOME else SidebarRule.PIN_RETURN
            }
            else -> {
                val screen = pin.route.open(pin.title, pin.artist) ?: return@traceNavigation SidebarRule.PIN_UNRESOLVED
                val fromHome = size == 1
                DefaultHandler.handle(this, NavIntent.Replace(screen))
                if (fromHome) SidebarRule.PIN_FROM_HOME else SidebarRule.PIN_REPLACE
            }
        }
    }
}

// A visit identifies a specific stack entry, even when several pages have the same route.
// Verify both the index and the instance in case the stack changed while a menu was open.
internal fun MutableList<Screen>.returnToVisit(index: Int, expected: Screen): SidebarRule =
    traceNavigation((expected as? ScreenWrapper)?.route, index) {
        when {
            getOrNull(index) !== expected -> SidebarRule.VISIT_IGNORED
            index == lastIndex -> SidebarRule.VISIT_CURRENT
            else -> {
                subList(index + 1, size).clear()
                SidebarRule.VISIT_RETURN
            }
        }
    }

internal fun MutableList<Screen>.closeVisit(index: Int, expected: Screen): SidebarRule =
    traceNavigation((expected as? ScreenWrapper)?.route, index) {
        if (index <= 0 || getOrNull(index) !== expected) return@traceNavigation SidebarRule.VISIT_IGNORED

        // Only the two neighbors become adjacent. Keep the newer instance unless it duplicates Home.
        val previous = this[index - 1].sidebarRoute()
        if (previous != null && previous == getOrNull(index + 1)?.sidebarRoute()) {
            val start = if (index == 1) index else index - 1
            subList(start, start + 2).clear()
            SidebarRule.VISIT_MERGE
        } else {
            removeAt(index)
            SidebarRule.VISIT_CLOSE
        }
    }
