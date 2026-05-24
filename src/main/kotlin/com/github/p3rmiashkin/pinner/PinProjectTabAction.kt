package com.github.p3rmiashkin.pinner

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.IdeFrame
import com.intellij.ui.tabs.TabInfo
import com.intellij.ui.tabs.impl.JBTabsImpl

internal class PinProjectTabAction(
    private val service: MacProjectTabPinningService,
    private val tabs: JBTabsImpl,
) : DumbAwareAction() {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT

    override fun update(e: AnActionEvent) {
        val presentation = e.presentation
        val info = tabs.targetInfo
        val project = project(info)
        if (info == null || project == null) {
            presentation.isEnabledAndVisible = false
            return
        }

        val pinned = service.isPinned(project)
        if (!pinned && !isLastTab(info)) {
            presentation.isEnabledAndVisible = false
            return
        }

        presentation.text = MyBundle.message(if (pinned) "action.remove.pin.text" else "action.pin.text")
        presentation.icon = AllIcons.Actions.PinTab
        presentation.isEnabledAndVisible = true
    }

    override fun actionPerformed(e: AnActionEvent) {
        val info = tabs.targetInfo ?: return
        val project = project(info) ?: return
        if (service.isPinned(project)) {
            service.unpin(project)
        }
        else if (isLastTab(info)) {
            service.pinToEnd(project)
        }
    }

    private fun isLastTab(info: TabInfo): Boolean = tabs.tabs.lastOrNull() == info
}

internal fun project(info: TabInfo?): Project? {
    @Suppress("DEPRECATION")
    return (info?.`object` as? IdeFrame)?.project
}
