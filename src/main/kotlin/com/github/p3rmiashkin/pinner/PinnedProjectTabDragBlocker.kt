package com.github.p3rmiashkin.pinner

import com.intellij.openapi.util.Weighted
import com.intellij.ui.tabs.TabInfo
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent

internal class PinnedProjectTabDragBlocker(
    private val infoAt: (MouseEvent) -> TabInfo?,
    private val isPinned: (TabInfo) -> Boolean,
) : MouseAdapter(), Weighted {
    private var pressedInfo: TabInfo? = null

    override fun getWeight(): Double = 1.0

    override fun mousePressed(e: MouseEvent) {
        pressedInfo = if (e.button == MouseEvent.BUTTON1) {
            infoAt(e)
        }
        else {
            null
        }
    }

    override fun mouseDragged(e: MouseEvent) {
        val source = pressedInfo ?: return
        if (isPinned(source)) {
            e.consume()
            return
        }

        val target = infoAt(e) ?: return
        if (target != source && isPinned(target)) {
            e.consume()
        }
    }

    override fun mouseReleased(e: MouseEvent) {
        pressedInfo = null
    }
}
