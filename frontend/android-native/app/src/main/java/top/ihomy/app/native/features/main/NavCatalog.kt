package top.ihomy.app.nativeclient.features.main

import top.ihomy.app.nativeclient.core.models.HomeModule

/** 模块入口:标题/分组沿用服务端 sys_home_module,路由映射对齐 frontend/src/utils/navModules.js */
data class ModuleEntry(
    val code: String,
    val title: String,
    val path: String,
    val category: String,
    val sortOrder: Int,
)

sealed interface ModuleDestination {
    data class NativeTarget(val target: NativeTabTarget) : ModuleDestination
    data class WebTarget(val path: String, val title: String) : ModuleDestination
}

enum class NativeTabTarget {
    ALBUM,
    SCHEDULE,
    TASKS,
    MEMBERS,
    SETTINGS,
}

object NavCatalog {
    const val GROUP_CONTENT = "content"
    const val GROUP_LIFE = "life"
    const val GROUP_FAMILY = "family"
    const val GROUP_SYSTEM = "system"

    val NAV_PATHS: Map<String, String> = linkedMapOf(
        "blog" to "/blog",
        "diary" to "/diary",
        "album" to "/album",
        "anniversary" to "/anniversary",
        "cinema" to "/cinema",
        "music" to "/music",
        "member" to "/member",
        "points" to "/points",
        "achievement" to "/achievements",
        "task" to "/task",
        "reminder" to "/reminder",
        "plan" to "/plan",
        "wish" to "/wish",
        "book" to "/book",
        "chat" to "/chat",
        "tree" to "/tree",
        "item" to "/item",
        "kitchen" to "/kitchen",
        "touch" to "/touch",
        "library" to "/library",
        "settings" to "/settings",
        "ops" to "/ops",
        "storage" to "/storage/files",
        "tools" to "/tools",
        "games" to "/games",
        "vault" to "/vault",
        "health" to "/health",
        "iot" to "/iot",
        "help" to "/help",
        "announcement" to "/announcement",
        "recycle" to "/recycle",
        "weather" to "/weather",
    )

    val FALLBACK_TITLES: Map<String, String> = mapOf(
        "blog" to "博客",
        "diary" to "日记",
        "album" to "相册",
        "anniversary" to "纪念日",
        "cinema" to "放映厅",
        "music" to "音乐",
        "member" to "成员",
        "points" to "积分",
        "achievement" to "成就",
        "task" to "任务",
        "reminder" to "提醒",
        "plan" to "计划",
        "wish" to "愿望",
        "book" to "记账",
        "chat" to "聊天室",
        "tree" to "家谱",
        "item" to "物品",
        "kitchen" to "厨房",
        "touch" to "一碰即达",
        "library" to "图书",
        "settings" to "设置",
        "storage" to "文件",
        "tools" to "工具箱",
        "games" to "游戏",
        "vault" to "保险箱",
        "health" to "健康",
        "iot" to "智能家居",
        "help" to "帮助",
        "announcement" to "公告",
        "recycle" to "回收站",
        "weather" to "天气",
    )

    val GROUP_ORDER: List<String> = listOf(GROUP_CONTENT, GROUP_LIFE, GROUP_FAMILY, GROUP_SYSTEM)
    val GROUP_LABELS: Map<String, String> = mapOf(
        GROUP_CONTENT to "内容",
        GROUP_LIFE to "生活",
        GROUP_FAMILY to "家庭",
        GROUP_SYSTEM to "系统",
    )

    /** 对齐 navModules.js 的分组归一:album→content,social→family,空→life */
    fun normalizeCategory(category: String?): String = when (category) {
        "album" -> GROUP_CONTENT
        "social" -> GROUP_FAMILY
        null, "" -> GROUP_LIFE
        else -> category
    }

    /**
     * 把 /home/dashboard 的模块列表整理成入口:过滤无路由映射/停用/运维入口,
     * 追加虚拟入口「天气」「帮助」(不在 sys_home_module 中,与 Web 导航一致)。
     * 原生版不提供运维入口,因此无论 hasOps 如何都不追加 /ops。
     */
    fun entries(modules: List<HomeModule>, hasOps: Boolean = false): List<ModuleEntry> {
        val list = modules
            .filter { it.enabled != 0 && NAV_PATHS.containsKey(it.code) && it.code != "ops" && it.code != "settings" }
            .map { module ->
                ModuleEntry(
                    code = module.code,
                    title = module.title.ifBlank { FALLBACK_TITLES[module.code] ?: module.code },
                    path = NAV_PATHS[module.code] ?: module.path.orEmpty(),
                    category = normalizeCategory(module.category),
                    sortOrder = module.sortOrder,
                )
            }
            .toMutableList()
        // 对齐 navModules.js rawNavItems:设置/帮助/天气/运维为不入 sys_home_module 的虚拟入口
        list.add(ModuleEntry("settings", "设置", "/settings", GROUP_SYSTEM, 90))
        if (list.none { it.code == "weather" }) {
            list.add(ModuleEntry("weather", "天气", "/weather", GROUP_LIFE, 15))
        }
        if (list.none { it.code == "help" }) {
            list.add(ModuleEntry("help", "帮助", "/help", GROUP_SYSTEM, 92))
        }
        // 原生版不做运维入口(计划 §3):hasOps 仅为签名兼容保留
        return list.sortedBy { it.sortOrder }
    }

    fun groups(entries: List<ModuleEntry>): List<Pair<String, List<ModuleEntry>>> =
        GROUP_ORDER.mapNotNull { category ->
            val items = entries.filter { it.category == category }
            if (items.isEmpty()) null else category to items
        }

    fun destinationFor(entry: ModuleEntry): ModuleDestination = when (entry.code) {
        "album" -> ModuleDestination.NativeTarget(NativeTabTarget.ALBUM)
        "reminder", "plan", "anniversary" -> ModuleDestination.NativeTarget(NativeTabTarget.SCHEDULE)
        "task" -> ModuleDestination.NativeTarget(NativeTabTarget.TASKS)
        "member", "tree" -> ModuleDestination.NativeTarget(NativeTabTarget.MEMBERS)
        "settings" -> ModuleDestination.NativeTarget(NativeTabTarget.SETTINGS)
        else -> ModuleDestination.WebTarget(entry.path, entry.title)
    }
}
