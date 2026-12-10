package io.github.pylypenko99.anitube

import androidx.media3.common.Player
import io.github.pylypenko99.anitube.player.PlaybackLoadState
import io.github.pylypenko99.anitube.player.PlayerUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerUiStateTest {

    private fun baseState() = PlayerUiState(
        animeTitle = "Test",
        episodeIndex = 0,
        episodes = emptyList(),
    )

    @Test
    fun `keepScreenOn is true while loading`() {
        val state = baseState().copy(
            loadState = PlaybackLoadState.Loading,
            isPlaying = false,
            playWhenReady = false,
            playbackState = Player.STATE_IDLE,
        )
        assertTrue(state.keepScreenOn)
    }

    @Test
    fun `keepScreenOn is true while playing`() {
        val state = baseState().copy(
            loadState = PlaybackLoadState.Ready,
            isPlaying = true,
            playWhenReady = true,
            playbackState = Player.STATE_READY,
        )
        assertTrue(state.keepScreenOn)
    }

    @Test
    fun `keepScreenOn is true while buffering with playWhenReady`() {
        val state = baseState().copy(
            loadState = PlaybackLoadState.Ready,
            isPlaying = false,
            playWhenReady = true,
            playbackState = Player.STATE_BUFFERING,
        )
        assertTrue(state.keepScreenOn)
    }

    @Test
    fun `keepScreenOn is false when paused`() {
        val state = baseState().copy(
            loadState = PlaybackLoadState.Ready,
            isPlaying = false,
            playWhenReady = false,
            playbackState = Player.STATE_READY,
        )
        assertFalse(state.keepScreenOn)
    }

    @Test
    fun `keepScreenOn is true during autoplay countdown`() {
        val state = baseState().copy(
            loadState = PlaybackLoadState.Ready,
            isPlaying = false,
            playWhenReady = true,
            playbackState = Player.STATE_ENDED,
            autoplayCountdownSec = 4,
        )
        assertTrue(state.keepScreenOn)
    }

    @Test
    fun `keepScreenOn is false when ended without countdown`() {
        val state = baseState().copy(
            loadState = PlaybackLoadState.Ready,
            isPlaying = false,
            playWhenReady = true,
            playbackState = Player.STATE_ENDED,
            autoplayCountdownSec = null,
        )
        assertFalse(state.keepScreenOn)
    }

    @Test
    fun `keepScreenOn is false when failed`() {
        val state = baseState().copy(
            loadState = PlaybackLoadState.Failed("error"),
            isPlaying = false,
            playWhenReady = false,
            playbackState = Player.STATE_IDLE,
        )
        assertFalse(state.keepScreenOn)
    }
}
