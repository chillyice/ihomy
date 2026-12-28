package top.ihomy.app.nativeclient.features.health

import android.app.Activity
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class HealthAvailability(
    val available: Boolean,
    val provider: String = "",
    val status: Int = -1,
    val huaweiStatus: String = "",
)

data class HealthGroupStatus(
    val provider: String,
    val groups: Map<String, Boolean>,
    val granted: List<String>,
)

data class HealthLastSync(
    val at: Long,
    val ok: Boolean,
    val message: String,
    val groups: List<String>,
    val auto: Boolean,
    val tokenSet: Boolean,
)

data class HealthSyncOutcome(
    val accepted: Int,
    val duplicated: Int,
    val rejected: Int,
    val skipped: Int,
    val requests: Int,
    val provider: String,
    val groups: List<String>,
)

/**
 * 健康数据桥(Android):Health Connect / HMS Health Kit 授权、读增量、上报本站。
 * 与旧 Capacitor 壳 HealthDataPlugin 保持同一套口径;UI 只调用这一层。
 */
object HealthDataManager {
    val GROUPS: List<String> = HealthConnectReader.GROUPS

    /** 当前机型用哪条数据链;null = 两条都不可用 */
    fun providerOf(ctx: Context): String? {
        if (HealthConnectReader.isAvailable(ctx)) return HealthConnectReader.PROVIDER
        if (HuaweiHealthReader.isAvailable(ctx)) return HuaweiHealthReader.PROVIDER
        return null
    }

    private fun huaweiActive(ctx: Context): Boolean = HuaweiHealthReader.PROVIDER == providerOf(ctx)

    fun availability(ctx: Context): HealthAvailability {
        val provider = providerOf(ctx)
        return HealthAvailability(
            available = provider != null,
            provider = provider.orEmpty(),
            status = if (huaweiActive(ctx)) -1 else HealthConnectReader.sdkStatus(ctx),
            huaweiStatus = HuaweiHealthReader.sdkStatus(ctx),
        )
    }

    suspend fun groupStatus(ctx: Context, groups: List<String>): HealthGroupStatus = withContext(Dispatchers.IO) {
        val wanted = normalizeGroups(groups)
        val huawei = huaweiActive(ctx)
        val status = if (huawei) {
            HuaweiHealthReader.groupStatusBlocking(ctx, wanted)
        } else {
            HealthConnectReader.groupStatusBlocking(ctx, wanted)
        }
        val granted = status.filterValues { it }.keys.toList()
        HealthPrefs.setGroups(ctx, granted)
        HealthGroupStatus(
            provider = if (huawei) HuaweiHealthReader.PROVIDER else HealthConnectReader.PROVIDER,
            groups = status,
            granted = granted,
        )
    }

    suspend fun grantedGroups(ctx: Context, groups: List<String>): List<String> = withContext(Dispatchers.IO) {
        val wanted = normalizeGroups(groups)
        if (huaweiActive(ctx)) {
            HuaweiHealthReader.grantedGroupsBlocking(ctx, wanted)
        } else {
            HealthConnectReader.grantedGroupsBlocking(ctx, wanted)
        }
    }

    /** Health Connect 系统授权弹窗 Intent(Compose rememberLauncherForActivityResult 使用) */
    fun requestPermissionsIntent(ctx: Context, groups: List<String>): Intent =
        HealthConnectReader.requestPermissionsIntent(ctx, normalizeGroups(groups))

    fun permissionsFor(groups: List<String>, background: Boolean = false): Set<String> =
        HealthConnectReader.permissionsFor(if (groups.isEmpty()) emptyList() else normalizeGroups(groups), background)

    internal fun refreshDue(owner: String, stored: String, last: Long, now: Long): Boolean =
        owner.isNotBlank() && owner == stored && (last <= 0 || now - last !in 0L until 3_600_000L)

    /** 不支持后台读取或仅授予了前台权限时，回到应用仍可自动同步。 */
    suspend fun refreshIfNeeded(ctx: Context, owner: String) = withContext(Dispatchers.IO) {
        if (!HealthPrefs.autoSync(ctx) || !refreshDue(owner, HealthPrefs.owner(ctx), HealthPrefs.lastSyncAt(ctx), System.currentTimeMillis())) return@withContext
        val token = HealthPrefs.token(ctx)
        if (token.isBlank()) return@withContext
        runCatching { syncNow(ctx, token, 7) }
    }

    fun requestHuaweiAuthorization(
        activity: Activity,
        groups: List<String>,
        onDone: (List<String>) -> Unit,
        onError: (String) -> Unit,
    ) {
        HuaweiHealthReader.requestAuthorization(activity, normalizeGroups(groups), onDone, onError)
    }

    suspend fun syncNow(ctx: Context, token: String, days: Int = 90, groups: List<String> = GROUPS): HealthSyncOutcome =
        withContext(Dispatchers.IO) {
            val provider = providerOf(ctx)
                ?: throw IllegalStateException("本机没有可用的健康数据服务")
            val granted = if (HuaweiHealthReader.PROVIDER == provider) {
                HuaweiHealthReader.grantedGroupsBlocking(ctx, normalizeGroups(groups))
            } else {
                HealthConnectReader.grantedGroupsBlocking(ctx, normalizeGroups(groups))
            }
            if (granted.isEmpty()) throw IllegalStateException("还没有授权任何健康数据分组")
            HealthPrefs.setGroups(ctx, granted)
            try {
                val result = HealthSyncer.run(ctx, token, granted, days, provider)
                HealthSyncOutcome(
                    accepted = result.optInt("accepted", 0),
                    duplicated = result.optInt("duplicated", 0),
                    rejected = result.optInt("rejected", 0),
                    skipped = result.optInt("skipped", 0),
                    requests = result.optInt("requests", 0),
                    provider = provider,
                    groups = granted,
                )
            } catch (e: Exception) {
                if (!token.startsWith("hk_") || token == HealthPrefs.token(ctx)) HealthPrefs.markSync(ctx, false, "同步失败")
                throw e
            }
        }

    fun lastSync(ctx: Context): HealthLastSync = HealthLastSync(
        at = HealthPrefs.lastSyncAt(ctx),
        ok = HealthPrefs.lastOk(ctx),
        message = HealthPrefs.lastMessage(ctx),
        groups = HealthPrefs.groups(ctx),
        auto = HealthPrefs.autoSync(ctx),
        tokenSet = HealthPrefs.token(ctx).isNotEmpty(),
    )

    /** 开启时必须带页面生成的 hk_ 长期令牌;关闭即清令牌并撤掉排期 */
    fun setAutoSync(ctx: Context, enabled: Boolean, token: String?, groups: List<String>) {
        if (enabled) {
            require(!token.isNullOrBlank() && token.startsWith("hk_")) { "令牌无效" }
            require(groups.isNotEmpty()) { "请先授权" }
            HealthPrefs.setToken(ctx, token.trim())
            if (groups.isNotEmpty()) HealthPrefs.setGroups(ctx, groups)
        } else {
            HealthPrefs.setToken(ctx, "")
        }
        HealthSyncWorker.applyAutoSync(ctx, enabled)
    }

    /** 登出清理:撤排期 + 清令牌,避免换人登录后继续往上一个账号传健康数据 */
    fun clearAutoSync(ctx: Context) {
        HealthPrefs.setToken(ctx, "")
        HealthPrefs.setAutoSync(ctx, false)
        HealthSyncWorker.cancel(ctx)
    }

    private fun normalizeGroups(groups: List<String>): List<String> {
        val out = groups.map { it.trim().uppercase() }.filter { it.isNotEmpty() && it in GROUPS }.distinct()
        return out.ifEmpty { GROUPS }
    }
}
