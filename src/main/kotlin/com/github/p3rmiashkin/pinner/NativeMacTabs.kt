package com.github.p3rmiashkin.pinner

import com.intellij.openapi.diagnostic.logger
import java.awt.Window
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicReference
import javax.swing.JFrame

internal object NativeMacTabs {
    private val LOG = logger<NativeMacTabs>()

    private val foundationClass: Class<*> by lazy { Class.forName("com.intellij.ui.mac.foundation.Foundation") }
    private val idClass: Class<*> by lazy { Class.forName("com.intellij.ui.mac.foundation.ID") }
    private val macUtilClass: Class<*> by lazy { Class.forName("com.intellij.ui.mac.foundation.MacUtil") }
    private val jdkExClass: Class<*> by lazy { Class.forName("com.intellij.platform.jbr.JdkEx") }

    private val executeOnMainThreadMethod: Method by lazy {
        foundationClass.getMethod(
            "executeOnMainThread",
            Boolean::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType,
            Runnable::class.java,
        )
    }
    private val invokeMethod: Method by lazy {
        foundationClass.getMethod("invoke", idClass, String::class.java, Array<Any>::class.java)
    }
    private val getWindowFromJavaWindowMethod: Method by lazy {
        macUtilClass.getMethod("getWindowFromJavaWindow", Window::class.java)
    }
    private val intValueMethod: Method by lazy { idClass.getMethod("intValue") }

    fun isAvailable(): Boolean {
        return runCatching {
            foundationClass
            idClass
            macUtilClass
            jdkExClass.getMethod("isTabbingModeAvailable").invoke(null) as Boolean
        }.getOrDefault(false)
    }

    fun indexInTabGroup(anchor: Window, candidate: Window): Int {
        return appKitCall {
            val tabs = invoke(windowId(anchor), "tabbedWindows")
            intValue(invoke(tabs, "indexOfObject:", windowId(candidate)))
        } ?: -1
    }

    fun moveWindowToIndex(window: Window, index: Int) {
        appKitCall {
            val nativeWindow = windowId(window)
            val tabGroup = invoke(nativeWindow, "tabGroup")
            invoke(tabGroup, "removeWindow:", nativeWindow)
            invoke(tabGroup, "insertWindow:atIndex:", nativeWindow, index)
            invoke(tabGroup, "setSelectedWindow:", nativeWindow)
        }
    }

    fun refreshIdeTabBars() {
        runCatching {
            val handler = Class.forName("com.intellij.ui.mac.MacWinTabsHandler")
            val isVersion2 = handler.getMethod("isVersion2").invoke(null) as Boolean
            if (isVersion2) {
                Class.forName("com.intellij.ui.mac.MacWinTabsHandlerV2")
                    .getDeclaredMethod("updateTabBarsAfterMerge")
                    .also { it.isAccessible = true }
                    .invoke(null)
            }
            else {
                handler.getDeclaredMethod("updateTabBars", JFrame::class.java)
                    .also { it.isAccessible = true }
                    .invoke(null, null)
            }
        }.onFailure {
            LOG.debug("Failed to refresh project tab bars", it)
        }
    }

    private fun windowId(window: Window): Any = getWindowFromJavaWindowMethod.invoke(null, window)

    private fun invoke(receiver: Any, selector: String, vararg args: Any?): Any {
        return invokeMethod.invoke(null, receiver, selector, args)
    }

    private fun intValue(id: Any): Int = intValueMethod.invoke(id) as Int

    private fun <T> appKitCall(action: () -> T): T? {
        val result = AtomicReference<T?>()
        val error = AtomicReference<Throwable?>()
        executeOnMainThreadMethod.invoke(null, true, true, Runnable {
            try {
                result.set(action())
            }
            catch (t: Throwable) {
                error.set(t)
            }
        })
        error.get()?.let { throw it }
        return result.get()
    }
}
