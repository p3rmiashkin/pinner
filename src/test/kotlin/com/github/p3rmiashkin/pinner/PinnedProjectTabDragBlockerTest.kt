package com.github.p3rmiashkin.pinner

import com.intellij.ui.tabs.TabInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.event.MouseEvent
import javax.swing.JPanel

class PinnedProjectTabDragBlockerTest {
    private val pinnedInfo = TabInfo(JPanel())
    private val otherInfo = TabInfo(JPanel())

    @Test
    fun `drag after left press on pinned tab is consumed`() {
        val blocker = PinnedProjectTabDragBlocker(
            infoAt = { pinnedInfo },
            isPinned = { it == pinnedInfo },
        )

        blocker.mousePressed(mouseEvent(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1))
        val drag = mouseEvent(MouseEvent.MOUSE_DRAGGED, MouseEvent.NOBUTTON)
        blocker.mouseDragged(drag)

        assertTrue(drag.isConsumed)
    }

    @Test
    fun `drag after left press on non-pinned tab is not consumed`() {
        val blocker = PinnedProjectTabDragBlocker(
            infoAt = { otherInfo },
            isPinned = { it == pinnedInfo },
        )

        blocker.mousePressed(mouseEvent(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1))
        val drag = mouseEvent(MouseEvent.MOUSE_DRAGGED, MouseEvent.NOBUTTON)
        blocker.mouseDragged(drag)

        assertFalse(drag.isConsumed)
    }

    @Test
    fun `dragging non-pinned tab over pinned tab is consumed`() {
        val blocker = PinnedProjectTabDragBlocker(
            infoAt = { event ->
                if (event.id == MouseEvent.MOUSE_PRESSED) otherInfo else pinnedInfo
            },
            isPinned = { it == pinnedInfo },
        )

        blocker.mousePressed(mouseEvent(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1))
        val drag = mouseEvent(MouseEvent.MOUSE_DRAGGED, MouseEvent.NOBUTTON)
        blocker.mouseDragged(drag)

        assertTrue(drag.isConsumed)
    }

    @Test
    fun `drag after non-left press on pinned tab is not consumed`() {
        val blocker = PinnedProjectTabDragBlocker(
            infoAt = { pinnedInfo },
            isPinned = { it == pinnedInfo },
        )

        blocker.mousePressed(mouseEvent(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON3))
        val drag = mouseEvent(MouseEvent.MOUSE_DRAGGED, MouseEvent.NOBUTTON)
        blocker.mouseDragged(drag)

        assertFalse(drag.isConsumed)
    }

    @Test
    fun `release clears remembered pinned tab`() {
        val blocker = PinnedProjectTabDragBlocker(
            infoAt = { pinnedInfo },
            isPinned = { it == pinnedInfo },
        )

        blocker.mousePressed(mouseEvent(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1))
        blocker.mouseReleased(mouseEvent(MouseEvent.MOUSE_RELEASED, MouseEvent.BUTTON1))
        val drag = mouseEvent(MouseEvent.MOUSE_DRAGGED, MouseEvent.NOBUTTON)
        blocker.mouseDragged(drag)

        assertFalse(drag.isConsumed)
    }

    @Test
    fun `drag is not consumed if pressed tab becomes unpinned`() {
        var pinned = true
        val blocker = PinnedProjectTabDragBlocker(
            infoAt = { pinnedInfo },
            isPinned = { it == pinnedInfo && pinned },
        )

        blocker.mousePressed(mouseEvent(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1))
        pinned = false
        val drag = mouseEvent(MouseEvent.MOUSE_DRAGGED, MouseEvent.NOBUTTON)
        blocker.mouseDragged(drag)

        assertFalse(drag.isConsumed)
    }

    private fun mouseEvent(id: Int, button: Int): MouseEvent {
        return MouseEvent(
            JPanel(),
            id,
            System.currentTimeMillis(),
            0,
            1,
            1,
            1,
            false,
            button,
        )
    }
}
