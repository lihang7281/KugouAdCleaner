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
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 金币中心的 Hippy 页面用自绘视图，无障碍树里没有文字，坐标点击也不稳。
 * 这里直接走 Hippy 的 DOM：读节点 props 里的 text 找到按钮，再用
 * HippyViewEvent("onClick") 把事件派发给 JS，等价于用户点击。
 */
object CoinDriver {

    private const val KEY_SIGN = "coin-sign"
    private const val KEY_CLAIM = "coin-claim"
    private const val KEY_PAGE = "coin-page"
    private const val KEY_DONE = "coin-done"
    private const val KEY_ENTER = "coin-enter"
    private const val KEY_NAV = "coin-nav"

    private const val ACTION_RUN_COIN = "com.ruizi.kugouad.action.RUN_COIN"
    private const val EXTRA_RUN_COIN = "ruizi_run_coin"

    private val main = Handler(Looper.getMainLooper())
    private val day = SimpleDateFormat("yyyyMMdd", Locale.US)

    @Volatile private var running = false
    @Volatile private var enterScheduled = false
    @Volatile private var lastEnterAt = 0L
    @Volatile private var receiverRegistered = false

    private val clickableLabels = setOf(
        "开心收下", "我知道了", "收下", "确定"
    )
    private val signLabels = setOf("立即签到", "马上签到", "签到领金币", "签到")
    private val skipWords = listOf("广告", "下载", "浏览", "观看", "播放", "听歌", "视频", "去完成", "已完成", "已领")

    // ------------------------------------------------------------ entry/nav

    fun onMediaCreate(activity: Activity) {
        registerReceiver(activity)
        val intent = activity.intent
        if (intent?.getBooleanExtra(EXTRA_RUN_COIN, false) == true) {
            StatusLog.installed(KEY_ENTER, "收到手动执行金币任务请求")
            enterNow(activity)
        } else {
            maybeAutoEnter(activity)
        }
    }

    fun onMediaNewIntent(activity: Activity, intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_RUN_COIN, false) == true) {
            StatusLog.installed(KEY_ENTER, "onNewIntent 收到手动执行金币任务请求")
            enterNow(activity)
        }
    }

    fun onMediaResume(activity: Activity) {
        maybeAutoEnter(activity)
        maybeApplyNav(activity)
    }

    @Volatile private var appliedNav = ""

    /** 设置页改完导航开关回到酷狗时，重建一次主界面，不用手动重启 App。 */
    private fun maybeApplyNav(activity: Activity) {
        try {
            Flags.forceRefresh()
            val sig = Flags.topKeep.sorted().joinToString(",") + "|" + Flags.bottomKeep.sorted().joinToString(",")
            val old = appliedNav
            if (old.isEmpty()) {
                appliedNav = sig
                return
            }
            if (old != sig) {
                appliedNav = sig
                StatusLog.installed("nav-apply", "导航配置变化，重建主界面：$sig")
                main.postDelayed({
                    if (!activity.isFinishing) {
                        activity.recreate()
                    }
                }, 350L)
            }
        } catch (t: Throwable) {
            StatusLog.loss("nav-apply", "应用导航配置失败: ${t.message}")
        }
    }

    fun enterNow(activity: Activity) {
        val now = System.currentTimeMillis()
        if (enterScheduled && now - lastEnterAt < 6000L) return
        lastEnterAt = now
        enterScheduled = true
        clickMineTab(activity, 0)
    }

    private fun maybeAutoEnter(activity: Activity) {
        Flags.ensureFresh()
        if (!Flags.master || !Flags.coin || !Flags.coinEnter) return
        if (!Flags.bottomKeep.contains("mine")) {
            StatusLog.loss(KEY_ENTER, "底部栏隐藏了「我的」，无法自动进入金币中心")
            return
        }
        if (running || enterScheduled) return
        val today = day.format(Date())
        if (readMarker(activity.cacheDir) == today) return
        enterScheduled = true
        StatusLog.installed(KEY_ENTER, "启动自动进入金币中心 ($today)")
        main.postDelayed({
            if (activity.isFinishing) {
                enterScheduled = false
            } else {
                clickMineTab(activity, 0)
            }
        }, 2200L)
    }

    /** 先切到「我的」，再点金币中心卡片。 */
    private fun clickMineTab(activity: Activity, attempt: Int) {
        try {
            if (activity.isFinishing) return
            val decor = activity.window?.decorView as? ViewGroup ?: return
            val bottom = findBottomTabView(decor)
            val mineView = bottom?.let {
                it.javaClass.methods.firstOrNull { m ->
                    m.name == "c0" && m.parameterCount == 1 && m.parameterTypes[0] == String::class.java
                }?.invoke(it, "mine") as? View
            }
            if (mineView != null) {
                val selected = isSelected(mineView)
                if (!selected) {
                    mineView.performClick()
                    StatusLog.hit(KEY_NAV, "点击底部「我的」")
                }
            }
        } catch (t: Throwable) {
            StatusLog.loss(KEY_NAV, "切换到底部「我的」失败: ${t.message}")
        }

        main.postDelayed({
            val id = activity.resources.getIdentifier("ic91", "id", "com.kugou.android")
            val gold = if (id != 0) activity.findViewById<View>(id) else null
            if (gold != null) {
                gold.performClick()
                StatusLog.hit(KEY_NAV, "点击「金币中心」入口，等待 Hippy 页面")
            } else if (attempt < 14) {
                clickMineTab(activity, attempt + 1)
            } else {
                enterScheduled = false
                StatusLog.loss(KEY_NAV, "14 次仍未找到金币中心入口 ic91")
            }
        }, 900L)
    }

    private fun isSelected(view: View): Boolean {
        try {
            val m = view.javaClass.methods.firstOrNull { it.name == "isSelected" && it.parameterCount == 0 }
            return (m?.invoke(view) as? Boolean) == true
        } catch (_: Throwable) {
            return false
        }
    }

    private fun findBottomTabView(root: View): View? {
        if (root.javaClass.name.endsWith("BottomTabView")) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findBottomTabView(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun registerReceiver(activity: Activity) {
        if (receiverRegistered) return
        try {
            val app = activity.applicationContext
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    val current = activity
                    if (current != null && !current.isFinishing) {
                        StatusLog.installed(KEY_ENTER, "广播收到手动执行金币任务请求")
                        enterNow(current)
                    }
                }
            }
            val filter = IntentFilter(ACTION_RUN_COIN)
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                app.registerReceiver(receiver, filter)
            }
            receiverRegistered = true
        } catch (t: Throwable) {
            StatusLog.loss(KEY_ENTER, "注册金币任务广播失败: ${t.message}")
        }
    }

    // -------------------------------------------------------------- hippy page

    fun onPageReady(fragment: Any) {
        Flags.ensureFresh()
        if (!Flags.master || !Flags.coin) return
        if (running) return
        running = true
        val fragmentRef = java.lang.ref.WeakReference(fragment)
        var round = 0
        var idle = 0
        var scrolls = 0
        var actions = 0
        var confirmed = false
        var signClicked = false
        var closeFallback = 0
        val clickedAt = HashMap<Int, Long>()

        val task = object : Runnable {
            override fun run() {
                try {
                    val f = fragmentRef.get()
                    if (f == null) {
                        finish(null, false)
                        return
                    }
                    round++
                    if (round > 140) {
                        StatusLog.hit(KEY_DONE, "达到轮次上限，停手；动作 $actions 次")
                        finish(f, confirmed)
                        return
                    }

                    val ctx = engineContext(f)
                    if (ctx == null) {
                        if (round < 12) main.postDelayed(this, 500L) else finish(f, false)
                        return
                    }
                    val dm = call(ctx, "getDomManager") ?: return
                    val nodes = ArrayList<DomItem>()
                    walkAllRoots(dm, nodes)
                    val texts = nodes.mapNotNull { it.text }

                    if (!confirmed) {
                        val coinish = texts.any { it.contains("签到") && !it.contains("已签到") } ||
                            (texts.any { it.contains("金币") } && texts.any { it.contains("领取") })
                        if (!coinish) {
                            if (round < 10) {
                                main.postDelayed(this, 500L)
                            } else {
                                StatusLog.loss(KEY_PAGE, "Hippy 页面未发现金币中心文字，放弃自动任务")
                                finish(f, false)
                            }
                            return
                        }
                        confirmed = true
                        StatusLog.installed(KEY_PAGE, "已确认金币中心页面，开始自动操作")
                        StatusLog.hit(KEY_PAGE, "页面文字样本: " + texts.distinct().take(40).joinToString(" | "))
                    }

                    // 页面被其它 Activity 盖住（例如触发了任务跳转）就立即停手
                    if (confirmed && actions > 0 && call(f, "isResumed") == false) {
                        StatusLog.hit(KEY_DONE, "金币页面被覆盖，停手；已动作 $actions 次")
                        finish(f, actions > 0)
                        return
                    }

                    // 误入广告页立即停手，避免在广告里乱点
                    if (texts.any { norm(it).contains("跳过广告") || (it.contains("广告") && it.contains("剩余")) }) {
                        StatusLog.hit(KEY_DONE, "检测到广告页，停手；已动作 $actions 次")
                        finish(f, actions > 0)
                        return
                    }

                    var acted = false
                    val now = System.currentTimeMillis()

                    // 签到
                    if (!signClicked) {
                        val sign = nodes.firstOrNull { n ->
                            n.clickId > 0 && n.text != null && signLabels.contains(norm(n.text)) && !hasSkipWord(norm(n.text))
                        }
                        if (sign != null) {
                            if (click(ctx, sign.clickId)) {
                                signClicked = true
                                acted = true
                                actions++
                                clickedAt[sign.clickId] = now
                                StatusLog.hit(KEY_SIGN, "已点击「${sign.text}」")
                                idle = 0
                            }
                        }
                    }

                    // 弹窗 / 直接领取
                    for (n in nodes) {
                        if (n.clickId <= 0) continue
                        val label = n.text ?: continue
                        val key = norm(label)
                        if (!clickableLabels.contains(key)) continue
                        if (hasSkipWord(key)) continue
                        val last = clickedAt[n.clickId] ?: 0L
                        if (now - last < 8000L) continue
                        if (click(ctx, n.clickId)) {
                            clickedAt[n.clickId] = now
                            acted = true
                            actions++
                            StatusLog.hit(KEY_CLAIM, "已点击「$label」节点 ${n.clickId}")
                            idle = 0
                            break
                        }
                    }

                    // 领取成功弹窗：部分弹窗只有一个右上角关闭图标，没有文字
                    if (!acted && texts.any { it.contains("成功获得") || it.contains("已到账") || it.contains("恭喜") }) {
                        val maxX = nodes.maxOfOrNull { it.x + it.w } ?: 0f
                        val maxY = nodes.maxOfOrNull { it.y + it.h } ?: 0f
                        val close = nodes.firstOrNull { n ->
                            n.clickId > 0 && n.text.isNullOrBlank() &&
                                n.w in 1f..100f && n.h in 1f..100f &&
                                n.x > maxX * 0.55f && n.y < maxY * 0.55f &&
                                now - (clickedAt[n.clickId] ?: 0L) > 2500L
                        }
                        if (close != null && click(ctx, close.clickId)) {
                            clickedAt[close.clickId] = now
                            acted = true
                            actions++
                            StatusLog.hit(KEY_CLAIM, "关闭领取弹窗 节点 ${close.clickId} (${close.w.toInt()}x${close.h.toInt()})")
                            idle = 0
                        } else if (closeFallback < 2) {
                            closeFallback++
                            tapAt(f, 0.833f, 0.284f)
                            acted = true
                            actions++
                            StatusLog.hit(KEY_CLAIM, "坐标关闭领取弹窗 第 $closeFallback 次")
                            idle = 0
                        }
                    }

                    if (!acted) idle++ else idle = 0

                    when {
                        idle >= 2 && scrolls < 3 -> {
                            swipe(f)
                            scrolls++
                            idle = 0
                            StatusLog.hit(KEY_PAGE, "下滑查找签到入口，第 $scrolls 次")
                            main.postDelayed(this, 700L)
                        }
                        idle >= 3 -> {
                            StatusLog.hit(KEY_DONE, "连续无动作，停手；共执行 $actions 次点击，下滑 $scrolls 次")
                            finish(f, true)
                        }
                        acted -> main.postDelayed(this, 1200L)
                        else -> main.postDelayed(this, 650L)
                    }
                } catch (t: Throwable) {
                    StatusLog.loss(KEY_PAGE, "自动任务异常: ${t.javaClass.simpleName} ${t.message}")
                    finish(fragmentRef.get(), false)
                }
            }
        }
        main.postDelayed(task, 1300L)
    }

    private fun finish(fragment: Any?, success: Boolean) {
        running = false
        if (!success) return
        try {
            val ctx = fragment?.let { hostContext() } ?: hostContext()
            if (ctx != null) {
                val today = day.format(Date())
                File(ctx.cacheDir, "ruizi_coin_done").writeText(today)
                StatusLog.installed(KEY_DONE, "今日金币任务已执行 ($today)")
            }
        } catch (_: Throwable) {
        }
    }

    private fun readMarker(cacheDir: File): String? = try {
        File(cacheDir, "ruizi_coin_done").readText().trim()
    } catch (_: Throwable) {
        null
    }

    private fun hostContext(): Context? = try {
        Class.forName("android.app.ActivityThread")
            .getMethod("currentApplication")
            .invoke(null) as? Application
    } catch (_: Throwable) {
        null
    }

    // ---------------------------------------------------------------- dom walk

    private class DomItem(
        val id: Int,
        val text: String?,
        val clickId: Int,
        val cls: String,
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float
    )

    private fun walkAllRoots(dm: Any, out: ArrayList<DomItem>) {
        val registry = field(dm, "mNodeRegistry")
        if (registry != null) {
            val count = callInt(registry, "getRootNodeCount")
            for (i in 0 until count) {
                val tag = callInt(registry, "getRootTag", i)
                if (tag < 0) continue
                val root = call(dm, "getNode", tag) ?: continue
                walk(root, out, 0)
            }
        }
        if (out.isEmpty()) {
            val rootId = callInt(dm, "getRootNodeId")
            call(dm, "getNode", rootId)?.let { walk(it, out, 0) }
        }
    }

    private fun norm(text: String): String = text.replace(Regex("\\s+"), "")

    private fun walk(node: Any, out: ArrayList<DomItem>, depth: Int) {
        if (depth > 60 || out.size > 4000) return
        val id = callInt(node, "getId")
        val props = call(node, "getTotalProps")
        val text = if (props != null) {
            firstString(props, "text") ?: firstString(props, "value") ?: firstString(props, "title")
        } else null
        val clickable = props != null && (hasKey(props, "onClick") || hasKey(props, "onClickCapture"))
        var clickId = 0
        if (clickable) {
            clickId = id
        } else if (!text.isNullOrBlank()) {
            // 文字节点自身不一定有点击，往上找可点的父节点
            var p = call(node, "getParent")
            var guard = 0
            while (p != null && guard < 14) {
                val pp = call(p, "getTotalProps")
                if (pp != null && (hasKey(pp, "onClick") || hasKey(pp, "onClickCapture"))) {
                    clickId = callInt(p, "getId")
                    break
                }
                p = call(p, "getParent")
                guard++
            }
        }
        if (id > 0 && (text != null || clickId > 0)) {
            val w = callFloat(node, "getLayoutWidth")
            val h = callFloat(node, "getLayoutHeight")
            var ax = callFloat(node, "getLayoutX")
            var ay = callFloat(node, "getLayoutY")
            var p = call(node, "getParent")
            var guard = 0
            while (p != null && guard < 30) {
                ax += callFloat(p, "getLayoutX")
                ay += callFloat(p, "getLayoutY")
                p = call(p, "getParent")
                guard++
            }
            val cls = (call(node, "getViewClass") as? String) ?: ""
            out.add(DomItem(id, text?.trim(), clickId, cls, ax, ay, w, h))
        }
        val count = callInt(node, "getChildCount")
        for (i in 0 until count) {
            val child = call(node, "getChildAt", i)
            if (child != null) walk(child, out, depth + 1)
        }
    }

    private fun hasSkipWord(text: String): Boolean = skipWords.any { text.contains(it) }

    private fun hasKey(map: Any, key: String): Boolean = try {
        map.javaClass.methods.firstOrNull { it.name == "containsKey" && it.parameterCount == 1 }
            ?.invoke(map, key) as? Boolean ?: false
    } catch (_: Throwable) {
        false
    }

    private fun firstString(map: Any, key: String): String? = try {
        val has = hasKey(map, key)
        if (!has) null else {
            map.javaClass.methods.firstOrNull { it.name == "getString" && it.parameterCount == 1 }
                ?.invoke(map, key) as? String
        }
    } catch (_: Throwable) {
        null
    }

    // ------------------------------------------------------------- hippy click

    private fun click(ctx: Any, nodeId: Int): Boolean {
        return try {
            val cl = ctx.javaClass.classLoader
            val evCls = Class.forName("com.tencent.mtt.hippy.uimanager.HippyViewEvent", false, cl)
            val ev = evCls.getConstructor(String::class.java).newInstance("onClick")
            val mapCls = Class.forName("com.tencent.mtt.hippy.common.HippyMap", false, cl)
            val data = mapCls.getConstructor().newInstance()
            val send = evCls.methods.firstOrNull {
                it.name == "send" && it.parameterCount == 3 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            } ?: return false
            send.invoke(ev, nodeId, ctx, data)
            true
        } catch (t: Throwable) {
            StatusLog.loss(KEY_CLAIM, "派发 onClick 失败: ${t.javaClass.simpleName} ${t.message}")
            false
        }
    }

    /** 兜底：按屏幕比例点一下，主要用于关闭没有文字的弹窗关闭按钮。 */
    private fun tapAt(fragment: Any, xRatio: Float, yRatio: Float) {
        try {
            val view = field(fragment, "hippyRootView") as? View ?: return
            val w = view.width
            val h = view.height
            if (w <= 0 || h <= 0) return
            val x = w * xRatio
            val y = h * yRatio
            val now = android.os.SystemClock.uptimeMillis()
            view.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0))
            view.dispatchTouchEvent(MotionEvent.obtain(now, now + 60L, MotionEvent.ACTION_UP, x, y, 0))
        } catch (_: Throwable) {
        }
    }

    private fun swipe(fragment: Any) {        try {
            val view = field(fragment, "hippyRootView") as? View ?: return
            val w = view.width
            val h = view.height
            if (w <= 0 || h <= 0) return
            val x = w / 2f
            val startY = h * 0.78f
            val endY = h * 0.32f
            val now = android.os.SystemClock.uptimeMillis()
            view.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, startY, 0))
            for (i in 1..6) {
                val y = startY + (endY - startY) * i / 6f
                view.dispatchTouchEvent(MotionEvent.obtain(now, now + i * 16L, MotionEvent.ACTION_MOVE, x, y, 0))
            }
            view.dispatchTouchEvent(MotionEvent.obtain(now, now + 120L, MotionEvent.ACTION_UP, x, endY, 0))
        } catch (_: Throwable) {
        }
    }

    // -------------------------------------------------------------- reflection

    private fun engineContext(fragment: Any): Any? {
        try {
            val mgr = call(fragment, "getHippyCmdManagerImpl") ?: field(fragment, "hippyCmdManager")
            if (mgr == null) return null
            val pm = call(mgr, "getHippyCmdPromiseManager") ?: return null
            return call(pm, "getHippyEngineContext")
        } catch (_: Throwable) {
            return null
        }
    }

    private fun field(obj: Any, name: String): Any? {
        var cls: Class<*>? = obj.javaClass
        while (cls != null) {
            try {
                val f = cls.getDeclaredField(name)
                f.isAccessible = true
                return f.get(obj)
            } catch (_: Throwable) {
            }
            cls = cls.superclass
        }
        return null
    }

    private fun call(obj: Any, name: String, vararg args: Any?): Any? {
        try {
            val m = obj.javaClass.methods.firstOrNull { it.name == name && it.parameterCount == args.size }
                ?: return null
            return m.invoke(obj, *args)
        } catch (_: Throwable) {
            return null
        }
    }

    private fun callInt(obj: Any, name: String, vararg args: Any?): Int =
        (call(obj, name, *args) as? Number)?.toInt() ?: 0

    private fun callFloat(obj: Any, name: String, vararg args: Any?): Float =
        (call(obj, name, *args) as? Number)?.toFloat() ?: 0f
}
