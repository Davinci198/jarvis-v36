package com.jarvis.iptv.ui.im

import org.junit.Assert.assertEquals
import org.junit.Test

class ImBackNavigationTest {
    @Test
    fun backFromMainScreenOpensMenuInsteadOfExiting() {
        assertEquals(
            ImBackAction.OpenMenu,
            ImBackNavigation.decide(route = ImRoute.LIVE),
        )
    }

    @Test
    fun backFromTopLevelRoutesOpensMenuInsteadOfJumpingToLive() {
        val routes = listOf(
            ImRoute.HOME,
            ImRoute.LIVE,
            ImRoute.GUIDE,
            ImRoute.MOVIES,
            ImRoute.SERIES,
            ImRoute.FAVORITES,
            ImRoute.HISTORY,
            ImRoute.HIDDEN,
            ImRoute.SEARCH,
            ImRoute.PLAYLISTS,
            ImRoute.SETTINGS,
        )
        routes.forEach { route ->
            assertEquals(
                "route=$route",
                ImBackAction.OpenMenu,
                ImBackNavigation.decide(route = route),
            )
        }
    }

    @Test
    fun backClosesMenuBeforeHandlingScreen() {
        assertEquals(
            ImBackAction.CloseMenu,
            ImBackNavigation.decide(
                menuOpen = true,
                showingPlayer = true,
                route = ImRoute.MOVIES,
            ),
        )
    }

    @Test
    fun backClosesPlayerOrStopsMultiScreen() {
        assertEquals(
            ImBackAction.ClosePlayer,
            ImBackNavigation.decide(showingPlayer = true, route = ImRoute.MOVIES),
        )
        assertEquals(
            ImBackAction.StopMultiScreen,
            ImBackNavigation.decide(
                showingPlayer = true,
                multiScreenActive = true,
                route = ImRoute.MOVIES,
            ),
        )
    }

    @Test
    fun backClosesOverlaysBeforeOpeningMenu() {
        assertEquals(
            ImBackAction.CloseSettingsPin,
            ImBackNavigation.decide(settingsPinOpen = true, route = ImRoute.SETTINGS),
        )
        assertEquals(
            ImBackAction.CloseQuickSeries,
            ImBackNavigation.decide(quickSeriesOpen = true, route = ImRoute.SERIES),
        )
        assertEquals(
            ImBackAction.CloseDetail,
            ImBackNavigation.decide(detailOpen = true, route = ImRoute.MOVIES),
        )
        assertEquals(
            ImBackAction.CloseSeriesDetail,
            ImBackNavigation.decide(seriesDetailOpen = true, route = ImRoute.SERIES),
        )
    }

    @Test
    fun backFromCustomCategoryReturnsToOriginRouteOrLiveFallback() {
        assertEquals(
            ImBackAction.Navigate(ImRoute.MOVIES),
            ImBackNavigation.decide(
                route = ImRoute.CATEGORY,
                categoryReturnRoute = ImRoute.MOVIES,
            ),
        )
        assertEquals(
            ImBackAction.Navigate(ImRoute.LIVE),
            ImBackNavigation.decide(
                route = ImRoute.CATEGORY,
                categoryReturnRoute = null,
            ),
        )
        assertEquals(
            ImBackAction.Navigate(ImRoute.LIVE),
            ImBackNavigation.decide(
                route = ImRoute.CATEGORY,
                categoryReturnRoute = ImRoute.CATEGORY,
            ),
        )
    }
}
