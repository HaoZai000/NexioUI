package com.haooz.nexioui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 四页各自的外框：宽屏左右 24dp、窄屏 16dp，底部让出悬浮底栏。 */
@Composable
private fun GalleryPage(
    wide: Boolean,
    startInset: Dp,
    topInset: Dp,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        state = rememberLazyListState(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = startInset,
            end = if (wide) 24.dp else 16.dp,
            top = topInset,
            bottom = 108.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 12.dp),
        content = content,
    )
}


/** 第 1 页：库信息 + 材质档。 */
@Composable
internal fun OverviewPage(
    wide: Boolean,
    startInset: Dp,
    topInset: Dp,
    materialGroup: GalleryGroup?,
    dark: Boolean,
    onDarkChange: (Boolean) -> Unit,
) {
    GalleryPage(wide, startInset, topInset) {
        item { HeroCard(dark = dark, onDarkChange = onDarkChange) }
        materialGroup?.let { group -> item { GroupView(group) } }
    }
}

/** 第 2 页：控件本体。 */
@Composable
internal fun ComponentsPage(wide: Boolean, startInset: Dp, topInset: Dp, groups: List<GalleryGroup>) {
    GalleryPage(wide, startInset, topInset) {
        items(groups) { group -> GroupView(group) }
        item { FooterCard() }
    }
}

/** 第 3 页：对话框与底部弹层。 */
@Composable
internal fun OverlayPage(wide: Boolean, startInset: Dp, topInset: Dp, groups: List<GalleryGroup>) {
    GalleryPage(wide, startInset, topInset) {
        items(groups) { group -> GroupView(group) }
    }
}
