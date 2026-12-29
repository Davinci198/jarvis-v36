package com.jarvis.iptv.ui.im

internal sealed interface ImBackAction {
    data object CloseMenu : ImBackAction
    data object ClosePlayer : ImBackAction
    data object StopMultiScreen : ImBackAction
    data object CloseSettingsPin : ImBackAction
    data object CloseQuickSeries : ImBackAction
    data object CloseDetail : ImBackAction
    data object CloseSeriesDetail : ImBackAction
    data object OpenMenu : ImBackAction
    data class Navigate(val route: ImRoute) : ImBackAction
}

internal object ImBackNavigation {
    fun decide(
        menuOpen: Boolean = false,
        showingPlayer: Boolean = false,
        multiScreenActive: Boolean = false,
        settingsPinOpen: Boolean = false,
        quickSeriesOpen: Boolean = false,
        detailOpen: Boolean = false,
        seriesDetailOpen: Boolean = false,
        route: ImRoute = ImRoute.LIVE,
        categoryReturnRoute: ImRoute? = null,
    ): ImBackAction = when {
        menuOpen -> ImBackAction.CloseMenu
        showingPlayer -> if (multiScreenActive) {
            ImBackAction.StopMultiScreen
        } else {
            ImBackAction.ClosePlayer
        }
        settingsPinOpen -> ImBackAction.CloseSettingsPin
        quickSeriesOpen -> ImBackAction.CloseQuickSeries
        detailOpen -> ImBackAction.CloseDetail
        seriesDetailOpen -> ImBackAction.CloseSeriesDetail
        route == ImRoute.CATEGORY -> ImBackAction.Navigate(
            categoryReturnRoute?.takeIf { it != ImRoute.CATEGORY } ?: ImRoute.LIVE,
        )
        else -> ImBackAction.OpenMenu
    }
}
