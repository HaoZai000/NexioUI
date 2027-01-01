package com.haooz.nexioui.navstack

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import com.haooz.nexioui.navigationback.LocalNavigationBackOverride
import com.haooz.nexioui.navigationback.NavigationBackState
import org.jetbrains.skia.Bitmap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NavInterruptionTest {
    private class Scene(vararg initial: String) : AutoCloseable {
        val routes = mutableStateListOf(*initial)
        private var direction = NavStackDirection.Push
        private var last: String? = null
        val main = NavTransitionState(if (initial.isEmpty()) 0f else 1f)
        val top = NavTransitionState(1f)
        var travel by mutableStateOf<Float?>(null)
        lateinit var cancel: () -> Unit
        lateinit var commit: () -> Unit
        var predictive = true
        var measures = 0
        var parentFrozen by mutableStateOf(false)
        var parentVisible by mutableStateOf(true)
        var childFrozen = false
        var childVisible = true
        val mounted = mutableSetOf<String>()
        var mounts = 0
        var overlay = false
        private val back = NavigationBackState(
            { travel != null }, { travel }, { travel }, { 1 }, { 0f },
        ) {
            cancel = onBackCancelled
            commit = onBackCompleted
        }
        private var time = 0L
        private val scene = ImageComposeScene(320, 100, density = Density(1f)) {
            CompositionLocalProvider(
                LocalNavigationBackOverride provides back,
                LocalContentFrozen provides parentFrozen,
                LocalPageVisible provides parentVisible,
            ) {
                Box(Modifier.fillMaxSize()) {
                    MainLayerTransition(main, Modifier.layout { measurable, constraints ->
                        measures++
                        val child = measurable.measure(constraints)
                        layout(child.width, child.height) { child.place(0, 0) }
                    }) { Box(Modifier.fillMaxSize().background(Color.Green)) }
                    NexioNavStack(
                        routes = routes, current = routes.lastOrNull(), direction = direction,
                        lastPopped = last, routeKey = { it }, mainTransition = main,
                        transitionState = top, onOverlayActivityChanged = { overlay = it },
                        onBack = { pop() }, predictiveBackEnabled = { predictive },
                    ) { key, route ->
                        childFrozen = LocalContentFrozen.current
                        childVisible = LocalPageVisible.current
                        DisposableEffect(key) {
                            mounts++
                            mounted.add(key)
                            onDispose { mounted.remove(key) }
                        }
                        val color = when (route) {
                            "A" -> Color.Blue
                            "B" -> Color.Red
                            else -> Color.Yellow
                        }
                        Box(Modifier.fillMaxSize().background(color))
                    }
                }
            }
        }

        init { advance(3) }

        fun push(route: String) {
            direction = NavStackDirection.Push
            routes.add(route)
        }

        fun pop() {
            direction = NavStackDirection.Pop
            last = routes.removeAt(routes.lastIndex)
        }

        fun advance(count: Int) {
            repeat(count) { scene.render(time).close(); time += 16_000_000L }
        }

        // 忽略黑幕带来的亮度变化，只统计纯色页面的可见宽度。
        fun pixels(): List<Int> = scene.render(time.also { time += 16_000_000L }).use { image ->
            Bitmap.makeFromImage(image).use { bitmap ->
                val widths = IntArray(4)
                repeat(320) { x ->
                    val pixel = bitmap.getColor(x, 50)
                    val r = (pixel shr 16) and 255
                    val g = (pixel shr 8) and 255
                    val b = pixel and 255
                    when {
                        b > 0 -> widths[0]++
                        r > 0 && g == 0 -> widths[1]++
                        g > 0 && r == 0 -> widths[2]++
                        r > 0 && g > 0 -> widths[3]++
                    }
                }
                widths.toList()
            }
        }

        override fun close() = scene.close()
    }

    @Test fun consecutivePopsKeepTheVisiblePages() = Scene("A", "B").use { s ->
        s.pop()
        s.advance(8)
        val before = s.pixels()
        assertTrue(before[1] in 1..319)
        s.pop()
        val after = s.pixels()
        assertTrue(after[1] > 0 && after[0] > 0, "$before -> $after")
        val rows = List(40) { s.pixels() }
        assertTrue(rows.all { it.sum() == 320 }, rows.toString())
        assertTrue(rows.zipWithNext().all { (a, b) -> b[1] <= a[1] })
        assertEquals(320, rows.last()[2])
        assertTrue(s.mounted.isEmpty() && !s.overlay)
    }

    @Test fun pushWhileEnteringKeepsTheFirstPageInMotion() = Scene().use { s ->
        s.push("A")
        s.advance(7)
        val before = s.pixels()
        assertTrue(before[0] in 1..319)
        s.push("B")
        val after = s.pixels()
        assertTrue(after[2] > 0 && after[0] <= before[0] + 50, "$before -> $after")
        s.advance(45)
        assertEquals(320, s.pixels()[1])
    }

    @Test fun replaceDuringExitKeepsTheOutgoingPixels() = Scene("A", "B").use { s ->
        s.pop()
        s.advance(7)
        val before = s.pixels()
        s.push("C")
        val after = s.pixels()
        assertTrue(after[1] > 0, "$before -> $after")
        s.advance(45)
        assertEquals(320, s.pixels()[3])
        assertEquals(setOf("A", "C"), s.mounted)
    }

    @Test fun sameTopAfterBatchedPopStillRemovesBothKeys() = Scene("A", "B", "A").use { s ->
        s.pop()
        s.pop()
        s.advance(40)
        assertEquals(setOf("A"), s.mounted)
        assertEquals(320, s.pixels()[0])
        s.pop()
        s.advance(40)
        assertTrue(s.mounted.isEmpty())
        assertEquals(0f, s.main.value)
    }

    @Test fun predictiveBackAndMainLayerStayTogether() = Scene("A").use { s ->
        repeat(4) {
            s.travel = 0.01f
            s.advance(2)
            s.travel = 0.5f
            s.advance(2)
            assertEquals(s.top.value, s.main.value, 0.001f)
            val held = s.top.value
            s.advance(4)
            assertEquals(held, s.top.value)
            s.travel = null
            s.cancel()
            s.advance(3)
            assertTrue(s.top.value >= held)
        }
        s.travel = 0.15f
        s.advance(2)
        s.travel = null
        s.commit()
        s.advance(45)
        assertEquals(320, s.pixels()[2])
        assertTrue(s.mounted.isEmpty())
    }

    @Test fun mainParallaxOnlyNeedsPlacement() = Scene().use { s ->
        s.push("A")
        s.advance(4)
        val start = s.measures
        s.advance(22)
        assertEquals(start, s.measures)
    }

    @Test fun reopenDuringExitKeepsTheExistingPage() = Scene("A", "B").use { s ->
        repeat(5) {
            s.pop()
            s.advance(6)
            val before = s.pixels()[1]
            assertTrue(before in 1..319)
            s.push("B")
            val after = s.pixels()[1]
            assertTrue(after in (before - 40)..before, "$before -> $after")
            s.advance(5)
            assertTrue(s.pixels()[1] > after)
        }
        s.advance(45)
        assertEquals(2, s.mounts)
        assertEquals(320, s.pixels()[1])
    }

    @Test fun regrabWhilePreviousPageExitsOnlyMovesTheNewTop() = Scene("A", "B").use { s ->
        s.pop()
        s.advance(7)
        s.travel = 0.28f
        s.advance(2)
        val exiting = s.pixels()[1]
        assertTrue(exiting > 0)
        s.advance(24)
        assertEquals(0, s.pixels()[1])
        assertEquals(0.72f, s.main.value, 0.001f)
        assertEquals(s.main.value, s.top.value)
        s.travel = null
        s.cancel()
        s.advance(45)
        assertEquals(320, s.pixels()[0])
    }

    @Test fun oldGestureCannotPopANewlyPushedPage() = Scene("A").use { s ->
        s.travel = 0.2f
        s.advance(3)
        s.push("B")
        s.advance(4)
        s.travel = 0.4f
        s.advance(2)
        s.travel = null
        s.commit()
        s.advance(45)
        assertEquals(listOf("A", "B"), s.routes.toList())
        assertEquals(320, s.pixels()[1])
    }

    @Test fun predictiveDisabledAndZeroTravelDoNotStopTheEntrance() = Scene().use { s ->
        s.push("A")
        s.advance(8)
        val start = s.main.value
        s.travel = 0f
        s.advance(3)
        assertTrue(s.main.value > start)
        s.predictive = false
        s.travel = 0.8f
        s.advance(3)
        s.travel = null
        s.cancel()
        s.advance(40)
        assertEquals(320, s.pixels()[0])
        s.commit()
        s.advance(40)
        assertTrue(s.mounted.isEmpty())
    }

    @Test fun fastMixedNavigationLeavesNoOrphanedLayers() = Scene("A").use { s ->
        val random = kotlin.random.Random(42)
        repeat(60) {
            if (s.routes.size == 1 || (s.routes.size < 5 && random.nextBoolean())) {
                s.push(if (s.routes.last() == "A") "B" else "A")
            } else {
                s.pop()
            }
            repeat(random.nextInt(1, 6)) {
                val widths = s.pixels()
                assertEquals(320, widths.sum(), widths.toString())
            }
        }
        while (s.routes.size > 1) s.pop()
        s.advance(50)
        assertEquals(setOf("A"), s.mounted)
        assertEquals(320, s.pixels()[0])
        s.pop()
        s.advance(40)
        assertTrue(s.mounted.isEmpty() && !s.overlay)
        assertEquals(320, s.pixels()[2])
    }

    @Test fun commitBeforeRecompositionCannotRemoveTheNewPage() = Scene("A").use { s ->
        s.travel = 0.2f
        s.advance(3)
        s.push("B")
        s.travel = null
        s.commit()
        s.advance(45)
        assertEquals(listOf("A", "B"), s.routes.toList())
        assertEquals(320, s.pixels()[1])
    }

    @Test fun nestedStackHonorsParentAnimationAndVisibility() = Scene("A").use { s ->
        s.parentFrozen = true
        s.advance(2)
        assertTrue(s.childFrozen)
        s.parentVisible = false
        s.advance(2)
        assertTrue(!s.childVisible)
        s.parentFrozen = false
        s.parentVisible = true
        s.advance(2)
        assertTrue(s.childVisible && !s.childFrozen)
    }
}
