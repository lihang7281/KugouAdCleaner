/*
 * KugouAdCleaner — 酷狗音乐去广告 LSPosed 模块
 * Copyright (C) 2026 ruizi
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 钩子目标与定位思路参考了 daititii/KugouHook（GPL-3.0，作者 daititii）：
 * https://github.com/daititii/KugouHook
 */
package com.ruizi.kugouad

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.util.concurrent.CopyOnWriteArrayList

class HookInstaller(private val classLoader: ClassLoader) {

    private val feedBeanPrefix = "com.kugou.android.app.newtingtab.bean."

    fun installAll() {
        installSplash()
        installFeed()
        installMine()
        installComment()
        installSearch()
        installNav()
        installCoin()
    }

    // ---------------------------------------------------------------- splash

    private fun installSplash() {
        StatusLog.loss("splash-gate", "旧目标 yk0.g#e 在 20933 已不存在，改用 SplashManager")
        val manager = findClass("com.kugou.android.splash.SplashManager")
        if (manager == null) {
            StatusLog.loss("splash", "找不到 SplashManager，开屏拦截失效")
        } else {
            manager.declaredMethods
                .firstOrNull { it.name == "p" && it.parameterCount == 2 }
                ?.let { method ->
                    hook(method, "splash-gate", before = { param ->
                        Flags.ensureFresh()
                        if (Flags.master && Flags.splash) {
                            StatusLog.hit("splash-gate", "SplashManager.p 返回 null")
                            param.result = null
                        }
                    })
                }
                ?: StatusLog.loss("splash-gate", "SplashManager.p 方法不存在")

            manager.declaredMethods
                .firstOrNull {
                    it.name == "g" && it.parameterCount == 0 &&
                        it.returnType == Boolean::class.javaPrimitiveType
                }
                ?.let { method ->
                    hook(method, "splash-switch", before = { param ->
                        Flags.ensureFresh()
                        if (Flags.master && Flags.splash) param.result = false
                    })
                }
                ?: StatusLog.loss("splash-switch", "SplashManager.g 方法不存在")
        }

        StatusLog.loss("splash-listener", "旧目标 ce.f 在 20933 已不存在，改用 SplashCard\$u / le.i / le.d")
        var listenerCount = 0
        for (name in listOf(
            "com.kugou.android.app.boot.SplashCard\$u",
            "le.i",
            "le.d"
        )) {
            val cls = findClass(name) ?: continue
            for (method in cls.declaredMethods) {
                if (method.name != "onADFetch" && method.name != "onADFetchWithResult") continue
                hook(method, "splash-listener", before = { param ->
                    Flags.ensureFresh()
                    if (Flags.master && Flags.splash) {
                        StatusLog.hit("splash-listener", "$name#${method.name} 回调 onNoAD")
                        fireNoAd(param.thisObject)
                        param.result = null
                    }
                })
                listenerCount++
            }
        }
        if (listenerCount == 0) StatusLog.loss("splash-listener", "20933 未找到开屏广告回调")
    }

    private fun fireNoAd(listener: Any?) {
        if (listener == null) return
        try {
            val gdt = listener.javaClass.name == "le.d"
            val errorClass = findClass(
                if (gdt) "com.qq.e.comm.util.AdError"
                else "com.tencentmusic.ad.integration.error.AdError"
            ) ?: return
            val error = errorClass
                .getConstructor(Int::class.javaPrimitiveType, String::class.java)
                .newInstance(204, "no ad (ruizi)")
            listener.javaClass.methods
                .firstOrNull { it.name == "onNoAD" && it.parameterCount == 1 }
                ?.invoke(listener, error)
        } catch (t: Throwable) {
            StatusLog.loss("splash-listener", "调用 onNoAD 失败: ${t.message}")
        }
    }

    // ------------------------------------------------------------------ feed

    private fun installFeed() {
        try {
            val type = CopyOnWriteArrayList::class.java
            val add = type.getDeclaredMethod("add", Any::class.java)
            hook(add, "feed-list", before = { param ->
                Flags.ensureFresh()
                if (Flags.master && Flags.feed) {
                    val bean = param.args.getOrNull(0)
                    if (isFeedBean(bean) && isAdBean(bean)) {
                        StatusLog.hit("feed-list", "add 丢弃 ${bean!!.javaClass.simpleName}")
                        param.result = true
                    }
                }
            })

            val addAll = type.getDeclaredMethod("addAll", java.util.Collection::class.java)
            hook(addAll, "feed-list", before = { param ->
                Flags.ensureFresh()
                if (Flags.master && Flags.feed) {
                    val source = param.args.getOrNull(0) as? Collection<*>
                    if (source != null) {
                        val kept = source.filterNot { isFeedBean(it) && isAdBean(it) }
                        if (kept.size != source.size) {
                            StatusLog.hit("feed-list", "addAll 丢弃 ${source.size - kept.size} 条广告 bean")
                            param.args[0] = kept
                        }
                    }
                }
            })
        } catch (t: Throwable) {
            StatusLog.loss("feed-list", "信息流列表 hook 失败: ${t.message}")
        }

        // 20649 的 binder.c/d 在 20933 已换成具体广告 binder。
        StatusLog.loss("feed-card", "旧目标 binder.c/d#h0/g0 在 20933 已不是广告卡片，改用专用 binder")
        val binders = linkedMapOf(
            "com.kugou.android.app.newtingtab.binder.g0" to "h0", // TmeAdBean
            "com.kugou.android.app.newtingtab.binder.h0" to "g0", // TMEAutoAdBean
            "com.kugou.android.app.newtingtab.binder.h" to "k0",  // CompeteAdBean
            "com.kugou.android.app.newtingtab.binder.j" to "m0",  // InnerAdBean
            "com.kugou.android.app.newtingtab.binder.u" to "f0"   // MaskAdBean
        )
        var bindCount = 0
        for ((className, methodName) in binders) {
            val cls = findClass(className) ?: continue
            for (method in cls.declaredMethods) {
                if (method.name != methodName || method.parameterCount != 2) continue
                hook(method, "feed-card", after = { param ->
                    Flags.ensureFresh()
                    if (Flags.master && Flags.feed) collapse(param.args.getOrNull(0))
                })
                bindCount++
            }
        }
        if (bindCount == 0) StatusLog.loss("feed-card", "未找到 20933 的信息流广告 binder")
    }

    private fun collapse(holder: Any?) {
        val view = findItemView(holder) ?: return
        try {
            val lp: ViewGroup.LayoutParams = view.layoutParams ?: ViewGroup.LayoutParams(0, 0)
            lp.width = 0
            lp.height = 0
            view.layoutParams = lp
            view.visibility = View.GONE
            if (view is TextView) view.text = ""
            StatusLog.hit("feed-card", "折叠 ${holder!!.javaClass.simpleName}")
        } catch (t: Throwable) {
            StatusLog.loss("feed-card", "折叠卡片失败: ${t.message}")
        }
    }

    private fun findItemView(holder: Any?): View? {
        if (holder is View) return holder
        var cls: Class<*>? = holder?.javaClass
        while (cls != null && cls != Any::class.java) {
            try {
                val field = cls.getDeclaredField("itemView")
                field.isAccessible = true
                return field.get(holder) as? View
            } catch (_: Throwable) {
            }
            cls = cls.superclass
        }
        return null
    }

    // ------------------------------------------------------------------ mine

    private fun installMine() {
        val cls = findClass("com.kugou.android.ads.mine.dynamicbannerad.MineAdBannerMainDelegate")
        if (cls == null) {
            StatusLog.loss("mine", "找不到 MineAdBannerMainDelegate")
            return
        }
        StatusLog.loss("mine", "旧目标 i/i0 签名已变，改用 H()/i0()")
        var count = 0
        for (method in cls.declaredMethods) {
            val isData = method.name == "H" && method.parameterCount == 0 &&
                method.returnType != Void.TYPE
            val isApply = method.name == "i0" && method.parameterCount == 0
            if (!isData && !isApply) continue
            hook(method, "mine", before = { param ->
                Flags.ensureFresh()
                if (Flags.master && Flags.mine) {
                    StatusLog.hit("mine", "${method.name}() 跳过横幅")
                    param.result = null
                }
            })
            count++
        }
        if (count == 0) StatusLog.loss("mine", "未找到我的页横幅入口")
    }

    // --------------------------------------------------------------- comment

    private fun installComment() {
        val cls = findClass("com.kugou.android.app.player.comment.CommentADFragment")
        if (cls == null) {
            StatusLog.loss("comment", "找不到 CommentADFragment")
            return
        }
        StatusLog.loss("comment", "旧目标 ZT/cU/dU 在 20933 已消失，改用 QU/UU/VU")
        val targets = linkedMapOf("QU" to 3, "UU" to 1, "VU" to 2)
        var count = 0
        for (method in cls.declaredMethods) {
            if (targets[method.name] != method.parameterCount) continue
            hook(method, "comment", before = { param ->
                Flags.ensureFresh()
                if (Flags.master && Flags.comment) {
                    StatusLog.hit("comment", "跳过 ${method.name}")
                    param.result = null
                }
            })
            count++
        }
        if (count == 0) StatusLog.loss("comment", "未找到评论区广告方法")
    }

    // ---------------------------------------------------------------- search

    private fun installSearch() {
        val cls = findClass("com.kugou.android.netmusic.search.SearchMainFragment")
        if (cls == null) {
            StatusLog.loss("search", "找不到 SearchMainFragment")
            return
        }
        StatusLog.loss("search", "旧目标 Td 在 20933 改名为 Sd")
        var count = 0
        for (method in cls.declaredMethods) {
            if (method.name != "Sd" || method.parameterCount != 3) continue
            hook(method, "search", before = { param ->
                Flags.ensureFresh()
                if (Flags.master && Flags.search && param.args.all { it != null }) {
                    StatusLog.hit("search", "三参非空，跳过搜索 banner")
                    param.result = null
                }
            })
            count++
        }
        if (count == 0) StatusLog.loss("search", "未找到搜索 banner 方法")

        // 搜索首页顶部的「音乐推」横幅由 SearchBannerView 填充，与广告 SDK 的
        // BannerAdPresenter 是两条路径，这里一并拦掉。
        val bannerView = findClass("com.kugou.android.netmusic.search.banner.SearchBannerView")
        if (bannerView == null) {
            StatusLog.loss("search", "找不到 SearchBannerView")
            return
        }
        var viewCount = 0
        for (method in bannerView.declaredMethods) {
            if (method.name !in setOf("j", "k", "m", "n")) continue
            if (method.parameterCount !in 2..3) continue
            hook(method, "search", before = { param ->
                Flags.ensureFresh()
                if (Flags.master && Flags.search) {
                    StatusLog.hit("search", "跳过 SearchBannerView#${method.name}")
                    (param.thisObject as? View)?.visibility = View.GONE
                    param.result = null
                }
            })
            viewCount++
        }
        if (viewCount == 0) StatusLog.loss("search", "SearchBannerView 未找到填充方法")
    }

    // --------------------------------------------------------------- nav bars

    private fun installNav() {
        installBottomNav()
        installTopNav()
    }

    private fun installBottomNav() {
        val cls = findClass("com.kugou.common.base.manager.BottomTabManager")
        if (cls == null) {
            StatusLog.loss("nav-bottom", "找不到 BottomTabManager")
            return
        }
        val listMethod = cls.declaredMethods.firstOrNull {
            it.name == "i" && it.parameterCount == 0 && List::class.java.isAssignableFrom(it.returnType)
        }
        if (listMethod == null) {
            StatusLog.loss("nav-bottom", "BottomTabManager.i() 不存在")
        } else {
            hook(listMethod, "nav-bottom", after = { param ->
                Flags.ensureFresh()
                if (Flags.master) {
                    val list = param.result as? List<*> ?: return@hook
                    val keep = if (Flags.bottomKeep.isEmpty()) setOf("ting") else Flags.bottomKeep
                    val filtered = list.filter { item ->
                        item != null && keep.contains(typeOf(item))
                    }
                    if (filtered.size != list.size) {
                        param.result = filtered
                        StatusLog.hit(
                            "nav-bottom",
                            "底部保留 ${filtered.map { typeOf(it) }}，隐藏 ${list.size - filtered.size} 个"
                        )
                    }
                }
            })
        }

        // 当前选中的底部 tab 被隐藏时回退到首页
        val bottomView = findClass("com.kugou.android.app.additionalui.playingbar.BottomTabView")
        val setter = bottomView?.declaredMethods?.firstOrNull {
            it.name == "C" && it.parameterCount == 2 &&
                it.parameterTypes[0] == bottomView && it.parameterTypes[1] == String::class.java
        }
        if (setter == null) {
            StatusLog.loss("nav-bottom", "BottomTabView.C(BottomTabView,String) 不存在，隐藏当前 tab 时不回退")
        } else {
            hook(setter, "nav-bottom", before = { param ->
                Flags.ensureFresh()
                if (Flags.master) {
                    val type = param.args.getOrNull(1) as? String
                    val keep = if (Flags.bottomKeep.isEmpty()) setOf("ting") else Flags.bottomKeep
                    if (type != null && !keep.contains(type)) {
                        param.args[1] = "ting"
                        StatusLog.hit("nav-bottom", "当前 tab「$type」已隐藏，回退到首页")
                    }
                }
            })
        }

        // 构造时恢复的当前 tab 可能已被隐藏，这里同样回退
        if (bottomView != null) {
            for (ctor in bottomView.declaredConstructors) {
                hook(ctor, "nav-bottom", after = { param ->
                    Flags.ensureFresh()
                    if (Flags.master) {
                        val keep = if (Flags.bottomKeep.isEmpty()) setOf("ting") else Flags.bottomKeep
                        val view = param.thisObject
                        val field = bottomView.getDeclaredField("d").apply { isAccessible = true }
                        val current = field.get(view) as? String
                        if (current != null && !keep.contains(current)) {
                            field.set(view, "ting")
                            StatusLog.hit("nav-bottom", "构造时当前 tab「$current」已隐藏，回退到首页")
                        }
                    }
                })
            }
        }
    }

    private fun installTopNav() {
        val cls = findClass("com.kugou.android.app.tabting.x.manager.TingTabManager")
        if (cls == null) {
            StatusLog.loss("nav-top", "找不到 TingTabManager")
            return
        }
        val listMethod = cls.declaredMethods.firstOrNull {
            it.name == "k0" && it.parameterCount == 0 && List::class.java.isAssignableFrom(it.returnType)
        }
        if (listMethod == null) {
            StatusLog.loss("nav-top", "TingTabManager.k0() 不存在")
            return
        }
        hook(listMethod, "nav-top", after = { param ->
            Flags.ensureFresh()
            if (Flags.master && Flags.topKeep.isNotEmpty()) {
                val list = param.result as? List<*> ?: return@hook
                val keys = Flags.topKeep
                val names = keys.mapNotNull { Prefs.topTabs[it] }.toSet()
                val filtered = list.filter { item ->
                    if (item == null) return@filter false
                    val tabKey = stringGetter(item, "getTabKey")
                    val slug = stringGetter(item, "getSlug")
                    val name = stringGetter(item, "getName")
                    (tabKey != null && keys.contains(tabKey)) ||
                        (slug != null && keys.contains(slug)) ||
                        (name != null && names.contains(name))
                }
                if (filtered.size != list.size) {
                    param.result = filtered
                    StatusLog.hit(
                        "nav-top",
                        "顶部保留 ${filtered.mapNotNull { stringGetter(it, "getName") }}，隐藏 ${list.size - filtered.size} 个"
                    )
                }
            }
        })
    }

    private fun typeOf(item: Any?): String? = stringGetter(item, "getType")

    private fun stringGetter(obj: Any?, name: String): String? {
        if (obj == null) return null
        return try {
            obj.javaClass.methods.firstOrNull { it.name == name && it.parameterCount == 0 }
                ?.invoke(obj) as? String
        } catch (_: Throwable) {
            null
        }
    }

    // ------------------------------------------------------------- coin center

    private fun installCoin() {
        val activity = findClass("com.kugou.android.app.MediaActivity")
        if (activity == null) {
            StatusLog.loss("coin-page", "找不到 MediaActivity")
        } else {
            var count = 0
            activity.declaredMethods.firstOrNull { it.name == "onCreate" && it.parameterCount == 1 }
                ?.let { method ->
                    hook(method, "coin-page", after = { param ->
                        (param.thisObject as? android.app.Activity)?.let { CoinDriver.onMediaCreate(it) }
                    })
                    count++
                }
            activity.declaredMethods.firstOrNull { it.name == "onResume" && it.parameterCount == 0 }
                ?.let { method ->
                    hook(method, "coin-page", after = { param ->
                        (param.thisObject as? android.app.Activity)?.let { CoinDriver.onMediaResume(it) }
                    })
                    count++
                }
            activity.declaredMethods.firstOrNull { it.name == "onNewIntent" && it.parameterCount == 1 }
                ?.let { method ->
                    hook(method, "coin-page", after = { param ->
                        (param.thisObject as? android.app.Activity)?.let {
                            CoinDriver.onMediaNewIntent(it, param.args.getOrNull(0) as? android.content.Intent)
                        }
                    })
                    count++
                }
            StatusLog.installed("coin-page", "MediaActivity 生命周期 hook x$count")
        }

        val hippy = findClass("com.kugou.android.hippy.net.HippyWebBaseFragment")
        if (hippy == null) {
            StatusLog.loss("coin-dom", "找不到 HippyWebBaseFragment")
            return
        }
        val ready = hippy.declaredMethods.firstOrNull {
            it.name == "markPageReadyAndExecutePending" && it.parameterCount == 0
        }
        if (ready == null) {
            StatusLog.loss("coin-dom", "markPageReadyAndExecutePending 不存在")
            return
        }
        hook(ready, "coin-dom", after = { param ->
            val fragment = param.thisObject
            StatusLog.installed("coin-dom", "Hippy 页面就绪，尝试金币中心自动化")
            CoinDriver.onPageReady(fragment)
        })
    }

    // --------------------------------------------------------------- helpers

    private fun isFeedBean(value: Any?): Boolean =
        value != null && value.javaClass.name.startsWith(feedBeanPrefix)

    private fun isAdBean(value: Any?): Boolean {
        if (value == null) return false
        val cls = value.javaClass
        if (cls.simpleName.contains("AdBean")) return true
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            try {
                val field = cur.getDeclaredField("module")
                field.isAccessible = true
                val module = field.get(value)
                if (module is String && module.contains("_ad")) return true
            } catch (_: Throwable) {
            }
            cur = cur.superclass
        }
        return false
    }

    private fun findClass(name: String): Class<*>? = try {
        Class.forName(name, false, classLoader)
    } catch (_: Throwable) {
        null
    }

    private fun hook(
        method: java.lang.reflect.Member,
        key: String,
        before: ((XC_MethodHook.MethodHookParam) -> Unit)? = null,
        after: ((XC_MethodHook.MethodHookParam) -> Unit)? = null
    ) {
        try {
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        before?.invoke(param)
                    } catch (t: Throwable) {
                        StatusLog.loss(key, "${method.declaringClass.name}#${method.name} 异常: ${t.javaClass.simpleName}")
                    }
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    try {
                        after?.invoke(param)
                    } catch (t: Throwable) {
                        StatusLog.loss(key, "${method.declaringClass.name}#${method.name} 异常: ${t.javaClass.simpleName}")
                    }
                }
            })
            StatusLog.installed(key, "${method.declaringClass.name}#${method.name}")
        } catch (t: Throwable) {
            StatusLog.loss(key, "挂载 ${method.declaringClass.simpleName}#${method.name} 失败: ${t.message}")
        }
    }
}
