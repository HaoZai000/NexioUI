package com.haooz.nexioui.navstack

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.v2.runComposeUiTest
import com.haooz.nexioui.navigationback.BackDispatcher
import com.haooz.nexioui.navigationback.NavigationBackHandlerFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 在窗口上投递实际触摸，退出必须由控件触发，不能直接调用路由器模拟点击。 */
@OptIn(ExperimentalTestApi::class)
class NavExitInputTest {
    private class Scene(val ui: ComposeUiTest, nested: Boolean, val childBack: Boolean = false) {
        val routes = mutableStateListOf<String>().apply {
            if (nested) add("A")
            add("B")
        }
        val top = NavTransitionState(1f)
        val main = NavTransitionState(1f)
        var next = "B"
        var mounts = 0
        var exits = 0
        var dragged = 0f
        var staleBacks = 0
        var overlay = false

        @Composable
        private fun Source() {
            Box(
                Modifier.fillMaxSize().background(Color.Blue)
                    .draggable(rememberDraggableState { dragged += it }, Orientation.Vertical)
                    .clickable { routes.add(next) }
            )
        }

        init {
            ui.mainClock.autoAdvance = false
            ui.setContent {
                Box(Modifier.fillMaxSize().testTag("window")) {
                    MainLayerTransition(main) { Source() }
                    NexioNavStack(
                        routes, routes.lastOrNull(), if (exits == 0) NavStackDirection.Push else NavStackDirection.Pop,
                        lastPopped = "B", routeKey = { it }, mainTransition = main, transitionState = top,
                        onOverlayActivityChanged = { overlay = it },
                        onBack = { routes.removeAt(routes.lastIndex) },
                    ) { key, _ ->
                        if (key == "A") {
                            Source()
                        } else {
                            if (childBack) NavigationBackHandlerFor(true, { staleBacks++ }, {})
                            DisposableEffect(key) {
                                mounts++
                                onDispose {}
                            }
                            Box(Modifier.fillMaxSize().background(Color.Red).clickable {
                                exits++
                                routes.removeAt(routes.lastIndex)
                            })
                        }
                    }
                }
            }
            advance(48)
        }

        fun advance(ms: Long) {
            ui.mainClock.advanceTimeBy(ms)
            ui.waitForIdle()
        }

        fun tap(x: Float) = ui.onNodeWithTag("window").performTouchInput {
            click(Offset(width * x, centerY))
        }

        fun startExit() {
            tap(0.5f)
            advance(128)
            assertEquals(1, exits)
            assertTrue(overlay && top.value in 0.01f..0.99f)
        }
    }

    private fun reopen(nested: Boolean) = runComposeUiTest {
        with(Scene(this, nested)) {
            repeat(3) {
                tap(0.5f)
                advance(144)
                assertEquals(it + 1, exits)
                val before = top.value
                assertTrue(overlay && before in 0.01f..0.99f)
                tap(0.08f)
                advance(64)
                assertEquals("B", routes.lastOrNull())
                assertTrue(top.value > before)
                assertEquals(1, mounts)
                advance(680)
            }
        }
    }

    @Test fun reopenFromMain() = reopen(false)
    @Test fun reopenFromNestedPage() = reopen(true)

    @Test fun tapDifferentEntryDuringExit() = runComposeUiTest {
        with(Scene(this, true)) {
            startExit()
            next = "C"
            tap(0.08f)
            advance(48)
            assertEquals(listOf("A", "C"), routes.toList())
            assertTrue(top.value in 0.001f..0.99f)
            advance(700)
            assertEquals(1f, top.value)
            assertEquals(1, exits)
        }
    }

    private fun drag(nested: Boolean) = runComposeUiTest {
        with(Scene(this, nested)) {
            startExit()
            onNodeWithTag("window").performTouchInput {
                swipe(Offset(width * 0.08f, height * 0.8f), Offset(width * 0.08f, height * 0.2f), 80L)
            }
            assertTrue(dragged < -1f, "滑动未交给下层页面")
            assertEquals(1, exits)
        }
    }

    @Test fun dragMainDuringExit() = drag(false)
    @Test fun dragNestedPageDuringExit() = drag(true)

    @Test fun exitingPageCannotInterceptTheNextBack() = runComposeUiTest {
        with(Scene(this, true, childBack = true)) {
            startExit()
            runOnIdle { assertTrue(BackDispatcher.dispatch()) }
            advance(450)
            assertEquals(0, staleBacks)
            assertTrue(routes.isEmpty() && !overlay)
        }
    }
}
