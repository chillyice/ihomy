<!-- 左侧导航栏:图标+文字,按 category 分组,hover 放大阴影加深 -->
<!-- 全局挂载(含沉浸式页),替代原顶部导航 -->
<template>
  <aside class="app-sidebar" :class="{ collapsed, 'dragging-edge': widgetDragging && !crossedEdge }">
    <!-- 顶部:家庭封面 + 家庭名 + 折叠按钮 -->
    <div class="sidebar-head">
      <span class="sidebar-brand" v-a11y-click @click="$router.push('/')">
        <FamilyCover :src="appStore.family?.coverImage" :fallback="appIcon.image" class="brand-cover" />
        <span class="brand-text">{{ familyName || 'ihomy' }}</span>
      </span>
      <span
        class="sidebar-toggle"
        v-a11y-click
        @click="collapsed = !collapsed"
        :title="collapsed ? $t('common.expand') : $t('common.collapse')"
      >
        <el-icon><Fold v-if="!collapsed" /><Expand v-else /></el-icon>
      </span>
    </div>

    <!-- 上次在做:宽屏电脑停靠在侧栏;平板/窄窗口改由 App.vue 的浮卡展示 -->
    <LastDoingCard v-if="showDockCard" variant="dock" :compact="collapsed" />

    <!-- 导航列表 -->
    <nav class="sidebar-nav">
      <!-- 编辑态:没有对应导航项的组件(资产卡)从这里拖入首页 -->
      <div v-if="appStore.homeEditMode" class="nav-group">
        <div v-if="!collapsed" class="group-label">{{ $t('home.dashboard.widgetLibrary') }}</div>
        <div v-for="w in EXTRA_WIDGETS" :key="w.type" class="nav-item-wrap">
          <div class="nav-item widget-src" :title="extraLabel(w)" v-a11y-click @pointerdown="startWidgetDrag(w.type, $event)">
            <span class="nav-icon"
              ><el-icon><component :is="w.icon" /></el-icon
            ></span>
            <span v-if="!collapsed" class="nav-text">{{ extraLabel(w) }}</span>
          </div>
        </div>
      </div>
      <div v-for="g in groupedModules" :key="g.category" class="nav-group">
        <div v-if="!collapsed && g.items.length" class="group-label">{{ g.label }}</div>
        <div v-for="m in g.items" :key="m.code" class="nav-item-wrap">
          <div
            class="nav-item"
            :class="{ active: isActive(m.path, route), 'widget-src': appStore.homeEditMode && widgetType(m.code) }"
            :title="m.title"
            v-a11y-click
            @click="appStore.homeEditMode ? null : navigate(m.path)"
            @pointerdown="appStore.homeEditMode && widgetType(m.code) && startWidgetDrag(widgetType(m.code), $event)"
          >
            <span class="nav-icon">
              <svg v-if="m.code === 'settings'" viewBox="0 0 24 24" width="18" height="18" fill="currentColor">
                <path
                  d="M12 2L9.5 4.5L6 4L5 7.5L2 9.5L3.5 13L2 16.5L5 18.5L6 22L9.5 21.5L12 24L14.5 21.5L18 22L19 18.5L22 16.5L20.5 13L22 9.5L19 7.5L18 4L14.5 4.5L12 2ZM12 16A4 4 0 1 1 12 8A4 4 0 0 1 12 16Z"
                />
              </svg>
              <el-badge v-else-if="m.code === 'ops'" :value="ossUpdateCount" :hidden="!ossUpdateCount" :max="99" class="nav-badge">
                <svg viewBox="0 0 24 24" width="18" height="18" fill="currentColor">
                  <path d="M3 4H21V16H3V4ZM5 6V14H19V6H5ZM2 18H22V20H2V18Z" />
                </svg>
              </el-badge>
              <el-badge v-else-if="m.code === 'chat'" :value="chatUnread" :hidden="!chatUnread" :max="99" class="nav-badge">
                <el-icon><component :is="iconComp(m.code)" /></el-icon>
              </el-badge>
              <el-icon v-else><component :is="iconComp(m.code)" /></el-icon>
            </span>
            <span v-if="!collapsed" class="nav-text">{{ m.title }}</span>
          </div>
        </div>
      </div>
    </nav>

    <!-- 底部:主题/台灯/语言/用户 -->
    <div class="sidebar-foot">
      <div class="foot-row">
        <span class="foot-btn" v-a11y-click :title="themeStore.isDusk ? $t('theme.dawn') : $t('theme.dusk')" @click="onTheme">
          <el-icon><Sunny v-if="!themeStore.isDusk" /><Moon v-else /></el-icon>
        </span>
        <!-- 台灯三态开关:auto(自动)/on(常开)/off(关闭);关灯时冷蓝微光便于定位 -->
        <span
          class="foot-btn"
          v-a11y-click
          :class="{ 'lamp-on': lampMode !== 'off', 'lamp-off': lampMode === 'off' }"
          :aria-disabled="!sunLight?.lampAvailable.value"
          :title="
            t('sidebar.lamp') +
            ': ' +
            (lampMode === 'auto' ? t('sidebar.lampAuto') : lampMode === 'on' ? t('sidebar.lampOn') : t('sidebar.lampOff'))
          "
          @click="toggleLamp"
        >
          {{ lampMode === 'auto' ? '🌑' : lampMode === 'on' ? '💡' : '⬛' }}
        </span>
        <!-- 光影效果开关 -->
        <span
          class="foot-btn"
          v-a11y-click
          :class="{ 'lamp-on': sunLight?.shadowEnabled?.value }"
          :aria-disabled="sunLight?.controlsLocked.value"
          :title="sunLight?.shadowEnabled?.value ? t('sidebar.lightEffectOn') : t('sidebar.lightEffectOff')"
          @click="toggleLightEffect"
        >
          {{ sunLight?.shadowEnabled?.value ? '☀' : '☁' }}
        </span>
        <span class="foot-btn" v-a11y-click :title="$t('sidebar.language')" @click="onLang">
          {{ locale === 'en' ? 'EN' : '中' }}
        </span>
        <el-popover v-if="userStore.isLoggedIn" placement="top-end" :width="340" trigger="click" @show="loadNotifications">
          <template #reference>
            <el-badge :value="unreadCount" :hidden="!unreadCount" class="foot-badge">
              <span class="foot-btn" v-a11y-click :title="$t('sidebar.message')"
                ><el-icon><Bell /></el-icon
              ></span>
            </el-badge>
          </template>
          <div class="notify-panel">
            <div class="notify-head">
              <span>{{ $t('nav.notifications') }}</span>
              <el-button v-if="notifications.length" text size="small" @click="markAllRead">{{ $t('nav.allRead') }}</el-button>
            </div>
            <div v-if="notifications.length" class="notify-list">
              <div
                v-a11y-click
                v-for="n in notifications"
                :key="n.id"
                class="notify-item"
                :class="{ unread: !n.isRead }"
                @click="onNotifyClick(n)"
              >
                <div class="notify-type">{{ t(notificationTypeKey(n.type)) }}</div>
                <div class="notify-content">{{ n.content }}</div>
                <div class="notify-time">{{ notifyTime(n.createdAt) }}</div>
              </div>
            </div>
            <el-empty v-else :description="$t('nav.noNotification')" :image-size="60" />
          </div>
        </el-popover>
      </div>
      <div class="foot-user-row">
        <el-dropdown
          v-if="userStore.isLoggedIn"
          trigger="click"
          @command="onUserCommand"
          placement="top-start"
          popper-class="sidebar-user-popper"
          @visible-change="onDropdownVisible"
        >
          <span class="foot-user" v-a11y-click>
            <el-avatar :size="28" :src="userInfo?.avatar">{{ (userInfo?.nickname || 'U').charAt(0) }}</el-avatar>
            <span v-if="!collapsed" class="user-name">{{ userInfo?.nickname || t('sidebar.me') }}</span>
          </span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="profile">{{ $t('settings.profile') }}</el-dropdown-item>
              <el-dropdown-item command="settings">{{ $t('nav.settings') }}</el-dropdown-item>
              <div v-if="families.length > 1" class="family-switch-wrapper">
                <el-dropdown-item class="family-switch-trigger">
                  {{ $t('nav.switchFamily') }}
                  <el-icon class="el-icon--right"><ArrowRight /></el-icon>
                </el-dropdown-item>
                <div class="family-switch-panel">
                  <div
                    v-a11y-click
                    v-for="f in families"
                    :key="f.familyId"
                    class="family-switch-item"
                    :class="{ active: f.isCurrent }"
                    @click="switchFamily(f.familyId)"
                  >
                    <span>{{ f.name }}</span>
                    <el-icon v-if="f.isCurrent"><Check /></el-icon>
                  </div>
                </div>
              </div>
              <el-dropdown-item divided command="logout">{{ $t('nav.logout') }}</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <span v-else class="foot-btn" v-a11y-click @click="$router.push('/login')">{{ $t('home.loginRegister') }}</span>
        <span
          v-if="userStore.isLoggedIn && route.path === '/home'"
          class="edit-mode-btn"
          v-a11y-click
          :class="{ active: appStore.homeEditMode }"
          :title="appStore.homeEditMode ? t('sidebar.exitEdit') : t('sidebar.editHome')"
          @click="appStore.toggleHomeEditMode()"
        >
          <!-- 四个圆角方块(2×2 网格):桌面布局编辑语义;内联 SVG 替代 EP 图标(性能规范) -->
          <svg viewBox="0 0 24 24" width="18" height="18" fill="currentColor">
            <rect x="3" y="3" width="8" height="8" rx="2" />
            <rect x="13" y="3" width="8" height="8" rx="2" />
            <rect x="3" y="13" width="8" height="8" rx="2" />
            <rect x="13" y="13" width="8" height="8" rx="2" />
          </svg>
        </span>
        <!-- 非首页:编辑按钮位置显示迷你天气(图标+当前温度;有预警时显示最高级别颜色的三角叹号;悬浮看天气详情与全部预警) -->
        <el-tooltip v-else-if="sidebarWeather" placement="top-end" popper-class="mini-weather-popper">
          <template #content>
            <div class="mw-tip">
              <div class="mw-tip-head">
                <span class="mw-tip-city">{{ sidebarWeather.city || $t('weatherPage.title') }}</span>
                <i v-if="sidebarWeather.iconCode" :class="'qi-' + sidebarWeather.iconCode" aria-hidden="true"></i>
                <b v-if="sidebarWeather.temp != null" class="mw-tip-temp">{{ sidebarWeather.temp }}°</b>
              </div>
              <div v-if="sidebarWeather.text" class="mw-tip-text">{{ sidebarWeather.text }}</div>
              <div v-if="tipReadings.length" class="mw-tip-meta">
                <span v-for="r in tipReadings" :key="r">{{ r }}</span>
              </div>
              <div v-if="sidebarWarnings.length" class="mw-tip-warns">
                <div v-for="w in sidebarWarnings" :key="w.id" class="mw-warn-row">
                  <span class="mw-warn-dot" :style="{ background: warnLevelColor(w.level) }"></span>
                  <span
                    >{{ w.typeName }} {{ w.level }}{{ $t('sidebar.warning') }} {{ (w.startTime || '').slice(5, 16) }} ~
                    {{ (w.endTime || '').slice(5, 16) }}</span
                  >
                </div>
              </div>
            </div>
          </template>
          <span class="mini-weather" v-a11y-click :aria-label="tipAriaLabel" @click="$router.push('/weather')">
            <i :class="'qi-' + sidebarWeather.iconCode" class="mw-icon"></i>
            <span v-if="!collapsed" class="mw-temp">{{ sidebarWeather.temp }}°</span>
            <span v-if="topWarningBadge" class="mw-warn-badge" :style="{ color: warnLevelColor(topWarningBadge.level) }">
              <WarnTriangle />
            </span>
          </span>
        </el-tooltip>
      </div>
    </div>
  </aside>
</template>

<script setup>
import { ref, computed, inject, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'
import { useChatStore } from '@/stores/chat'
import { useWidgetDrag } from '@/utils/useWidgetDrag'
import { notificationApi, authApi, opsApi } from '@/api'
import { ElMessage } from 'element-plus'
import { Sunny, Moon, Bell, Fold, Expand, ArrowRight, Check, Wallet } from '@element-plus/icons-vue'
import WarnTriangle from '@/components/WarnTriangle.vue'
import { iconComp, buildNavGroups, isActive } from '@/utils/navModules'
import { formatRelativeTime } from '@/utils/datetime'
import { todayString } from '@/utils/scheduleCalendar'
import { notificationTypeKey } from '@/utils/notificationType'
import { useDisplayMode } from '@/composables/useDisplayMode'
import { isFeatureVisibleNow } from '@/composables/useFeatureGates'
import { useDevice } from '@/composables/useDevice'
import { lastDoingMode } from '@/utils/lastDoing'
import LastDoingCard from '@/components/lastdoing/LastDoingCard.vue'

import { applyLocale } from '@/i18n'
import { useThemeStore } from '@/stores/theme'
import { useAppIconStore } from '@/stores/appIcon'
import FamilyCover from '@/components/FamilyCover.vue'
import { SUN_LIGHT_KEY } from '@/utils/useSunLight'
import { warnLevelColor, topWarning } from '@/utils/dict'

const router = useRouter()
const route = useRoute()
const appStore = useAppStore()
const chatStore = useChatStore()
const userStore = useUserStore()
const { isChild } = useDisplayMode()
const { locale, t } = useI18n()
const { startDrag: startWidgetDrag, dragging: widgetDragging, crossed: crossedEdge } = useWidgetDrag()
const { isWide } = useDevice()
// 宽屏电脑才停靠;平板/窄窗口由全局浮卡接管,避免同一份内容出现两次
const showDockCard = computed(() => userStore.isLoggedIn && lastDoingMode({ isMobile: false, isWide: isWide.value }) === 'dock')

const WIDGET_MAP = {
  blog: 'feed',
  task: 'task',
  points: 'today',
  weather: 'weather',
  anniversary: 'anni',
  kitchen: 'recipe',
  item: 'search',
  wish: 'wish',
  book: 'finance',
  album: 'album',
  health: 'health',
}
const widgetType = (code) => WIDGET_MAP[code] || null

// 没有对应导航项的首页组件(资产卡):编辑态在侧栏顶部给一个可拖入的组件库入口
const EXTRA_WIDGETS = [{ type: 'asset', labelKey: 'home.dashboard.asset', icon: Wallet }]
const extraLabel = (w) => t(w.labelKey)

// 注入全局光影状态(与 SunLightLayer 共享同一实例);导航栏只用台灯开关,其余设置在 Settings 页
const sunLight = inject(SUN_LIGHT_KEY)
const { lampMode, toggleLamp } = sunLight || {}
// 迷你天气(非首页时显示在编辑按钮位置):简版天气 + 预警徽标
const sidebarWeather = computed(() => sunLight?.weather?.value || null)
const sidebarWarnings = computed(() => sunLight?.weatherDetail?.value?.warning || [])
const topWarningBadge = computed(() => topWarning(sidebarWarnings.value))

// 迷你天气悬浮详情:今日高低温、体感、湿度、风;缺项逐条跳过(天气接口失败时只剩城市与温度)
const sidebarNowFull = computed(() => sidebarWeather.value?.nowFull || null)
const sidebarToday = computed(() => sunLight?.weatherDetail?.value?.daily?.[0] || null)
const tipReadings = computed(() => {
  const rows = []
  const today = sidebarToday.value
  if (today?.tempMax != null || today?.tempMin != null) {
    rows.push(`↑ ${today?.tempMax ?? '—'}°  ↓ ${today?.tempMin ?? '—'}°`)
  }
  const full = sidebarNowFull.value
  if (full?.feelsLike != null) rows.push(`${t('weatherPage.feelsLike')} ${full.feelsLike}°`)
  if (full?.humidity != null) rows.push(`${t('weatherPage.humidity')} ${full.humidity}%`)
  if (full?.windDir) rows.push(`${full.windDir} ${full.windScale ?? ''}${t('weatherPage.level')}`)
  return rows
})
const tipAriaLabel = computed(() => {
  const w = sidebarWeather.value
  if (!w) return ''
  return [w.city, w.text, w.temp != null ? `${w.temp}°` : '', ...tipReadings.value].filter(Boolean).join(' ')
})
// 光影总开关:全量切换 5 项特效(对齐 MobileMePage 同款开关语义),
// 只切 shadowEnabled 会导致"关闭所有特效"后 blobs/毛玻璃/台灯/天气仍运行(频闪排查踩坑)
const toggleLightEffect = () => {
  if (!sunLight || sunLight.controlsLocked.value) return
  const on = !sunLight.shadowEnabled.value
  sunLight.shadowEnabled.value = on
  sunLight.blobsEnabled.value = on
  sunLight.weatherEffectEnabled.value = on
  sunLight.glassEnabled.value = on
  sunLight.lampMode.value = on ? 'auto' : 'off'
}

const collapsed = ref(false)
const themeStore = useThemeStore()
const appIcon = useAppIconStore()

const familyName = computed(() => appStore.familyName)
const userInfo = computed(() => userStore.userInfo)

// 导航分组:复用共享单一数据源(NAV_PATHS + 分组规则),此处只做渲染
const groupedModules = computed(() =>
  buildNavGroups(appStore.modules, {
    hasOps: userStore.isOps || userStore.isOwner,
    child: isChild.value,
    isVisible: isFeatureVisibleNow,
  }),
)

const navigate = (path) => {
  if (route.path === path) return
  router.push(path)
}

// 主题切换(晨/暮)
const onTheme = () => {
  themeStore.toggleMode()
  ElMessage.info({ message: t('sidebar.manualTheme'), duration: 4000 })
}

// 语言切换
const onLang = () => {
  const next = locale.value === 'en' ? 'zh-CN' : 'en'
  applyLocale(next)
  ElMessage.success(next === 'en' ? 'Language switched' : '语言已切换')
}

// 通知
const unreadCount = ref(0)
// 聊天未读:全局 WS 连接在 stores/chat.js,浮窗展开或进 /chat 时自动清零
const chatUnread = computed(() => chatStore.totalUnread)
const notifications = ref([])
const loadUnread = async () => {
  if (!userStore.isLoggedIn) return
  try {
    unreadCount.value = await notificationApi.unreadCount()
  } catch (e) {}
}
// 开源组件可升级数(仅 OPS,导航角标)
// 判定必须用 isOps(系统级 OPS 角色绑定):家庭 OWNER 的权限数组带 ops:view 却无 OPS 绑定,
// 后端 OpsAccessFilter 按 OPS 绑定放行 → 会 403,每个页面白弹一次「无权限访问」
const ossUpdateCount = ref(0)
const loadOssUpdateCount = async () => {
  if (!userStore.isOps) return
  try {
    const sum = await opsApi.ossSummary()
    ossUpdateCount.value = sum?.updatable ?? 0
  } catch (e) {}
}
const loadNotifications = async () => {
  try {
    notifications.value = await notificationApi.list()
    await loadUnread()
  } catch (e) {}
}
const markAllRead = async () => {
  await notificationApi.markAllRead()
  notifications.value = notifications.value.map((n) => ({ ...n, isRead: 1 }))
  unreadCount.value = 0
}
const onNotifyClick = async (n) => {
  if (!n.isRead) {
    await notificationApi.markRead(n.id)
    n.isRead = 1
    await loadUnread()
  }
  if (n.contentType === 'blog') router.push(`/blog/${n.contentId}`)
  else if (n.contentType === 'diary') router.push('/diary')
  else if (n.contentType === 'photo' && n.contentId) router.push('/album')
  else if (n.contentType === 'item') router.push('/kitchen/ingredients')
  // 祝福通知落到对方的纪念日详情(仅内容所属家庭能看)
  else if (n.type === 'bless' && n.contentId) {
    router.push({ path: '/plan', query: { kind: 'ANNIVERSARY', id: n.contentId } })
  }
  // 提醒/纪念日通知统一落到日程提醒页并选中触发当天(通知无独立触发日字段,取创建日期兜底)
  else if (n.contentType === 'reminder' || n.contentType === 'anniversary') {
    const day = n.createdAt ? String(n.createdAt).slice(0, 10) : todayString()
    router.push({ path: '/plan', query: { date: day } })
  }
}
const notifyTime = (d) => formatRelativeTime(t, d)

// 用户下拉
const onUserCommand = (cmd) => {
  if (cmd === 'logout') {
    userStore.logout()
    location.reload()
  } else if (cmd === 'profile') {
    // 个人资料 → 跳转设置页并指定 profile 分类(即使已在设置页其他分类也能切回)
    router.push({ path: '/settings', query: { tab: 'profile' } })
  } else if (cmd === 'settings') {
    router.push('/settings')
  }
}

// 多家庭切换:hover 展开子菜单(纯 CSS 延迟隐藏),点击切换
const families = ref([])
const loadFamilies = async () => {
  if (!userStore.isLoggedIn) return
  try {
    families.value = await authApi.families()
  } catch (e) {
    families.value = []
  }
}
const onDropdownVisible = (visible) => {
  if (visible) loadFamilies()
}
const switchFamily = async (familyId) => {
  try {
    await userStore.switchFamily(familyId, true)
    ElMessage.success(t('nav.switchFamily') + ' ✓')
    location.reload()
  } catch (e) {
    ElMessage.error(e.message || 'Failed')
  }
}

// 预加载家庭列表:首次打开下拉即完整渲染,避免家栏后到导致菜单向上长高、鼠标下突然出现 hover 项
onMounted(() => {
  loadUnread()
  loadFamilies()
  loadOssUpdateCount()
})
</script>

<style scoped>
.app-sidebar {
  position: fixed;
  left: 0;
  top: 0;
  bottom: 0;
  width: 220px;
  z-index: var(--z-nav);
  background: rgba(255, 255, 255, 0.35);
  backdrop-filter: blur(24px) saturate(1.1);
  -webkit-backdrop-filter: blur(24px) saturate(1.1);
  border-right: 1px solid rgba(255, 255, 255, 0.4);
  display: flex;
  flex-direction: column;
  transition:
    width 0.3s ease,
    background 1s ease,
    border-color 1s ease;
  overflow: hidden;
  contain: layout style;
  transform: translateZ(0);
}
.app-sidebar.collapsed {
  width: 64px;
}
html.dark .app-sidebar {
  background: rgba(var(--color-card-rgb), 0.55);
  border-right-color: rgba(255, 255, 255, 0.12);
}

.sidebar-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 18px;
  min-height: 64px;
  gap: 8px;
}
.sidebar-brand {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  font-size: 18px;
  font-weight: 600;
  color: var(--color-primary);
  cursor: pointer;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: color 0.2s;
}
/* 家庭封面缩略图:侧栏头高 64px、上下 padding 16px,30px 刚好不撑高 */
.brand-cover {
  width: 30px;
  height: 30px;
  border-radius: 9px;
  object-fit: cover;
  display: block;
  flex-shrink: 0;
}
.brand-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sidebar-brand:hover {
  color: var(--color-accent);
}
.collapsed .sidebar-brand {
  display: none;
}
.sidebar-toggle {
  cursor: pointer;
  color: var(--color-text-secondary);
  font-size: 18px;
  display: flex;
  align-items: center;
  padding: 4px;
  border-radius: 6px;
  transition:
    background 0.2s,
    color 0.2s;
}
.sidebar-toggle:hover {
  background: rgba(58, 46, 34, 0.08);
  color: var(--color-primary);
}

.sidebar-nav {
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 4px 10px;
  transform: translateZ(0);
  will-change: transform;
}
.sidebar-nav::-webkit-scrollbar {
  width: 4px;
}
.sidebar-nav::-webkit-scrollbar-thumb {
  background: rgba(58, 46, 34, 0.15);
  border-radius: 2px;
}

.nav-group {
  margin-bottom: 8px;
}
.group-label {
  font-size: 11px;
  color: var(--color-text-secondary);
  padding: 8px 12px 4px;
  letter-spacing: 1px;
  white-space: nowrap;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 9px 12px;
  border-radius: 10px;
  cursor: pointer;
  color: var(--color-text);
  white-space: nowrap;
  transition:
    transform 0.2s ease,
    box-shadow 0.2s ease,
    background 0.2s ease,
    color 0.2s ease;
  position: relative;
}
.nav-item:hover {
  background: rgba(255, 255, 255, 0.5);
  transform: translateX(4px) scale(1.03);
  box-shadow: 0 4px 12px rgba(58, 46, 34, 0.12);
}
html.dark .nav-item:hover {
  background: rgba(255, 255, 255, 0.08);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.3);
}
.nav-item.active {
  background: rgba(168, 72, 58, 0.12);
  color: var(--color-accent);
  font-weight: 600;
}
html.dark .nav-item.active {
  background: rgba(232, 220, 200, 0.1);
}
.nav-icon {
  font-size: 18px;
  flex-shrink: 0;
  width: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
}
.nav-text {
  font-size: 14px;
  overflow: hidden;
  text-overflow: ellipsis;
}
.collapsed .nav-item {
  justify-content: center;
  padding: 9px 0;
}
.collapsed .nav-text {
  display: none;
}

.sidebar-foot {
  padding: 10px 12px 16px;
  border-top: 1px solid rgba(58, 46, 34, 0.08);
}
html.dark .sidebar-foot {
  border-top-color: rgba(255, 255, 255, 0.08);
}
.foot-row {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
  justify-content: center;
}
.collapsed .foot-row {
  gap: 0;
}
.foot-btn {
  cursor: pointer;
  color: var(--color-text-secondary);
  padding: 6px 10px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 14px;
  transition:
    background 0.2s,
    color 0.2s,
    transform 0.2s;
}
.foot-btn:hover {
  background: rgba(58, 46, 34, 0.08);
  color: var(--color-primary);
  transform: scale(1.08);
}
html.dark .foot-btn:hover {
  background: rgba(255, 255, 255, 0.08);
}
.foot-user-row {
  display: flex;
  align-items: center;
  gap: 6px;
}
.foot-user-row > :deep(.el-dropdown) {
  flex: 1;
  min-width: 0;
}
/* 迷你天气(非首页时占编辑按钮位置) */
.mini-weather {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
  padding: 3px 6px;
  border-radius: 8px;
  flex: none;
}
.mini-weather:hover {
  background: rgba(58, 46, 34, 0.06);
}
.mw-icon {
  font-size: 16px;
  line-height: 1;
  color: var(--color-text);
}
.mw-temp {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
}
.mw-warn-badge {
  display: inline-flex;
  align-items: center;
  font-size: 14px;
}
:global(.mini-weather-popper) {
  max-width: 320px;
}
.mw-warn-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  line-height: 1.6;
}
.mw-warn-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: none;
}
/* 悬浮详情:城市 + 天气 + 读数,整块竖向排;读数小字并排换行 */
.mw-tip {
  min-width: 152px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.mw-tip-head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}
.mw-tip-city {
  font-weight: 600;
}
.mw-tip-head > i {
  font-size: 15px;
  line-height: 1;
}
.mw-tip-temp {
  margin-left: auto;
  font-size: 15px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.mw-tip-text {
  font-size: 12px;
  line-height: 1.6;
  opacity: 0.85;
}
.mw-tip-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 2px 10px;
  font-size: 12px;
  line-height: 1.6;
  opacity: 0.9;
  font-variant-numeric: tabular-nums;
}
.mw-tip-warns {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-top: 2px;
  padding-top: 4px;
  border-top: 1px solid rgba(255, 255, 255, 0.18);
}
.foot-user {
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 12px;
  border-radius: 8px;
  transition: background 0.2s;
  flex: 1;
}
.foot-user:hover {
  background: rgba(58, 46, 34, 0.08);
}
html.dark .foot-user:hover {
  background: rgba(255, 255, 255, 0.08);
}
.user-name {
  font-size: 13px;
  color: var(--color-text);
}
.collapsed .user-name {
  display: none;
}
.collapsed .foot-user {
  justify-content: center;
}

.edit-mode-btn {
  flex-shrink: 0;
  width: 28px;
  height: 28px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 8px;
  cursor: pointer;
  color: var(--color-text-secondary);
  transition:
    background 0.2s,
    color 0.2s;
}
.edit-mode-btn:hover {
  background: rgba(58, 46, 34, 0.08);
}
.edit-mode-btn.active {
  background: rgba(var(--color-brand-rgb), 0.2);
  color: var(--color-accent, var(--color-brand));
}
html.dark .edit-mode-btn:hover {
  background: rgba(255, 255, 255, 0.08);
}
html.dark .edit-mode-btn.active {
  background: rgba(var(--color-brand-rgb), 0.2);
  color: var(--color-brand);
}
.collapsed .edit-mode-btn {
  display: none;
}

/* 编辑模式:导航项变为组件来源,向右下偏移+虚线框占位 */
.nav-item-wrap {
  position: relative;
  margin: 2px 0;
}
.nav-item.widget-src {
  cursor: grab;
  touch-action: none;
}
.nav-item.widget-src:active {
  cursor: grabbing;
}
.nav-item.widget-src {
  transform: translate(4px, 4px);
  background: rgba(var(--color-brand-rgb), 0.1);
  border: 1px dashed rgba(var(--color-brand-rgb), 0.4);
  transition:
    transform 0.3s cubic-bezier(0.34, 1.56, 0.64, 1),
    background 0.2s,
    border-color 0.2s;
}
.nav-item.widget-src:hover {
  transform: translate(8px, 8px) scale(1.05);
  background: rgba(var(--color-brand-rgb), 0.2);
  border-color: rgba(var(--color-brand-rgb), 0.6);
  box-shadow: 0 6px 20px rgba(var(--color-brand-rgb), 0.15);
}
/* 虚线占位框(编辑模式下原位置) */
.nav-item-wrap:has(.widget-src)::before {
  content: '';
  position: absolute;
  inset: 0;
  border: 1px dashed rgba(var(--color-brand-rgb), 0.2);
  border-radius: 10px;
  pointer-events: none;
}
html.dark .nav-item.widget-src {
  background: rgba(var(--color-brand-rgb), 0.1);
  border-color: rgba(var(--color-brand-rgb), 0.3);
}
html.dark .nav-item.widget-src:hover {
  background: rgba(var(--color-brand-rgb), 0.2);
  border-color: rgba(var(--color-brand-rgb), 0.5);
}
html.dark .nav-item-wrap:has(.widget-src)::before {
  border-color: rgba(var(--color-brand-rgb), 0.15);
}

/* 拖拽时侧边栏右边界气泡效果 */
.app-sidebar.dragging-edge::after {
  content: '';
  position: absolute;
  right: -2px;
  top: 50%;
  width: 24px;
  height: 120px;
  transform: translateY(-50%);
  background: radial-gradient(ellipse 12px 60px at right center, rgba(var(--color-brand-rgb), 0.35), transparent 70%);
  pointer-events: none;
  animation: bubblePulse 0.8s ease-in-out infinite;
}
@keyframes bubblePulse {
  0%,
  100% {
    opacity: 0.6;
    transform: translateY(-50%) scaleX(1);
  }
  50% {
    opacity: 1;
    transform: translateY(-50%) scaleX(1.3);
  }
}

/* 通知面板 */
.notify-panel {
  max-height: 400px;
  overflow-y: auto;
}
.notify-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 4px 0 10px;
  border-bottom: 1px solid var(--color-border);
  margin-bottom: 8px;
  font-weight: 600;
}
.notify-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.notify-item {
  padding: 8px 10px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.2s;
}
.notify-item:hover {
  background: rgba(58, 46, 34, 0.06);
}
.notify-item.unread {
  background: rgba(168, 72, 58, 0.08);
}
.notify-type {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.notify-content {
  font-size: 13px;
  margin: 2px 0;
}
.notify-time {
  font-size: 11px;
  color: var(--color-text-secondary);
}

/* 台灯按钮点亮态:暖黄背景+辉光 */
.foot-btn.lamp-on {
  background: rgba(255, 200, 100, 0.22);
  box-shadow: 0 0 12px rgba(255, 200, 100, 0.3);
}
/* 关灯态:用伪元素做径向发光圈,确保关灯后按钮可见 */
.foot-btn.lamp-off {
  position: relative;
  background: rgba(100, 150, 220, 0.2);
}
.foot-btn.lamp-off::after {
  content: '';
  position: absolute;
  inset: -8px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(100, 150, 220, 0.5) 0%, rgba(100, 150, 220, 0.2) 40%, transparent 70%);
  z-index: -1;
  pointer-events: none;
  animation: lamp-glow 2.5s ease-in-out infinite;
}
@keyframes lamp-glow {
  0%,
  100% {
    transform: scale(0.9);
    opacity: 0.6;
  }
  50% {
    transform: scale(1.2);
    opacity: 1;
  }
}
html.dark .foot-btn.lamp-off::after {
  background: radial-gradient(circle, rgba(100, 150, 220, 0.7) 0%, rgba(100, 150, 220, 0.3) 40%, transparent 70%);
}
</style>

<style>
.sidebar-user-popper .el-scrollbar,
.sidebar-user-popper .el-scrollbar__wrap,
.sidebar-user-popper .el-scrollbar__view,
.sidebar-user-popper .el-dropdown-menu {
  overflow: visible !important;
}
/* 隐藏 EP 滚动条:子面板绝对定位仍会撑大 wrap 的 scrollWidth,el-scrollbar update()
   会给水平 bar 算出尺寸并显示——一个永远滚不动的"幽灵滚动条";本菜单内容短且
   overflow 已强制 visible,EP 自定义 bar 无用,直接隐藏 */
.sidebar-user-popper .el-scrollbar__bar {
  display: none !important;
}
.sidebar-user-popper .family-switch-wrapper {
  position: relative;
}
.sidebar-user-popper .family-switch-trigger {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.sidebar-user-popper .family-switch-panel {
  /* 不用 display:none 切换:hover 区域是 L 形(触发行+右挂面板),触发行正下方是
     「退出登录」,鼠标斜向下够第二个家庭时会先穿出 hover 区导致面板闪没(实测复现)。
     改为 visibility+opacity 延迟 300ms 隐藏:穿行死角的短暂离开不触发隐藏,移入
     面板即恢复 hover;真正离开(如移向退出登录)300ms 后才隐藏 */
  visibility: hidden;
  opacity: 0;
  transition:
    opacity 0.2s ease,
    visibility 0s linear 0.3s;
  position: absolute;
  left: 100%;
  top: 0;
  min-width: 160px;
  max-height: 45vh;
  overflow-y: auto;
  overflow-x: hidden;
  background: var(--el-bg-color, #fff);
  border: 1px solid var(--el-border-color, #e4e7ed);
  border-radius: 6px;
  padding: 4px;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.12);
  z-index: 10;
}
.sidebar-user-popper .family-switch-wrapper:hover .family-switch-panel {
  visibility: visible;
  opacity: 1;
  transition: opacity 0.15s ease;
}
.sidebar-user-popper .family-switch-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 6px 12px;
  border-radius: 4px;
  cursor: pointer;
  font-size: 13px;
  transition: background 0.15s;
}
.sidebar-user-popper .family-switch-item:hover {
  background: var(--el-fill-color-light, #f5f7fa);
}
.sidebar-user-popper .family-switch-item.active {
  color: var(--el-color-primary, #a8483a);
  font-weight: 600;
}
</style>
