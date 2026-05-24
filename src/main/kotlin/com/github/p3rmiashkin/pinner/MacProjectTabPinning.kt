package com.github.p3rmiashkin.pinner

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionPlaces
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.RoamingType
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectCloseListener
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.util.SystemInfoRt
import com.intellij.openapi.wm.IdeFrame
import com.intellij.openapi.wm.IdeGlassPaneUtil
import com.intellij.openapi.wm.WindowManager
import com.intellij.ui.tabs.impl.JBTabsImpl
import com.intellij.util.concurrency.AppExecutorUtil
import java.awt.Component
import java.awt.Container
import java.awt.Window
import java.util.concurrent.TimeUnit
import javax.swing.JFrame
import javax.swing.SwingUtilities

private val LOG = logger<MacProjectTabPinningService>()
private const val REORDER_DELAY_MS = 750L
private const val WINDOW_TABS_COMPONENT_CLASS = "com.intellij.ui.mac.WindowTabsComponent"
private const val PINNER_INSTALLED_KEY = "com.github.p3rmiashkin.pinner.installed"
private const val PINNER_ORIGINAL_POPUP_KEY = "com.github.p3rmiashkin.pinner.originalPopup"
private const val PINNER_DRAG_BLOCKER_INSTALLED_KEY = "com.github.p3rmiashkin.pinner.dragBlockerInstalled"

class MacPinnedProjectTabActivity : ProjectActivity {
    override suspend fun execute(project: Project) {
        MacProjectTabPinningService.getInstance().installAndSchedule(project)
    }
}

class MacPinnedProjectTabCloseListener : ProjectCloseListener {
    override fun projectClosed(project: Project) {
        if (!ApplicationManager.getApplication().isExitInProgress) {
            MacProjectTabPinningService.getInstance().unpin(project)
        }
    }
}

@Service(Service.Level.APP)
@State(name = "MacProjectTabPinning", storages = [Storage(value = "mac.project.tab.pinning.xml", roamingType = RoamingType.DISABLED)])
class MacProjectTabPinningService : SimplePersistentStateComponent<MacProjectTabPinningService.State>(State()) {
    class State : BaseState() {
        var pinnedProjectLocationHash: String? by string()
    }

    fun installAndSchedule(project: Project) {
        if (!isSupported()) {
            return
        }

        scheduleTabBarPatch()
        scheduleOpenedProjectReorder(project)
    }

    fun isPinned(project: Project): Boolean = state.pinnedProjectLocationHash == project.locationHash

    fun pinToEnd(project: Project) {
        if (!isSupported()) {
            return
        }

        state.pinnedProjectLocationHash = project.locationHash
        val frame = WindowManager.getInstance().getIdeFrame(project) ?: return
        moveFrameToEnd(frame)
        scheduleTabBarPatch()
    }

    fun unpin(project: Project) {
        if (isPinned(project)) {
            state.pinnedProjectLocationHash = null
            NativeMacTabs.refreshIdeTabBars()
            scheduleTabBarPatch()
        }
    }

    private fun isSupported(): Boolean = SystemInfoRt.isMac && NativeMacTabs.isAvailable()

    private fun scheduleOpenedProjectReorder(project: Project) {
        if (state.pinnedProjectLocationHash == null) {
            return
        }

        AppExecutorUtil.getAppScheduledExecutorService().schedule(
            {
                ApplicationManager.getApplication().invokeLater {
                    reorderOpenedProject(project)
                    patchOpenTabBars()
                }
            },
            REORDER_DELAY_MS,
            TimeUnit.MILLISECONDS,
        )
    }

    private fun scheduleTabBarPatch() {
        ApplicationManager.getApplication().invokeLater {
            patchOpenTabBars()
        }
        AppExecutorUtil.getAppScheduledExecutorService().schedule(
            {
                ApplicationManager.getApplication().invokeLater {
                    patchOpenTabBars()
                }
            },
            REORDER_DELAY_MS,
            TimeUnit.MILLISECONDS,
        )
    }

    private fun patchOpenTabBars() {
        if (!isSupported()) {
            return
        }

        findWindowTabsComponents().forEach { tabs ->
            installPopupGroup(tabs)
            installDragBlocker(tabs)
            updateTabIcons(tabs)
        }
    }

    private fun installPopupGroup(tabs: JBTabsImpl) {
        if (tabs.getClientProperty(PINNER_INSTALLED_KEY) == true) {
            return
        }

        val originalPopup = tabs.popupGroup
        tabs.putClientProperty(PINNER_ORIGINAL_POPUP_KEY, originalPopup)
        tabs.putClientProperty(PINNER_INSTALLED_KEY, true)
        tabs.setPopupGroup(
            object : DefaultActionGroup(), DumbAware {
                private val pinAction = PinProjectTabAction(this@MacProjectTabPinningService, tabs)

                override fun getChildren(e: AnActionEvent?): Array<AnAction> {
                    val originalChildren = originalPopup?.getChildren(e) ?: emptyArray()
                    return arrayOf(pinAction, *originalChildren)
                }
            },
            ActionPlaces.POPUP,
            false,
        )
    }

    private fun installDragBlocker(tabs: JBTabsImpl) {
        if (tabs.getClientProperty(PINNER_DRAG_BLOCKER_INSTALLED_KEY) == true) {
            return
        }

        val blocker = PinnedProjectTabDragBlocker(
            infoAt = { tabs.findInfo(it) },
            isPinned = { project(it)?.let(::isPinned) == true },
        )
        val application = ApplicationManager.getApplication()
        val glassPane = IdeGlassPaneUtil.find(tabs)
        glassPane.addMousePreprocessor(blocker, application)
        glassPane.addMouseMotionPreprocessor(blocker, application)
        tabs.putClientProperty(PINNER_DRAG_BLOCKER_INSTALLED_KEY, true)
    }

    private fun updateTabIcons(tabs: JBTabsImpl) {
        for (info in tabs.tabs) {
            val project = project(info)
            if (project != null && isPinned(project)) {
                info.setIcon(AllIcons.General.PinSelected)
                info.setTooltipText(MyBundle.message("project.tab.pinned.tooltip", info.text))
            }
            else if (info.icon == AllIcons.General.PinSelected) {
                info.setIcon(null)
                info.setTooltipText(info.text)
            }
        }
        tabs.revalidate()
        tabs.repaint()
    }

    private fun findWindowTabsComponents(): List<JBTabsImpl> {
        val result = mutableListOf<JBTabsImpl>()
        for (window in Window.getWindows()) {
            collectWindowTabsComponents(window, result)
        }
        return result
    }

    private fun collectWindowTabsComponents(component: Component, result: MutableList<JBTabsImpl>) {
        if (component is JBTabsImpl && component.javaClass.name == WINDOW_TABS_COMPONENT_CLASS) {
            result.add(component)
        }
        if (component is Container) {
            component.components.forEach { collectWindowTabsComponents(it, result) }
        }
    }

    private fun moveFrameToEnd(frame: IdeFrame) {
        val tabFrames = tabFramesInNativeOrder(frame)
        val currentIndex = tabFrames.indexOfFirst { it === frame }
        if (currentIndex == -1 || currentIndex == tabFrames.lastIndex) {
            return
        }

        val window = frame.window ?: return
        NativeMacTabs.moveWindowToIndex(window, tabFrames.lastIndex)
        NativeMacTabs.refreshIdeTabBars()
    }

    private fun reorderOpenedProject(project: Project) {
        try {
            val pinnedHash = state.pinnedProjectLocationHash ?: return
            val openedFrame = WindowManager.getInstance().getIdeFrame(project) ?: return
            if (openedFrame.project?.locationHash == pinnedHash) {
                return
            }

            val tabFrames = tabFramesInNativeOrder(openedFrame)
            val openedIndex = tabFrames.indexOfFirst { it === openedFrame }
            if (openedIndex == -1) {
                return
            }

            val pinnedIndex = tabFrames.indexOfFirst { it.project?.locationHash == pinnedHash }
            if (pinnedIndex == -1) {
                return
            }

            val newIndex = indexBeforePinned(openedIndex = openedIndex, pinnedIndex = pinnedIndex) ?: return
            val openedWindow = openedFrame.window ?: return
            NativeMacTabs.moveWindowToIndex(openedWindow, newIndex)
            NativeMacTabs.refreshIdeTabBars()
        }
        catch (t: Throwable) {
            LOG.debug("Failed to reorder project tab before pinned tab", t)
        }
    }

    private fun tabFramesInNativeOrder(anchorFrame: IdeFrame): List<IdeFrame> {
        val anchorWindow = anchorFrame.window ?: return emptyList()
        return WindowManager.getInstance().allProjectFrames
            .mapNotNull { frame ->
                val window = frame.window ?: return@mapNotNull null
                val index = NativeMacTabs.indexInTabGroup(anchorWindow, window)
                if (index < 0) null else IndexedValue(index, frame)
            }
            .sortedBy { it.index }
            .map { it.value }
    }

    private fun indexBeforePinned(openedIndex: Int, pinnedIndex: Int): Int? {
        if (openedIndex == pinnedIndex || openedIndex < pinnedIndex) {
            return null
        }
        return pinnedIndex
    }

    companion object {
        fun getInstance(): MacProjectTabPinningService = service()
    }
}

private val IdeFrame.window: JFrame?
    get() {
        val project = project
        if (project != null) {
            WindowManager.getInstance().getFrame(project)?.let { return it }
        }
        return SwingUtilities.getWindowAncestor(component) as? JFrame
    }
