package com.lalilu.lmusic.screen

import androidx.compose.runtime.Composable
import com.lalilu.lalbum.screen.AlbumDetailScreen
import com.lalilu.lartist.screen.ArtistDetailScreen
import com.lalilu.lhome.screen.SongDetailScreen
import com.lalilu.lplaylist.screen.PlaylistDetailScreen
import com.lalilu.navigation.ScreenInfo
import com.lalilu.navigation.ScreenInfoFactory
import com.lalilu.navigation.screenCoverFrom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.runBlocking
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.error.InstanceCreationException
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SidebarCoverTest {
    private val pages = listOf<ScreenInfoFactory>(
        AlbumDetailScreen("album"),
        ArtistDetailScreen("artist"),
        SongDetailScreen("song"),
        PlaylistDetailScreen("playlist"),
    )

    @Test fun detailCoversAreOptionalWithOrWithoutAContainer() = runBlocking {
        pages.forEach { assertNull(it.provideScreenCover()!!.single()) }
        startKoin { }
        try {
            pages.forEach { assertNull(it.provideScreenCover()!!.single()) }
        } finally {
            stopKoin()
        }
    }

    @Test fun lookupIsLazyAndAlreadyAvailableModelsSkipIt() = runBlocking {
        val cover = screenCoverFrom<String> { flowOf(it) }
        var created = false
        val repository = module {
            single {
                created = true
                "resolved"
            }
        }
        startKoin { modules(repository) }
        try {
            assertEquals("snapshot", screenCoverFrom<String>("snapshot") { error("unexpected lookup") }.single())
            assertEquals(false, created)
            assertEquals("resolved", cover.single())
        } finally {
            stopKoin()
        }
    }

    @Test fun emptySourcesAndProviderFailuresFallBackToTheIcon() = runBlocking {
        assertNull(factory { error("provider") }.sidebarCover())
        assertNull(factory { emptyFlow() }.sidebarCover()!!.single())
        assertNull(factory { flow { error("query") } }.sidebarCover()!!.single())
    }

    @Test fun brokenRegistrationRemainsAnErrorUntilTheSidebarHandlesIt() = runBlocking {
        val repository = module { single<String> { error("creation failed") } }
        startKoin { modules(repository) }
        try {
            val page = factory { screenCoverFrom<String> { flowOf(it) } }
            assertFailsWith<InstanceCreationException> { page.provideScreenCover()!!.single() }
            assertNull(page.sidebarCover()!!.single())
        } finally {
            stopKoin()
        }
    }

    @Test fun cancellationAndFatalErrorsAreNotConvertedToMissingCovers() {
        assertFailsWith<CancellationException> { factory { throw CancellationException() }.sidebarCover() }
        assertFailsWith<CancellationException> {
            runBlocking { factory { flow { throw CancellationException() } }.sidebarCover()!!.single() }
        }
        assertFailsWith<AssertionError> {
            runBlocking { factory { flow { throw AssertionError() } }.sidebarCover()!!.single() }
        }
    }

    private fun factory(provide: () -> Flow<Any?>) = object : ScreenInfoFactory {
        @Composable override fun provideScreenInfo(): ScreenInfo = error("unused")
        override fun provideScreenCover() = provide()
    }
}
