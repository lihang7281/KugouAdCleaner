/*
 * KugouAdCleaner — 酷狗音乐去广告 LSPosed 模块
 * Copyright (C) 2026 ruizi
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 钩子目标与定位思路参考了 daititii/KugouHook（GPL-3.0，作者 daititii）：
 * https://github.com/daititii/KugouHook
 */
package com.ruizi.kugouad

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {

    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
        setContentView(buildPage())
    }

    private fun buildPage(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(BG)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(30), dp(22), dp(42))
        }
        scroll.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.addView(tag("RUIZI MODULE · KUGOU"))
        root.addView(title("酷狗去广"))
        root.addView(subtitle("Ruizi 版 · 适配酷狗 20.9.3 (20933)"))

        root.addView(masterCard(), topMargin(dp(26)))

        root.addView(sectionLabel("广告拦截"), topMargin(dp(30)))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, 18f, stroke = DIVIDER, strokeWidth = 1)
        }
        val rows = listOf(
            Triple("开屏广告", "启动图、闪屏推广位与开屏回调", Prefs.SPLASH),
            Triple("信息流广告", "推荐流里插入的单条广告卡片", Prefs.FEED),
            Triple("评论区广告", "歌曲评论页里的推广内容", Prefs.COMMENT),
            Triple("我的页横幅", "个人中心顶部的运营横幅", Prefs.MINE),
            Triple("搜索页 banner", "搜索结果页顶部的推广图", Prefs.SEARCH)
        )
        rows.forEachIndexed { index, (name, desc, key) ->
            if (index > 0) card.addView(divider())
            card.addView(row(name, desc, key))
        }
        root.addView(card, topMargin(dp(12)))

        root.addView(sectionLabel("顶部导航栏"), topMargin(dp(30)))
        root.addView(navCard(Prefs.TOP_KEEP, Prefs.topTabs), topMargin(dp(12)))

        root.addView(sectionLabel("底部导航栏"), topMargin(dp(28)))
        root.addView(navCard(Prefs.BOTTOM_KEEP, Prefs.bottomTabs), topMargin(dp(12)))

        root.addView(sectionLabel("金币中心"), topMargin(dp(28)))
        root.addView(coinCard(), topMargin(dp(12)))

        root.addView(footer(), topMargin(dp(26)))
        return scroll
    }

    private fun navCard(prefKey: String, tabs: Map<String, String>): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, 18f, stroke = DIVIDER, strokeWidth = 1)
        }
        tabs.entries.forEachIndexed { index, (key, name) ->
            if (index > 0) card.addView(divider())
            card.addView(navRow(prefKey, key, name))
        }
        return card
    }

    private fun navRow(prefKey: String, item: String, name: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(13), dp(14), dp(13))
            isClickable = true
            background = selectableBackground()
        }
        row.addView(label(name, 15f, WHITE, medium = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val toggle = switchForSet(prefKey, item)
        row.addView(toggle, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(12) })
        row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        return row
    }

    private fun coinCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, 18f, stroke = DIVIDER, strokeWidth = 1)
        }
        card.addView(row("自动签到并领取", "进入金币中心后自动签到、收下奖励，跳过看视频/下载任务", Prefs.COIN))
        card.addView(divider())
        card.addView(row("启动时自动进入", "酷狗启动后每天自动进入一次金币中心", Prefs.COIN_ENTER))
        card.addView(divider())

        val wrap = LinearLayout(this).apply {
            setPadding(dp(18), dp(14), dp(18), dp(16))
        }
        val button = Button(this).apply {
            text = "立即执行一次"
            isAllCaps = false
            setTextColor(0xFF10221F.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = rounded(ACCENT, 12f)
            setPadding(dp(18), dp(11), dp(18), dp(11))
            setOnClickListener { runCoinNow() }
        }
        wrap.addView(button, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        card.addView(wrap)
        return card
    }

    private fun runCoinNow() {
        try {
            val launch = packageManager.getLaunchIntentForPackage(TARGET_PACKAGE)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                putExtra(EXTRA_RUN_COIN, true)
            }
            if (launch != null) startActivity(launch)
            sendBroadcast(Intent(ACTION_RUN_COIN).setPackage(TARGET_PACKAGE))
            Toast.makeText(this, "已通知酷狗执行金币任务", Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            Toast.makeText(this, "启动酷狗失败: ${t.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun switchForSet(prefKey: String, item: String): Switch {
        val current = Prefs.readString(prefs, prefKey)
            .split(',').map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
        return Switch(this).apply {
            showText = false
            isChecked = current.contains(item)
            contentDescription = prefKey + ":" + item
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(ACCENT, 0xFF5D6771.toInt())
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(0x6600C2A8, 0xFF2C333A.toInt())
            )
            setOnCheckedChangeListener { _, checked ->
                val set = Prefs.readString(prefs, prefKey)
                    .split(',').map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
                if (checked) set.add(item) else set.remove(item)
                prefs.edit().putString(prefKey, set.joinToString(",")).commit()
            }
        }
    }

    private fun masterCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(17), dp(14), dp(17))
            background = rounded(MASTER, 18f, stroke = 0x4D00C2A8, strokeWidth = 1)
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label("总开关", 16.5f, WHITE, medium = true))
        texts.addView(label("关掉后所有去广告规则立刻停用", 12f, GRAY).apply {
            setPadding(0, dp(5), 0, 0)
        })
        card.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val toggle = switchFor(Prefs.MASTER)
        card.addView(toggle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(12)
        })
        card.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        return card
    }

    private fun row(name: String, desc: String, key: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(15), dp(14), dp(15))
            isClickable = true
            background = selectableBackground()
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label(name, 15f, WHITE, medium = true))
        texts.addView(label(desc, 12f, MUTED).apply {
            setPadding(0, dp(4), 0, 0)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val toggle = switchFor(key)
        row.addView(toggle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(12)
        })
        row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        return row
    }

    private fun switchFor(key: String): Switch {
        return Switch(this).apply {
            showText = false
            isChecked = Prefs.read(prefs, key)
            contentDescription = key
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(ACCENT, 0xFF5D6771.toInt())
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(0x6600C2A8, 0xFF2C333A.toInt())
            )
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(key, checked).commit()
            }
        }
    }

    private fun tag(text: String) = label(text, 10.5f, ACCENT, medium = true).apply {
        letterSpacing = 0.16f
    }

    private fun title(text: String) = label(text, 30f, WHITE, medium = true).apply {
        setPadding(0, dp(8), 0, 0)
    }

    private fun subtitle(text: String) = label(text, 12.5f, GRAY).apply {
        setPadding(0, dp(7), 0, 0)
    }

    private fun sectionLabel(text: String) = label(text, 12f, ACCENT, medium = true).apply {
        letterSpacing = 0.12f
        setPadding(dp(4), 0, 0, 0)
    }

    private fun footer() = label(
        "开关即时保存；导航栏改动返回酷狗即生效，金币任务实时读取。",
        11.5f,
        MUTED
    ).apply {
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, 0)
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(DIVIDER)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
            marginStart = dp(18)
        }
    }

    private fun label(text: String, size: Float, color: Int, medium: Boolean = false) =
        TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(color)
            if (medium) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            includeFontPadding = false
        }

    private fun rounded(color: Int, radiusDp: Float, stroke: Int? = null, strokeWidth: Int = 0) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radiusDp.toInt()).toFloat()
            if (stroke != null) setStroke(dp(strokeWidth), stroke)
        }

    private fun selectableBackground(): android.graphics.drawable.Drawable? {
        val value = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return if (value.resourceId != 0) getDrawable(value.resourceId) else null
    }

    private fun topMargin(px: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = px }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val TARGET_PACKAGE = "com.kugou.android"
        private const val EXTRA_RUN_COIN = "ruizi_run_coin"
        const val ACTION_RUN_COIN = "com.ruizi.kugouad.action.RUN_COIN"

        private val BG = 0xFF1B1E22.toInt()
        private val CARD = 0xFF1F2429.toInt()
        private val MASTER = 0xFF232A30.toInt()
        private val WHITE = 0xFFF2F5F7.toInt()
        private val GRAY = 0xFF8A949E.toInt()
        private val MUTED = 0xFF66717C.toInt()
        private val ACCENT = 0xFF00C2A8.toInt()
        private val DIVIDER = 0xFF2A3037.toInt()
    }
}
