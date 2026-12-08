/*
 * KugouAdCleaner — 酷狗音乐去广告 LSPosed 模块
 * Copyright (C) 2026 ruizi
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 钩子目标与定位思路参考了 daititii/KugouHook（GPL-3.0，作者 daititii）：
 * https://github.com/daititii/KugouHook
 */
package com.ruizi.kugouad

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import de.robv.android.xposed.XSharedPreferences

/**
 * Cached switch values. Hooks run on hot paths, so the values are refreshed at
 * most every 1.5s.
 */
object Flags {
    @Volatile var master = true
    @Volatile var splash = true
    @Volatile var feed = true
    @Volatile var comment = true
    @Volatile var mine = true
    @Volatile var search = true

    @Volatile var coin = true
    @Volatile var coinEnter = true

    @Volatile var topKeep: Set<String> = parse(Prefs.DEFAULT_TOP_KEEP)
    @Volatile var bottomKeep: Set<String> = parse(Prefs.DEFAULT_BOTTOM_KEEP)

    @Volatile private var prefs: XSharedPreferences? = null
    @Volatile private var appContext: Context? = null
    @Volatile private var lastCheck = 0L
    @Volatile private var providerReady = false
    @Volatile private var providerLogged = false

    private val uri = Uri.parse("content://${SettingsProvider.AUTHORITY}")

    fun bind(p: XSharedPreferences) {
        prefs = p
        try {
            p.reload()
        } catch (_: Throwable) {
        }
        lastCheck = 0L
        refresh()
    }

    fun ensureFresh() {
        val now = SystemClock.elapsedRealtime()
        if (providerReady && now - lastCheck < 1500L) return
        lastCheck = now
        refresh()
    }

    fun forceRefresh() {
        providerReady = false
        lastCheck = 0L
        refresh()
    }

    private fun refresh() {
        val fromProvider = readProvider()
        if (fromProvider != null) {
            providerReady = true
            if (!providerLogged) {
                providerLogged = true
                StatusLog.installed("settings", "已通过 Provider 读取模块开关")
            }
            master = fromProvider.getBoolean(Prefs.MASTER, true)
            splash = fromProvider.getBoolean(Prefs.SPLASH, true)
            feed = fromProvider.getBoolean(Prefs.FEED, true)
            comment = fromProvider.getBoolean(Prefs.COMMENT, true)
            mine = fromProvider.getBoolean(Prefs.MINE, true)
            search = fromProvider.getBoolean(Prefs.SEARCH, true)
            coin = fromProvider.getBoolean(Prefs.COIN, true)
            coinEnter = fromProvider.getBoolean(Prefs.COIN_ENTER, true)
            topKeep = parse(fromProvider.getString(Prefs.TOP_KEEP) ?: Prefs.DEFAULT_TOP_KEEP)
            bottomKeep = parse(fromProvider.getString(Prefs.BOTTOM_KEEP) ?: Prefs.DEFAULT_BOTTOM_KEEP)
            return
        }

        val p = prefs ?: return
        try {
            p.reload()
            master = p.getBoolean(Prefs.MASTER, true)
            splash = p.getBoolean(Prefs.SPLASH, true)
            feed = p.getBoolean(Prefs.FEED, true)
            comment = p.getBoolean(Prefs.COMMENT, true)
            mine = p.getBoolean(Prefs.MINE, true)
            search = p.getBoolean(Prefs.SEARCH, true)
            coin = p.getBoolean(Prefs.COIN, true)
            coinEnter = p.getBoolean(Prefs.COIN_ENTER, true)
            topKeep = parse(p.getString(Prefs.TOP_KEEP, Prefs.DEFAULT_TOP_KEEP) ?: Prefs.DEFAULT_TOP_KEEP)
            bottomKeep = parse(p.getString(Prefs.BOTTOM_KEEP, Prefs.DEFAULT_BOTTOM_KEEP) ?: Prefs.DEFAULT_BOTTOM_KEEP)
        } catch (_: Throwable) {
        }
    }

    private fun parse(raw: String): Set<String> =
        raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    private fun readProvider(): android.os.Bundle? {
        val context = hostContext() ?: return null
        return try {
            context.contentResolver.call(uri, SettingsProvider.METHOD_GET_FLAGS, null, null)
        } catch (_: Throwable) {
            null
        }
    }

    private fun hostContext(): Context? {
        appContext?.let { return it }
        return try {
            val app = Class.forName("android.app.ActivityThread")
                .getMethod("currentApplication")
                .invoke(null) as? Application
            app?.let { appContext = it }
            app
        } catch (_: Throwable) {
            null
        }
    }
}
