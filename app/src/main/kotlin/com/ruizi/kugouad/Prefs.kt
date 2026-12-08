/*
 * KugouAdCleaner — 酷狗音乐去广告 LSPosed 模块
 * Copyright (C) 2026 ruizi
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 钩子目标与定位思路参考了 daititii/KugouHook（GPL-3.0，作者 daititii）：
 * https://github.com/daititii/KugouHook
 */
package com.ruizi.kugouad

import android.content.SharedPreferences

object Prefs {
    const val NAME = "settings"

    const val MASTER = "master"
    const val SPLASH = "splash"
    const val FEED = "feed"
    const val COMMENT = "comment"
    const val MINE = "mine"
    const val SEARCH = "search"

    const val TOP_KEEP = "nav_top_keep"
    const val BOTTOM_KEEP = "nav_bottom_keep"
    const val COIN = "coin_auto"
    const val COIN_ENTER = "coin_auto_enter"

    // top tab: settings key -> 线上 tab 名称
    val topTabs = linkedMapOf(
        "recommend" to "推荐",
        "library" to "乐库",
        "child" to "儿童",
        "audio" to "听书",
        "welfare" to "福利",
        "ktv" to "K歌"
    )

    // bottom tab: type -> 显示名
    val bottomTabs = linkedMapOf(
        "ting" to "首页",
        "fun" to "视频",
        "vip_tab" to "会员专区",
        "mine" to "我的",
        "songroom" to "K歌",
        "kan" to "直播",
        "make_money" to "金币"
    )

    const val DEFAULT_TOP_KEEP = "recommend,library,child,audio,welfare,ktv"
    const val DEFAULT_BOTTOM_KEEP = "ting,mine"

    val defaults = linkedMapOf(
        MASTER to true,
        SPLASH to true,
        FEED to true,
        COMMENT to true,
        MINE to true,
        SEARCH to true,
        COIN to true,
        COIN_ENTER to true
    )

    val stringDefaults = linkedMapOf(
        TOP_KEEP to DEFAULT_TOP_KEEP,
        BOTTOM_KEEP to DEFAULT_BOTTOM_KEEP
    )

    fun read(prefs: SharedPreferences, key: String): Boolean =
        try {
            prefs.getBoolean(key, defaults[key] ?: true)
        } catch (t: Throwable) {
            defaults[key] ?: true
        }

    fun readString(prefs: SharedPreferences, key: String): String =
        try {
            prefs.getString(key, stringDefaults[key] ?: "") ?: ""
        } catch (t: Throwable) {
            stringDefaults[key] ?: ""
        }
}
