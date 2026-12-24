package ph.jiln.attendance.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Keeps the scroll position of top-level screens for as long as the app UI
 * lives, keyed by a screen name. AppRoot provides one instance so that
 * returning to a screen — after Back from a preview (pushed route) or after
 * switching bottom tabs — lands exactly where the user left it instead of at
 * the top. The state lives outside the screen composable, so it survives the
 * screen being disposed and rebuilt while another route or tab is on top.
 */
class ScrollMemory {

    private val verticalScrolls = mutableMapOf<String, ScrollState>()
    private val lazyLists = mutableMapOf<String, LazyListState>()

    fun verticalScroll(key: String): ScrollState =
        verticalScrolls.getOrPut(key) { ScrollState(0) }

    fun lazyList(key: String): LazyListState =
        lazyLists.getOrPut(key) { LazyListState() }
}

/** Provided by AppRoot; null outside it (previews, tests) falls back to a local state. */
val LocalScrollMemory = staticCompositionLocalOf<ScrollMemory?> { null }

/**
 * Like [rememberScrollState], but the position is remembered by AppRoot under
 * [key] so it is restored when the screen comes back.
 */
@Composable
fun rememberScreenScrollState(key: String): ScrollState {
    val memory = LocalScrollMemory.current
    return if (memory != null) memory.verticalScroll(key) else rememberScrollState()
}

/**
 * Like [rememberLazyListState], but the position is remembered by AppRoot
 * under [key] so it is restored when the screen comes back.
 */
@Composable
fun rememberScreenLazyListState(key: String): LazyListState {
    val memory = LocalScrollMemory.current
    return if (memory != null) memory.lazyList(key) else rememberLazyListState()
}
