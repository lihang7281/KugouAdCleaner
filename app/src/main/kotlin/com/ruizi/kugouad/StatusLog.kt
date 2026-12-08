/*
 * KugouAdCleaner — 酷狗音乐去广告 LSPosed 模块
 * Copyright (C) 2026 ruizi
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 钩子目标与定位思路参考了 daititii/KugouHook（GPL-3.0，作者 daititii）：
 * https://github.com/daititii/KugouHook
 */
package com.ruizi.kugouad

import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Writes hook results into <kugou data>/cache/ruizi_hits.log so the result can
 * be pulled with adb even when logcat has already rotated.
 */
object StatusLog {
    private const val TAG = "KugouAdRuizi"
    private val time = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
    private val eventCounts = HashMap<String, AtomicInteger>()

    @Volatile private var file: File? = null

    fun attach(cacheDir: File) {
        try {
            file = File(cacheDir, "ruizi_hits.log")
        } catch (_: Throwable) {
        }
    }

    fun installed(key: String, target: String) = write("OK", key, "已挂载 $target")

    fun hit(key: String, detail: String) = write("HIT", key, detail, limit = 5)

    fun loss(key: String, detail: String) = write("LOSS", key, detail)

    private fun write(level: String, key: String, detail: String, limit: Int = Int.MAX_VALUE) {
        val count = synchronized(eventCounts) {
            eventCounts.getOrPut(key) { AtomicInteger() }.incrementAndGet()
        }
        val line = "${time.format(Date())} [$level][$key] $detail"
        if (level == "HIT" && count > limit) return
        Log.i(TAG, line)
        val f = file ?: return
        try {
            synchronized(StatusLog) {
                f.parentFile?.mkdirs()
                f.appendText(line + '\n')
            }
        } catch (_: Throwable) {
        }
    }
}
