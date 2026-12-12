package com.lalilu.navigation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavBackStack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

class AppRouterTest {
    private object Root : Screen {
        @Composable override fun Content() = Unit
    }

    private object Detail : Screen {
        @Composable override fun Content() = Unit
    }

    @Test
    fun wrappingAnotherVisitDoesNotChangeExistingArguments() {
        val first = ScreenWrapper(Detail, mutableMapOf("id" to "one", "filter" to "all"), "/detail")
        val next = assertIs<ScreenWrapper>(first.wrapWith(mapOf("id" to "two"), route = "/alias"))
        assertEquals("/detail", first.route)
        assertEquals("one", first.metadata["id"])
        assertEquals("/alias", next.route)
        assertEquals("two", next.metadata["id"])
        assertEquals("all", next.metadata["filter"])
        assertSame(Detail, next.actualScreen())
        assertEquals("/detail", assertIs<ScreenWrapper>(first.wrapWith(mapOf("id" to "three"))).route)
        assertEquals("one", first.metadata["id"])
    }

    @Test
    fun singleInstanceComparesPageTypesInsideWrappers() {
        val root = ScreenWrapper(Root, route = "/home")
        val stack = NavBackStack<Screen>(root)
        val detail = ScreenWrapper(Detail, route = "/detail")
        val jump = NavIntent.Jump(detail, mapOf(NavIntent.SINGLE_INSTANCE to true))
        assertSame(jump, DefaultSingleInstanceInterceptor.intercept(stack, jump))
        stack.add(detail.copy())
        val replacement = assertIs<NavIntent.Replace>(DefaultSingleInstanceInterceptor.intercept(stack, jump))
        assertSame(detail, replacement.screen)
    }

    @Test
    fun replaceAndPopKeepOriginalRoot() {
        val root = ScreenWrapper(Root, route = "/home")
        val stack = NavBackStack<Screen>(root)
        DefaultHandler.handle(stack, NavIntent.Pop)
        assertSame(root, stack.single())
        DefaultHandler.handle(stack, NavIntent.Replace(Detail))
        assertSame(root, stack.first())
        assertSame(Detail, stack[1])
        DefaultHandler.handle(stack, NavIntent.Replace(root.copy(metadata = mutableMapOf("source" to "link"))))
        assertSame(root, stack.single())
    }
}
