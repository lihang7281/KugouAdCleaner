/*
 * KugouAdCleaner — 酷狗音乐去广告 LSPosed 模块
 * Copyright (C) 2026 ruizi
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 钩子目标与定位思路参考了 daititii/KugouHook（GPL-3.0，作者 daititii）：
 * https://github.com/daititii/KugouHook
 */
package com.ruizi.kugouad

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.io.File

class XposedEntry : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != TARGET_PACKAGE) return
        if (lpparam.processName != TARGET_PACKAGE) return

        val appInfo = lpparam.appInfo
        StatusLog.attach(File(appInfo.dataDir, "cache"))
        StatusLog.installed("module", "入口 XposedEntry · 进程 ${lpparam.processName}")

        val prefs = XSharedPreferences(MODULE_PACKAGE, Prefs.NAME)
        Flags.bind(prefs)
        XposedBridge.log("KugouAdRuizi: loaded, master=${Flags.master}")

        if (!Flags.master) {
            StatusLog.loss("master", "总开关关闭，未安装任何 hook")
            return
        }

        try {
            HookInstaller(lpparam.classLoader).installAll()
        } catch (t: Throwable) {
            StatusLog.loss("module", "安装 hook 异常: ${t.message}")
            XposedBridge.log(t)
        }
    }

    companion object {
        const val TARGET_PACKAGE = "com.kugou.android"
        const val MODULE_PACKAGE = "com.ruizi.kugouad"
    }
}
