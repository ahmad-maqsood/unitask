package com.example.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity

/**
 * Keeps the swipes of a long scrolling page away from the bottom sheet that holds it.
 *
 * Without this, a downward swipe that reaches the top of the page is handed to the sheet, which starts
 * to drag and settle while the page is still scrolling or stretching, so the whole page shakes. Whatever
 * the page did not use is consumed here instead. The sheet can still be closed with its drag handle,
 * a tap outside it, or Back. A page short enough not to scroll keeps swipe-to-close.
 *
 * Put it with Modifier.nestedScroll before the page's verticalScroll.
 */
internal class SheetScrollLock(private val scrollState: ScrollState) : NestedScrollConnection {

    private val pageScrolls: Boolean
        get() = scrollState.maxValue > 0 && scrollState.maxValue != Int.MAX_VALUE

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (pageScrolls) Offset(0f, available.y) else Offset.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        if (pageScrolls) Velocity(0f, available.y) else Velocity.Zero
}
