package com.haooz.nexioui.dropdown

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.material.NexioMaterialLevel
import com.haooz.nexioui.scaffold.Scaffold
import com.haooz.nexioui.theme.NexioTheme
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DropdownViewportTest {
    private val previousMaterial = NexioMaterial.level

    @BeforeTest
    fun disableEffects() {
        NexioMaterial.level = NexioMaterialLevel.None
    }

    @AfterTest
    fun restoreEffects() {
        NexioMaterial.level = previousMaterial
    }

    @Test
    fun popupLastChildCanBeTapped() = runComposeUiTest {
        mainClock.autoAdvance = false
        val show = mutableStateOf(false)
        val selected = mutableListOf<Int>()
        val children = List(6) { index -> DropdownItem("Child $index", onClick = { selected += index }) }
        val entry = DropdownEntry(List(6) { DropdownItem("Parent $it") } + DropdownItem("Range", children = children))
        setContent {
            NexioTheme {
                Scaffold(Modifier.fillMaxSize()) {
                    Box(Modifier.size(120.dp, 48.dp)) {
                        OverlayDropdownPopup(
                            entry = entry,
                            show = show.value,
                            onDismiss = { show.value = false },
                            onDismissFinished = {},
                            maxHeight = null,
                            dropdownColors = DropdownDefaults.dropdownColors(),
                            renderInRootScaffold = true,
                            dragSelectState = remember { DropdownPanelDragSelectState() },
                        )
                    }
                }
            }
        }
        mainClock.advanceTimeBy(80)
        show.value = true
        mainClock.advanceTimeBy(800)
        onNodeWithText("Range").performTouchInput { click() }
        mainClock.advanceTimeBy(800)
        onNodeWithText("Child 5").performTouchInput { click() }
        mainClock.advanceTimeBy(100)
        assertEquals(listOf(5), selected)
    }

    @Test fun tapBelowParent() = selectLast(height = 720)
    @Test fun scrollParentThenSelectLast() = selectLast(height = 360, scrollParent = true)
    @Test fun shortWindow() = selectLast(height = 360)
    @Test fun upwardMenu() = selectLast(height = 360, upward = true)
    @Test fun scrollLongSubmenu() = selectLast(height = 360, count = 12)

    private fun selectLast(height: Int, upward: Boolean = false, count: Int = 4, scrollParent: Boolean = false) = runComposeUiTest {
        mainClock.autoAdvance = false
        val show = mutableStateOf(false)
        val selected = mutableListOf<Int>()
        val rows = if (height > 400 || scrollParent) 9 else 5
        val rangeIndex = if (upward) 0 else rows - 1
        setContent {
            NexioTheme {
                Box(
                    Modifier.size(360.dp, height.dp).testTag("host"),
                    contentAlignment = if (upward) Alignment.BottomEnd else Alignment.TopEnd,
                ) {
                    MorphDropdownMenu(show.value, rememberLayerBackdrop(), expandUpward = upward) {
                        repeat(rows) { i ->
                            if (i == rangeIndex) {
                                MorphDropdownMenuItem(
                                    "Range", summary = "All", modifier = Modifier.testTag("range"),
                                    children = {
                                        repeat(count) { index ->
                                            MorphDropdownMenuItem(
                                                "Item $index", modifier = Modifier.testTag("item$index"),
                                                onClick = { selected += index },
                                            )
                                        }
                                    },
                                )
                            } else {
                                MorphDropdownMenuItem("Parent $i", onClick = { selected += -1 })
                            }
                        }
                    }
                }
            }
        }
        mainClock.advanceTimeBy(800)
        show.value = true
        mainClock.advanceTimeBy(800)
        fun bounds(tag: String) = onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        fun tap(tag: String) = onNodeWithTag(tag, useUnmergedTree = true).performTouchInput { click() }
        val host = bounds("host")
        if (scrollParent) {
            onNodeWithTag("host").performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.25f) }
            mainClock.advanceTimeBy(800)
            assertTrue(selected.isEmpty())
        }
        tap("range")
        mainClock.advanceTimeBy(800)
        if (count > 8) {
            onNodeWithTag("host").performTouchInput {
                swipeUp(startY = height * 0.85f, endY = height * 0.35f)
            }
            mainClock.advanceTimeBy(800)
            assertTrue(selected.isEmpty(), "A scroll must not trigger a selection")
        }
        val tag = if (upward) "item0" else "item${count - 1}"
        val item = bounds(tag)
        assertTrue(item.height > 0f && item.top >= host.top && item.bottom <= host.bottom, "$item outside $host")
        tap(tag)
        mainClock.advanceTimeBy(800)
        assertEquals(listOf(if (upward) 0 else count - 1), selected)
    }
}
