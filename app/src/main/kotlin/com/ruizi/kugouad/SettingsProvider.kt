/*
 * KugouAdCleaner — 酷狗音乐去广告 LSPosed 模块
 * Copyright (C) 2026 ruizi
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 钩子目标与定位思路参考了 daititii/KugouHook（GPL-3.0，作者 daititii）：
 * https://github.com/daititii/KugouHook
 */
package com.ruizi.kugouad

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle

/**
 * Reads the settings from the host process. XSharedPreferences cannot read the
 * module's credential-encrypted prefs on Android 13+, so the module queries
 * this exported provider instead.
 */
class SettingsProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != METHOD_GET_FLAGS) return null
        val prefs = context?.getSharedPreferences(Prefs.NAME, android.content.Context.MODE_PRIVATE)
            ?: return null
        return Bundle().apply {
            for ((key, fallback) in Prefs.defaults) {
                putBoolean(key, prefs.getBoolean(key, fallback))
            }
            for ((key, fallback) in Prefs.stringDefaults) {
                putString(key, prefs.getString(key, fallback) ?: fallback)
            }
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        const val AUTHORITY = "com.ruizi.kugouad.settings"
        const val METHOD_GET_FLAGS = "get_flags"
    }
}
