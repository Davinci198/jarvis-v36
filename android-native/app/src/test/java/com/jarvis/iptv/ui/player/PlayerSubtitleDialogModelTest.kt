package com.jarvis.iptv.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSubtitleDialogModelTest {
    private fun rows(
        embedded: List<String> = listOf("Română (stream)", "Engleză (stream)"),
        external: String? = "Română (descărcată)",
        externalSelected: Boolean = false,
        selectedEmbeddedIndex: Int = -1,
        allowSearch: Boolean = true,
    ) = buildSubtitleMenuRows(
        offLabel = "Oprite",
        embeddedLabels = embedded,
        externalLabel = external,
        externalSelected = externalSelected,
        selectedEmbeddedIndex = selectedEmbeddedIndex,
        searchLabel = "Caută subtitrare…",
        allowSearch = allowSearch,
        delayIncreaseLabel = "Întârzie +0.5 s",
        delayDecreaseLabel = "Avansează −0.5 s",
        delayResetLabel = "Resetează întârzierea",
    )

    @Test
    fun menuContainsOffEmbeddedExternalSearchAndDelayRowsInOrder() {
        val result = rows()
        assertEquals(
            listOf(
                SubtitleMenuAction.OFF,
                SubtitleMenuAction.EMBEDDED,
                SubtitleMenuAction.EMBEDDED,
                SubtitleMenuAction.EXTERNAL,
                SubtitleMenuAction.SEARCH,
                SubtitleMenuAction.DELAY,
                SubtitleMenuAction.ADVANCE,
                SubtitleMenuAction.RESET,
            ),
            result.map { it.action },
        )
        assertEquals(listOf(0, 1), result.filter { it.action == SubtitleMenuAction.EMBEDDED }.map { it.embeddedIndex })
        assertTrue(result.first().selected)
    }

    @Test
    fun selectionFlagsFollowCurrentTrack() {
        val embedded = rows(selectedEmbeddedIndex = 1)
        assertTrue(embedded[2].selected)
        assertEquals(false, embedded.first().selected)
        assertEquals(false, embedded.first { it.action == SubtitleMenuAction.EXTERNAL }.selected)

        val external = rows(externalSelected = true)
        assertTrue(external.first { it.action == SubtitleMenuAction.EXTERNAL }.selected)
        assertEquals(false, external.first().selected)
    }

    @Test
    fun liveOmitsSearchAndExternalWhenNotAttached() {
        val live = rows(embedded = listOf("Română (stream)"), external = null, allowSearch = false)
        assertTrue(live.none { it.action == SubtitleMenuAction.SEARCH })
        assertTrue(live.none { it.action == SubtitleMenuAction.EXTERNAL })
        assertEquals(
            listOf(
                SubtitleMenuAction.OFF,
                SubtitleMenuAction.EMBEDDED,
                SubtitleMenuAction.DELAY,
                SubtitleMenuAction.ADVANCE,
                SubtitleMenuAction.RESET,
            ),
            live.map { it.action },
        )
    }
}
