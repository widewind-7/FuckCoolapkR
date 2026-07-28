package org.fuck.coolapk.hook

import com.github.kyuubiran.ezxhelper.finders.MethodFinder.`-Static`.methodFinder
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import org.fuck.coolapk.CoolContext
import org.fuck.coolapk.base.BaseHook
import org.fuck.coolapk.config.CustomRuleConfig
import org.fuck.coolapk.utils.CustomCardBuilder
import org.fuck.coolapk.utils.OwnSP
import org.fuck.coolapk.utils.callMethod
import org.fuck.coolapk.utils.callStaticMethod
import org.fuck.coolapk.utils.findClassOrNull
import org.fuck.coolapk.utils.getInstance
import org.fuck.coolapk.utils.hasEnable
import org.fuck.coolapk.utils.hookAfterMethod
import org.fuck.coolapk.utils.hookBeforeMethod
import org.fuck.coolapk.utils.isNonNull
import org.fuck.coolapk.utils.isNull
import org.fuck.coolapk.utils.log
import org.fuck.coolapk.utils.setObjectField
import org.fuck.coolapk.utils.tryCallMethod
import org.fuck.coolapk.utils.tryOrNull
import org.fuck.coolapk.utils.tryWithXposedLog
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.reflect.Method
import kotlin.random.Random

class RemoveAds: BaseHook() {

    private val titleRemoveList = listOf(
        "猜你喜欢",
        "优惠券",
        "什么值得买",
        "优选",
        "好物试用", "酷友分享", "的好物"
    )
    private val extraRemoveList = listOf(
        "_AD",
        "_GOODS",
        "酷安小卖部",
        "欢迎分享使用体验",
        "Good.Name",
        "sponsorType",
        "tb.cn"
    )

    private val urlRemoveList = listOf(
        "goods",
        "taobao",
        "tb.cn",
        "jd.com"
    )

    private val templateRemoveList = listOf(
        "sponsorCard",
        "sponsorFeed",
        "sponsorArticleNews",
        "feedDetailReplySponsorCard"
    )

    private val customRules = arrayListOf<CustomRuleConfig.CustomRule>()

    // ========================================================
    // AutoValue_Feed 智能搜索
    // ========================================================
    private fun findAutoValueFeedClass(): Class<*>? {
        // 1. 精确类名
        "com.coolapk.market.model.\$\$AutoValue_Feed".findClassOrNull(CoolContext.classLoader)?.let {
            log("AutoValue_Feed found by exact name")
            return it
        }

        // 2. DexKit搜索
        val dexKit = CoolContext.dexKit
        if (dexKit != null) {
            // 搜索有getIncludeGoods方法的类
            val results = dexKit.findMethod {
                matcher {
                    name("getIncludeGoods", matchType = StringMatchType.Equals)
                }
                searchPackages("com.coolapk.market.model")
            }
            for (md in results) {
                val cn = md.className
                log("AutoValue_Feed candidate via DexKit: $cn")
                val clazz = cn.findClassOrNull(CoolContext.classLoader)
                if (clazz != null) return clazz
            }
        }

        log("AutoValue_Feed not found by any method", online = true)
        return null
    }

    private fun hookFeedGoods() {
        findAutoValueFeedClass()
            .isNull { log("❌ hookFeedGoods: AutoValue_Feed class not found") }
            .isNonNull { clazz ->
                clazz.methodFinder()
                    .filterByName("getIncludeGoods")
                    .firstOrNull()
                    .isNull { log("❌ Method getIncludeGoods not found") }
                    .isNonNull {
                        log("✓ Hook getIncludeGoods")
                        it.hookBeforeMethod { it.result = emptyList<Any>() }
                    }
            }
    }

    private fun hookBannerAds() {
        findAutoValueFeedClass()
            .isNull { log("❌ hookBannerAds: AutoValue_Feed class not found") }
            .isNonNull { clazz ->
                clazz.methodFinder().filterByName("getDetailSponsorCard")
                    .firstOrNull()
                    .isNull { log("❌ Method getDetailSponsorCard not found") }
                    .isNonNull {
                        log("✓ Hook getDetailSponsorCard")
                        it.hookBeforeMethod { it.result = null }
                    }
                clazz.methodFinder().filterByName("getHotSponsorCard")
                    .firstOrNull()
                    .isNull { log("❌ Method getHotSponsorCard not found") }
                    .isNonNull {
                        log("✓ Hook getHotSponsorCard")
                        it.hookBeforeMethod { it.result = null }
                    }
            }
    }

    // ========================================================
    // EntityAdHelper 智能搜索 - 多策略
    // ========================================================
    private fun findEntityAdHelperClass(): Class<*>? {
        // 策略1: 精确类名
        val exactName = "com.coolapk.market.view.ad.EntityAdHelper"
        exactName.findClassOrNull(CoolContext.classLoader)?.let {
            log("✓ EntityAdHelper found by exact name")
            return it
        }

        val dexKit = CoolContext.dexKit
        if (dexKit == null) {
            log("❌ DexKit is null, cannot search for EntityAdHelper")
            return null
        }

        // 策略2: DexKit搜索ad包中返回List且有2参数的方法
        val methods = dexKit.findMethod {
            matcher {
                paramCount(2)
                returnType("java.util.List")
            }
            searchPackages("com.coolapk.market.view.ad")
        }
        log("EntityAdHelper search strategy 2: found ${methods.size} methods")
        for (md in methods) {
            val cn = md.className
            val clazz = cn.findClassOrNull(CoolContext.classLoader)
            if (clazz != null) {
                log("✓ EntityAdHelper found via method search: $cn")
                return clazz
            }
        }

        // 策略3: 搜索任何包含"Ad"且在view.ad包下的类
        val classes3 = dexKit.findClass {
            searchPackages("com.coolapk.market.view.ad")
            matcher {
                className("Ad", matchType = StringMatchType.Contains)
            }
        }
        log("EntityAdHelper search strategy 3: found ${classes3.size} classes")
        for (cd in classes3) {
            val cn = cd.name
            val clazz = cn.findClassOrNull(CoolContext.classLoader)
            if (clazz != null) {
                log("✓ EntityAdHelper found via class name search: $cn")
                return clazz
            }
        }

        // 策略4: 搜索ad包下所有类（最宽泛）
        val classes4 = dexKit.findClass {
            searchPackages("com.coolapk.market.view.ad")
        }
        log("EntityAdHelper search strategy 4: found ${classes4.size} classes total in ad package")
        for (cd in classes4) {
            val cn = cd.name
            val clazz = cn.findClassOrNull(CoolContext.classLoader) ?: continue
            // 检查类中是否有返回List的方法
            try {
                val hasListReturn = clazz.declaredMethods.any {
                    it.returnType == List::class.java && it.parameterCount in 1..3
                }
                if (hasListReturn) {
                    log("✓ EntityAdHelper found via broad search: $cn")
                    return clazz
                }
            } catch (_: Exception) { }
        }

        log("❌ EntityAdHelper not found by any strategy", online = true)
        return null
    }

    // ========================================================
    // 广告SDK屏蔽 - 无条件执行
    // ========================================================
    private fun fuckADSdk() {
        log("=== Starting ad SDK blocking ===")

        // 穿山甲Pangle - 假appId
        "com.bytedance.sdk.openadsdk.TTAdConfig\$Builder".findClassOrNull(CoolContext.classLoader)
            .isNull { log("⚠ TTAdConfig\$Builder not found") }
            .isNonNull { clazz ->
                clazz.methodFinder().filterByName("appId")
                    .firstOrNull()
                    .isNull { log("⚠ Method appId not found") }
                    ?.hookBeforeMethod { param ->
                        param.args[0] = "000000000"
                        log("✓ Blocked Pangle appId")
                    }
            }

        // 各SDK init阻止
        tryBlockAdSdk("com.qq.e.comm.managers.GDTAdSdk", "init", "GDT")
        tryBlockAdSdk("com.kwad.sdk.api.KsAdSDK", "init", "Kuaishou")
        tryBlockAdSdk("com.beizi.ad.BeiZi", "init", "Beizi")
        tryBlockAdSdk("com.beizi.fusion.BeiZis", "init", "BeiziFusion")
        tryBlockAdSdk("com.miui.zeus.mimo.sdk.MimoSdk", "init", "Mimo")
        tryBlockAdSdk("com.kwai.ad.Sdk", "init", "KwaiAd")
        tryBlockAdSdk("com.bytedance.sdk.openadsdk.TTAdSdk", "init", "PangleSDK")
        tryBlockAdSdk("com.bytedance.sdk.openadsdk.pangle", "init", "PangleNew")
        tryBlockAdSdk("com.baidu.mobads.sdk.api.BaiduMobAd", "init", "BaiduMob")
        tryBlockAdSdk("com.sigmob.sdk.base.Sdk", "init", "Sigmob")
        tryBlockAdSdk("com.mbridge.msdk.MBridgeSDK", "init", "MBridge")

        // 开屏广告方法
        findShouldShowAdMethod()?.hookBeforeMethod {
            log("✓ Blocked shouldShowAd")
            it.result = false
        }

        log("=== Ad SDK blocking complete ===")
    }

    private fun tryBlockAdSdk(className: String, methodName: String, label: String) {
        className.findClassOrNull(CoolContext.classLoader)
            .isNull { /* log("⚠ $label ($className) not found") */ }
            .isNonNull { clazz ->
                tryWithXposedLog {
                    XposedBridge.hookAllMethods(clazz, methodName, XC_MethodReplacement.DO_NOTHING)
                    log("✓ Blocked $label.$methodName")
                }
            }
    }

    private fun findShouldShowAdMethod(): Method? {
        var cache = CoolContext.dexKitCache.getMethod("ShouldShowAd")
        cache?.let {
            it.getInstance(CoolContext.classLoader)?.let { method ->
                log("✓ Loaded Method shouldShowAd from cache")
                return method
            }
        }
        val dexKit = CoolContext.dexKit ?: run {
            log("❌ DexKit is null for shouldShowAd")
            return null
        }
        val result = dexKit.findMethod {
            matcher {
                usingStrings("SPLASH_AD_LAST_SHOW")
                returnType("boolean")
                paramTypes("android.content.Context")
            }
        }.firstOrNull()
        if (result == null) {
            log("❌ Method shouldShowAd not found")
            return null
        }
        log("✓ Found shouldShowAd via DexKit")
        return result.getMethodInstance(CoolContext.classLoader).also {
            CoolContext.dexKitCache.save("ShouldShowAd", it)
        }
    }

    private fun getBanner(): Any? {
        try {
            val url = OwnSP.ownSP.getString("bannerUrl", null)
                ?: "https://github.com/ejiaogl/FuckCoolapk/issues/13"
            val pic = OwnSP.ownSP.getString("bannerPic", null)
                ?: "https://cdn.jsdelivr.net/gh/ejiaogl/FuckCoolapk@master/art/316/316-2.png"
            val entityCardClass = "com.coolapk.market.model.EntityCard".findClassOrNull(CoolContext.classLoader)
                ?: return null
            val simpleEntityClass = "com.coolapk.market.model.SimpleEntity".findClassOrNull(CoolContext.classLoader)
                ?: return null
            val entity = simpleEntityClass
                .callStaticMethod("builder")
                ?.callMethod("setEntityType", "image_1")
                ?.callMethod("setUrl", url)
                ?.callMethod("setPic", pic)
                ?.callMethod("build")
                ?: return null
            return entityCardClass
                .callStaticMethod("builder")
                ?.callMethod("setEntityId", "114514")
                ?.callMethod("setEntityFixed", 1)
                ?.callMethod("setEntityTemplate", "imageCarouselCard_1")
                ?.callMethod("setEntityType", "card")
                ?.callMethod("setExtraData", null)
                ?.callMethod("setEntities", arrayListOf(entity))
                ?.callMethod("build")
        } catch (e: Exception) {
            log("getBanner failed: $e")
            return null
        }
    }

    private val hasEnableRemoveFeedAds by lazy { OwnSP.ownSP.getBoolean("removeFeedAds", false) }

    private fun shouldFilterAd(entityType: String?, title: String?, extraData: String?, url: String?, entityTemplate: String?, entities: String?): Boolean {
        if (!hasEnableRemoveFeedAds) return false
        if (entityType?.contains("_goods", ignoreCase = true) == true) return true
        if (titleRemoveList.any { title?.contains(it, ignoreCase = true) == true }) return true
        if (extraRemoveList.any { extraData?.contains(it, ignoreCase = true) == true }) return true
        if (urlRemoveList.any { url?.contains(it, ignoreCase = true) == true }) return true
        if (templateRemoveList.any { entityTemplate?.contains(it, ignoreCase = true) == true }) return true
        if (customRules.any { it.satisfy(entityType, title, extraData, url, entityTemplate, entities) }) return true
        return false
    }

    private fun filterEntities(entities: List<*>): List<*> {
        val newEntities = mutableListOf<Any>()
        for (entity in entities) {
            if (entity == null) continue
            val entityType = entity.callMethod("getEntityType") as? String
            val title = entity.callMethod("getTitle") as? String
            val extraData = (entity.callMethod("getExtraData")?.callMethod("toString") as? String)
                ?: (entity.callMethod("getExtraData") as? String)
            val url = entity.callMethod("getUrl") as? String
            val entityTemplate = entity.callMethod("getEntityTemplate") as? String
            if (!shouldFilterAd(entityType, title, extraData, url, entityTemplate, entity.toString())) {
                newEntities.add(entity)
            } else if (entityType == "iconButton") {
                newEntities.add(entity)
            }
        }
        return newEntities
    }

    private fun shouldFilterFeed(entityType: String?, entity: Any): Boolean {
        if (entityType == "feed") {
            val msg = entity.tryCallMethod("getMessage") as? String ?: return false
            return CoolContext.feedFilterRegex.any { msg.contains(Regex(it)) }
        }
        return false
    }

    // ========================================================
    // 核心过滤器
    // ========================================================
    private fun entityFilter() {
        val entityAdHelperClass = findEntityAdHelperClass()
        if (entityAdHelperClass == null) {
            log("========================================")
            log("❌ EntityAdHelper not found!")
            log("广告过滤将失效 - 启用debugLog查看Xposed日志")
            log("========================================")
            return
        }

        var method = entityAdHelperClass.methodFinder()
            .filterByParamCount(2)
            .filterByReturnType(List::class.java)
            .firstOrNull()

        if (method == null) {
            log("modifyData not found by exact signature, trying loose search")
            val candidates = entityAdHelperClass.methodFinder()
                .filterByReturnType(List::class.java)
                .toList()
            log("Found ${candidates.size} methods returning List")
            for (m in candidates) {
                log("  Method: ${m.name}(${m.parameterTypes.map { it.simpleName }.joinToString(", ")}) -> ${m.returnType.simpleName}")
                if (m.parameterTypes.size in 1..3) {
                    method = m
                    break
                }
            }
        }

        if (method == null) {
            log("❌ No suitable method found in EntityAdHelper", online = true)
            return
        }

        log("✓ Hooking ${method.name} in ${entityAdHelperClass.name}")
        val capturedMethod = method
        capturedMethod.hookAfterMethod { param ->
            val resultList = param.result as? List<*> ?: return@hookAfterMethod
            val newList = mutableListOf<Any>()
            var removedCount = 0
            for (item in resultList) {
                if (item == null) continue
                try {
                    val entityType = item.callMethod("getEntityType") as? String
                    val title = item.callMethod("getTitle") as? String
                    val extraData = (item.callMethod("getExtraData")?.callMethod("toString") as? String)
                        ?: (item.callMethod("getExtraData") as? String)
                    val url = item.callMethod("getUrl") as? String
                    val entityTemplate = item.callMethod("getEntityTemplate") as? String
                    val entities = tryOrNull {
                        arrayListOf<Any?>().also { list ->
                            (item.callMethod("getEntities") as? List<Any?>)?.let { list.addAll(it) }
                        }
                    } ?: arrayListOf()

                    hasEnable("removeFeedAdsDebug") {
                        log("----------removeFeedAdsDebug----------")
                        log("entityType: $entityType | title: $title")
                        log("extraData: $extraData | url: $url | entityTemplate: $entityTemplate")
                        log("----------end removeFeedAdsDebug----------")
                    }

                    if (entityType == "apk" || entityTemplate == "apkExpandListCard") {
                        newList.add(item)
                        continue
                    }

                    // 黑名单过滤
                    val skip = when (entityType) {
                        "feed" -> filterFeedByBlacklist(item)
                        "feed_reply" -> filterReplyByBlacklist(item)
                        else -> false
                    }
                    if (skip) {
                        removedCount++
                        continue
                    }

                    // 子实体过滤
                    if (entities.isNotEmpty()) {
                        val newEntities = filterEntities(entities)
                        item.setObjectField("entities", newEntities)
                        entities.clear()
                        entities.addAll(newEntities)
                        if (entityTemplate == "imageCarouselCard_1" && entities.isEmpty()) continue
                    }
                    val entitiesString = if (entities.isEmpty()) null else entities.toString()
                    when {
                        shouldFilterAd(entityType, title, extraData, url, entityTemplate, entitiesString) -> {
                            removedCount++
                            continue
                        }
                        shouldFilterFeed(entityType, item) -> {
                            removedCount++
                            continue
                        }
                        else -> newList.add(item)
                    }
                } catch (e: Exception) {
                    log("Exception when filter ads: $e")
                    newList.add(item)
                }
            }

            if (removedCount > 0) {
                log("✓ Filtered $removedCount ad items from feed")
            }

            // 插入自定义卡片
            if (CoolContext.shouldInsertHeadlineCard && !CoolContext.insertedHeadlineCard &&
                isMainOrSplash()) {
                getBanner()?.let {
                    if (newList.size > 3) {
                        newList.add(Random.nextInt(0, newList.size - 3) + 3, it)
                    }
                }
                CoolContext.insertedHeadlineCard = true
            }
            if (!CoolContext.insertedCustomCard && isMainOrSplash()) {
                CustomCardBuilder.build(OwnSP.ownSP.getString("customCard", "")!!)?.let { card ->
                    var flag = 0
                    if (card.random && newList.size > 3) {
                        flag = Random.nextInt(0, newList.size - 3) + 3
                    }
                    for (c in card.card) {
                        newList.add(flag, c)
                        flag++
                    }
                }
                CoolContext.insertedCustomCard = true
            }

            param.result = newList
        }
    }

    private fun filterFeedByBlacklist(item: Any): Boolean {
        if (OwnSP.ownSP.getBoolean("blacklist_noFeed", false)) {
            try {
                val userInfo = item.tryCallMethod("getUserInfo") ?: return false
                val uid = (userInfo.tryCallMethod("getUid") as? String)?.toLongOrNull() ?: return false
                val username = userInfo.tryCallMethod("getUserName") as? String
                if (CoolContext.uidBlacklist.contains(uid)) {
                    log("FeedFilter: $username($uid) is in blacklist")
                    return true
                }
            } catch (_: Throwable) { }
        }
        if (OwnSP.ownSP.getBoolean("topicBlacklist_noFeed", false)) {
            try {
                val topicList = arrayListOf<String>()
                (item.tryCallMethod("getAppName") as? String)?.let { topicList.add(it) }
                (item.callMethod("getRelationRows") as? List<*>)?.forEach { rel ->
                    (rel?.callMethod("getTitle") as? String)?.let { topicList.add(it) }
                }
                if (topicList.any { CoolContext.topicBlacklist.contains(it) }) {
                    log("FeedFilter: $topicList is in blacklist")
                    return true
                }
            } catch (_: Throwable) { }
        }
        if (OwnSP.ownSP.getBoolean("tagBlacklist_noFeed", false)) {
            try {
                val tags = (item.callMethod("getTags") as? String ?: "").split(",")
                if (tags.any { CoolContext.tagBlacklist.contains(it) }) {
                    log("FeedFilter: tags in blacklist")
                    return true
                }
            } catch (_: Throwable) { }
        }
        return false
    }

    private fun filterReplyByBlacklist(item: Any): Boolean {
        if (!OwnSP.ownSP.getBoolean("blacklist_noReply", false)) return false
        try {
            val userInfo = item.tryCallMethod("getUserInfo") ?: return false
            val uid = (userInfo.tryCallMethod("getUid") as? String)?.toLongOrNull() ?: return false
            val username = userInfo.tryCallMethod("getUserName") as? String
            if (CoolContext.uidBlacklist.contains(uid)) {
                log("FeedReplyFilter: $username($uid) is in blacklist")
                return true
            }
        } catch (_: Throwable) { }
        return false
    }

    private fun isMainOrSplash(): Boolean {
        val name = CoolContext.activity.javaClass.name
        return name == "com.coolapk.market.view.splash.SplashActivity" ||
                name == "com.coolapk.market.view.main.MainActivity"
    }

    // ========================================================
    // init - 无条件执行所有核心hook
    // ========================================================
    override fun init() {
        log("=== RemoveAds.init() ===")
        initCustomRules()
        // 无条件执行：banner广告过滤
        hasEnable("removeBannerAds") { hookBannerAds() }
        // 无条件执行：信息流核心过滤器
        entityFilter()
        // 无条件执行：好物过滤
        hasEnable("removeFeedGoods") { hookFeedGoods() }
        // 无条件执行：广告SDK屏蔽（包括开屏广告）
        fuckADSdk()
    }

    private fun initCustomRules() {
        customRules.addAll(CoolContext.rulesConfig.getAll())
    }
}