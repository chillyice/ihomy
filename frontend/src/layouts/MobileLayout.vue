<template>
  <div
    class="mobile-layout"
    @touchstart.passive="onTouchStart"
    @touchmove.passive="onTouchMove"
    @touchend.passive="onTouchEnd"
    @touchcancel="onTouchCancel"
    :class="{ 'has-tabbar': showTabBar, 'window-wide-host': windowHost && !isMobile, 'is-chat-route': isChatRoute }"
  >
    <!-- 首页路由:三 Tab 模式 -->
    <template v-if="!windowHost || isHomeRoute">
      <!-- KeepAlive 保住三个 Tab 的组件状态(筛选/输入),切换只做轻量过渡,不重新拉数据 -->
      <div v-show="isHomeRoute" class="mobile-tab-content" :class="{ 'has-island-brand': showIslandBrand }">
        <span v-if="iphone" ref="insetProbe" class="inset-probe" aria-hidden="true" />
        <div v-if="showIslandBrand" class="island-strip">
          <button type="button" :aria-label="'ihomy · ' + $t('common.backToTop')" @click="scrollHome">
            <img :src="appIcon.image" alt="" width="24" height="24" />
            ihomy
          </button>
        </div>
        <InstallPrompt v-if="!windowHost" inline :paused="updatePending || !isHomeRoute || displayedTab !== installTab" />
        <div v-if="displayedTab === 'more' && !windowHost" class="directory-heading">
          <h2>{{ $t('mobile.allFeatures') }}</h2>
          <SearchTrigger compact />
        </div>
        <LastDoingCard v-if="isHomeRoute && showRecent && displayedTab === 'home'" variant="mobile" />
        <Transition :name="tabTransition" mode="out-in" @after-enter="restoreTabScroll">
          <KeepAlive :key="sessionScope">
            <component
              v-if="isHomeRoute"
              :is="tabComponent"
              :key="displayedTab === 'home' && isElder ? 'elder-home' : displayedTab"
              @show-all="startTabSwitch('more')"
            />
          </KeepAlive>
        </Transition>
      </div>
    </template>

    <!-- 子页面:顶部标题栏 + router-view(页面切换带方向感的淡入) -->
    <template v-if="!isHomeRoute">
      <!-- 游戏沉浸态:页头与底栏全部收起,整屏交给游戏;返回键由左上角浮动按钮提供 -->
      <MobileHeader v-if="!isGameRoute && !hasMealHeader && (!windowHost || isMobile)" :title="pageTitle">
        <template #right>
          <BackToTop v-if="!windowHost && !isChatRoute" inline />
          <slot name="header-right" />
        </template>
      </MobileHeader>
      <div class="mobile-sub-content" :class="{ 'is-game-stage': isGameRoute, 'has-meal-header': hasMealHeader }">
        <router-view v-slot="{ Component, route: childRoute }">
          <Transition :name="childRoute.meta.transition || 'mobile-page'" mode="out-in">
            <component :is="Component" :key="childRoute.path" />
          </Transition>
        </router-view>
      </div>
    </template>

    <!-- 底部导航:第 3、4 格可自定义,站内页面常驻(沉浸页/游戏/登录页除外) -->
    <MobileTabBar v-if="showTabBar" :items="tabs" :active-code="activeCode" :capturing="capturing" @pick="onTabPick" @edit="openEditor" />
    <MobileTabEditor v-model="editorOpen" />

    <MobileGameChrome v-if="isGameRoute" @back="navigateBack(router)" />

    <!-- 子页用固定页头回顶，首页只在没有版本提示时悬浮，当前底栏按键仍可回顶。 -->
    <BackToTop v-if="!windowHost && isHomeRoute && !updatePending" />
  </div>
</template>

<script setup>
import { ref, reactive, computed, provide, watch, nextTick, onMounted, onBeforeUnmount, defineAsyncComponent } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import SearchTrigger from '@/components/SearchTrigger.vue'
import MobileTabBar from '@/components/MobileTabBar.vue'
import MobileTabEditor from '@/components/MobileTabEditor.vue'
import MobileHeader from '@/components/MobileHeader.vue'
import MobileGameChrome from '@/components/games/MobileGameChrome.vue'
import MobileHomeFeed from '@/components/MobileHomeFeed.vue'
import LastDoingCard from '@/components/lastdoing/LastDoingCard.vue'
import { useDisplayMode } from '@/composables/useDisplayMode'
import MobileMoreGrid from '@/components/MobileMoreGrid.vue'
import MobileMePage from '@/components/MobileMePage.vue'
import BackToTop from '@/components/BackToTop.vue'
import InstallPrompt from '@/components/InstallPrompt.vue'
import { isMobileGamePath, isMobileHomePath, mobileHeaderTitleKey } from '@/utils/mobileNav'
import { isNativeApp } from '@/utils/platform'
import { useAppBack } from '@/composables/useAppBack'
import { navigateBack } from '@/utils/appBack'
import { useDevice } from '@/composables/useDevice'
import { GAME_EXIT_KEY, createGameExitRegistry } from '@/composables/useGameExit'
import { isMobileTabActive } from '@/utils/mobileTabs'
import { quickCapture, resetQuickAlbumCache } from '@/utils/quickCapture'
import { resetPrefCache } from '@/utils/userPref'
import { useMobileTabs, resetMobileTabsSync } from '@/composables/useMobileTabs'
import { useAppIconStore } from '@/stores/appIcon'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const router = useRouter()
const { t } = useI18n()
const userStore = useUserStore()
const props = defineProps({ windowHost: Boolean, showRecent: Boolean, updatePending: Boolean })
// 只有真手机(判据在 useDevice)才自动进浏览器全屏:窄窗桌面端不抢窗口
const { isPhone, isMobile, isLandscape } = useDevice()
const appIcon = useAppIconStore()
const iphone = /iPhone/i.test(navigator.userAgent)
const insetProbe = ref(null)
const topInset = ref(0)
// WebKit 不提供岛型标识。按实际安全区留白判断，浏览器收放和旋转时重新测量。
watch(insetProbe, (el, _, onCleanup) => {
  topInset.value = 0
  if (!el || !window.ResizeObserver) return
  const observer = new ResizeObserver(([entry]) => {
    topInset.value = entry.contentRect.height
  })
  observer.observe(el)
  onCleanup(() => observer.disconnect())
})
const showIslandBrand = computed(() => iphone && isMobile.value && !isLandscape.value && topInset.value >= 54)
const scrollHome = () =>
  window.scrollTo({ top: 0, behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth' })
const activeTab = ref('home')

const { tabs, editorOpen, openEditor, ensureSynced } = useMobileTabs()
const sessionScope = computed(() => JSON.stringify([userStore.userInfo?.id, userStore.userInfo?.familyId]))
const installTab = 'me'

// 三个 Tab 常驻缓存,切换时只换当前组件;KeepAlive 保证筛选/输入等状态不丢
const { isElder } = useDisplayMode()
const ElderHome = defineAsyncComponent(() => import('@/components/ElderHome.vue'))
const WindowHome = defineAsyncComponent(() => import('@/components/window/WindowHome.vue'))
const displayedTab = computed(() => (props.windowHost && !isMobile.value ? 'home' : activeTab.value))
const tabComponent = computed(
  () =>
    ({ home: isElder.value ? ElderHome : props.windowHost ? WindowHome : MobileHomeFeed, more: MobileMoreGrid, me: MobileMePage })[
      displayedTab.value
    ],
)

// ========== 左右滑动切 Tab ==========
// 触摸手势只做「意图识别」,不 preventDefault:纵向滚动、内部横滑列表都保持浏览器原生行为。
const TAB_ORDER = ['home', 'more', 'me']
// 点底栏用轻位移过渡,滑动按方向给左右推入,方向感与手势一致
const tabTransition = ref('mobile-tab')
// 每个 Tab 记住离开时的滚动位置,切回来不从头开始(否则从「我的」切回首页会跳到半截)
const tabScroll = reactive({ home: 0, more: 0, me: 0 })
let touchState = null

const SWIPE_IGNORE_SELECTOR = [
  'input',
  'textarea',
  'select',
  '[contenteditable="true"]',
  'audio',
  'video',
  '.el-dialog',
  '.el-drawer',
  '.el-message-box',
  '.el-overlay',
  '.photo-viewer',
  '.el-image-viewer__wrapper',
  '.filter-bar',
  '.el-slider',
  '.el-carousel',
  '.chat-float-sheet',
  '.mobile-tabbar',
  'canvas',
  '[role="slider"]',
  '[data-no-swipe]',
  '.el-popper',
].join(', ')

const startTabSwitch = (next, transition = 'mobile-tab') => {
  if (!TAB_ORDER.includes(next)) return
  if (next === activeTab.value) {
    if (isHomeRoute.value) scrollHome()
    return
  }
  if (isHomeRoute.value) tabScroll[activeTab.value] = window.scrollY
  tabTransition.value = transition
  activeTab.value = next
}

const restoreTabScroll = () => {
  if (isHomeRoute.value) window.scrollTo(0, tabScroll[activeTab.value] || 0)
}
const returnHome = () => {
  activeTab.value = 'home'
  tabScroll.home = 0
  nextTick(restoreTabScroll)
}

// 从触摸目标往上找横向可滚动容器(筛选条/横向卡片列表):这类区域优先响应自身横滑,不能抢来切 Tab
const canStartSwipe = (target) => {
  if (!(target instanceof Element) || target.closest(SWIPE_IGNORE_SELECTOR)) return false
  let el = target
  while (el && el !== document.body) {
    if (el.scrollWidth > el.clientWidth + 4) {
      const overflowX = getComputedStyle(el).overflowX
      if (overflowX === 'auto' || overflowX === 'scroll') return false
    }
    el = el.parentElement
  }
  return true
}

const onTouchStart = (e) => {
  touchState = null
  if (props.windowHost && !isMobile.value) return
  if (isGameRoute.value || route.meta.immersive || e.touches.length !== 1 || !canStartSwipe(e.target)) return
  const t = e.touches[0]
  const edge = t.clientX <= 32
  if (edge ? isHomeRoute.value && activeTab.value === 'home' : !isHomeRoute.value || t.clientX > window.innerWidth - 24) return
  touchState = { x: t.clientX, y: t.clientY, at: Date.now(), edge, route: route.fullPath, tab: activeTab.value }
}

const onTouchMove = (e) => {
  if (!touchState || e.touches.length !== 1) return onTouchCancel()
  const t = e.touches[0]
  const dx = t.clientX - touchState.x
  const dy = t.clientY - touchState.y
  // 纵向意图一旦明确就放弃本次手势,交给页面正常滚动
  if (Math.abs(dy) > 12 && Math.abs(dy) > Math.abs(dx)) touchState = null
}

const onTouchCancel = () => {
  touchState = null
}

const onTouchEnd = (e) => {
  const start = touchState
  touchState = null
  const t = e.changedTouches[0]
  if (!start || !t || e.touches.length || route.fullPath !== start.route || activeTab.value !== start.tab) return
  const dx = t.clientX - start.x
  const dy = t.clientY - start.y
  if (Date.now() - start.at > 650) return
  // 横向位移足够、且明显大于纵向,才认成切 Tab
  if (Math.abs(dx) < 48 || Math.abs(dx) < Math.abs(dy) * 1.2) return
  if (start.edge) {
    if (dx >= 64 && dx > 1.6 * Math.abs(dy)) navigateBack(router)
    return
  }
  const idx = TAB_ORDER.indexOf(activeTab.value)
  const nextIdx = dx < 0 ? idx + 1 : idx - 1
  if (nextIdx < 0 || nextIdx >= TAB_ORDER.length) return
  startTabSwitch(TAB_ORDER[nextIdx], dx < 0 ? 'mobile-tab-next' : 'mobile-tab-prev')
}

// 首页判据与页头标题键都在 utils/mobileNav.js(纯函数,带单测);路由把 '/' 重定向到 '/home',两者都要认
const isHomeRoute = computed(() => isMobileHomePath(route.path))

// 手机壳里的聊天室锁成一屏(顶栏与底栏之间),外壳不滚;桌面窗边外壳不算
const isChatRoute = computed(() => (!props.windowHost || isMobile.value) && route.path === '/chat')

// 游戏沉浸态:进游戏就收起页头/底栏,整屏让给游戏;判据是纯函数(utils/mobileNav.js)
const hasMealHeader = computed(() => route.name === 'KitchenMeal')
const isGameRoute = computed(() => (!props.windowHost || isMobile.value) && isMobileGamePath(route.path))

// 沉浸页(阅读器/游戏等)与登录类页面不挂底栏:这些页面需要整屏或本就无站内导航
const HIDE_TABBAR_PATHS = ['/login', '/reset-password']
const showTabBar = computed(
  () => (!props.windowHost || isMobile.value) && !route.meta.immersive && !isGameRoute.value && !HIDE_TABBAR_PATHS.includes(route.path),
)

// 房间局(飞行棋等)退出前要退房/结束房间:页面注册自己的退出逻辑,浮动返回键优先走它
const gameExit = createGameExitRegistry()
provide(GAME_EXIT_KEY, gameExit.provideValue)

/** 原生壳:游戏期间隐藏系统状态栏(Web 端由浏览器全屏接管) */
async function applyNativeStatusBar(hidden) {
  if (!isNativeApp()) return
  try {
    const m = await import('@/native/statusBar')
    await m.setStatusBarHidden(hidden)
  } catch (e) {
    console.warn('[game] 状态栏切换失败', e)
  }
}

const canUseBrowserFullscreen = () => !isNativeApp() && typeof document?.documentElement?.requestFullscreen === 'function'

/**
 * 手机浏览器进游戏:直接吃掉地址栏与系统状态栏,整块屏幕交给游戏。
 * 浏览器只认用户手势,从游戏卡点进来时成功;直达深链/浏览器返回时会被拒绝,静默保持窗口态,
 * 左上角的浮动全屏按钮仍可手动补一次。
 */
async function enterGameFullscreen() {
  if (!isPhone.value || document.fullscreenElement || !canUseBrowserFullscreen()) return
  try {
    await document.documentElement.requestFullscreen({ navigationUI: 'hide' })
  } catch {
    // iOS Safari 不支持 / 没有用户手势:保持窗口态,不影响继续玩
  }
}

/** 离开游戏:不管走浮动返回还是系统返回手势,都要把全屏收掉,否则整站会留在全屏里 */
function exitGameFullscreen() {
  if (!document.fullscreenElement) return
  document.exitFullscreen?.().catch(() => {})
}

/** 进出游戏时同步 html 根类:main.css 据此收起外壳、让页面占满视口 */
function applyGameMode(on) {
  document.documentElement.classList.toggle('game-mobile-immersive', on)
  applyNativeStatusBar(on)
  if (on) {
    window.scrollTo(0, 0)
    enterGameFullscreen()
  } else {
    exitGameFullscreen()
  }
}

useAppBack(() => {
  if (isMobileGamePath(route.path) && gameExit.hasHandler()) return gameExit.run() ?? true
  if (isHomeRoute.value && displayedTab.value !== 'home') {
    startTabSwitch('home', 'mobile-tab-prev')
    return true
  }
  return false
})

watch(isGameRoute, applyGameMode, { immediate: true })

onBeforeUnmount(() => {
  applyGameMode(false)
  gameExit.reset()
})

// 当前高亮:首页看三 Tab,子页面按路由前缀匹配(详情页也点亮所属入口)
const activeCode = computed(() => {
  if (isHomeRoute.value) return activeTab.value
  const hit = tabs.value.find((item) => isMobileTabActive(item, route.path))
  return hit ? hit.code : ''
})

// ========== 底栏交互 ==========
const capturing = ref(false)

const onTabPick = async (code) => {
  const item = tabs.value.find((i) => i.code === code)
  if (!item) return
  if (item.capture) {
    runQuickCapture()
    return
  }
  if (item.shellTab) {
    if (!isHomeRoute.value) {
      if (await router.push('/home')) return
      activeTab.value = item.shellTab
      nextTick(restoreTabScroll)
    } else startTabSwitch(item.shellTab)
    return
  }
  if (route.path === item.path) scrollHome()
  else router.push(item.path)
}

const runQuickCapture = async () => {
  if (capturing.value) return
  if (!userStore.isLoggedIn) {
    ElMessage.warning(t('mobile.captureLogin'))
    router.push('/login')
    return
  }
  capturing.value = true
  try {
    const res = await quickCapture(t('mobile.captureAlbum'))
    if (!res.skipped) ElMessage.success(t('mobile.captureDone'))
  } catch (e) {
    if (e && e.code === 'cancel') return
    if (e && e.code === 'unavailable') {
      ElMessage.warning(t('mobile.captureUnavailable'))
      return
    }
    console.warn('[mobile] quick capture failed', e)
    ElMessage.error(t('album.captureFailed'))
  } finally {
    capturing.value = false
  }
}

const pageTitle = computed(() => {
  const key = mobileHeaderTitleKey(route.path)
  return key ? t(key) : ''
})

watch(
  () => route.path,
  (next, previous) => {
    if (isMobileHomePath(previous)) tabScroll[activeTab.value] = window.scrollY
    if (isMobileHomePath(next)) {
      if (route.query.hid || route.query.home_id) returnHome()
      else nextTick(restoreTabScroll)
    } else window.scrollTo(0, 0)
  },
)

// 切家庭或换账号后不复用原家庭的页面、筛选与位置。
watch(sessionScope, () => {
  for (const key of TAB_ORDER) tabScroll[key] = 0
  activeTab.value = 'home'
})

// 换账号(退出)后清掉「随手拍」相册缓存,避免下一个登录者往上一家的相册里传;
// 登录后补一次底栏偏好同步(游客阶段 ensureSynced 会直接返回,不会把本机当已对齐)
watch(
  () => userStore.isLoggedIn,
  (v) => {
    resetMobileTabsSync()
    resetPrefCache()
    resetQuickAlbumCache()
    if (v) ensureSynced()
  },
)

onMounted(ensureSynced)
</script>

<style scoped>
.mobile-layout {
  --mobile-header-space: calc(44px + var(--safe-area-inset-top));
  --mobile-tabbar-space: calc(52px + var(--safe-area-inset-bottom));
  min-height: 100dvh;
}
/* 滚动时盖住首页状态栏，灵动岛下方的品牌条和筛选栏各自吸顶。 */
.mobile-layout:not(.window-wide-host) .mobile-tab-content::before {
  content: '';
  position: fixed;
  inset: 0 0 auto;
  height: var(--safe-area-inset-top);
  background: var(--color-bg);
  z-index: var(--z-nav);
  pointer-events: none;
}
.mobile-tab-content {
  padding-top: var(--safe-area-inset-top, env(safe-area-inset-top, 0px));
  padding-bottom: calc(var(--mobile-tabbar-space) + var(--mobile-action-space, 0px));
  /* 横屏刘海/灵动岛在长边两侧:内容与底栏都避让,竖屏时为 0 */
  padding-left: var(--safe-area-inset-left, env(safe-area-inset-left, 0px));
  padding-right: var(--safe-area-inset-right, env(safe-area-inset-right, 0px));
  min-height: 100dvh;
}
.directory-heading {
  display: flex;
  align-items: center;
  padding: 6px 12px 0;
  gap: 4px;
}
.directory-heading h2 {
  margin: 0 auto 0 0;
  font-size: 1.125rem;
}
.inset-probe {
  position: absolute;
  width: 0;
  height: var(--safe-area-inset-top, 0px);
  pointer-events: none;
}
.has-island-brand {
  --island-brand-height: 44px;
}
.island-strip {
  position: sticky;
  top: var(--safe-area-inset-top);
  z-index: var(--z-sticky);
  display: flex;
  justify-content: center;
  background: var(--color-bg);
}
.island-strip button {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: var(--island-brand-height);
  padding: 0 16px;
  border: none;
  background: transparent;
  color: var(--color-brand);
  font: inherit;
  font-size: 18px;
  font-weight: 700;
  letter-spacing: -0.02em;
}
.island-strip img {
  border-radius: 6px;
}
.mobile-sub-content {
  padding-top: var(--mobile-header-space);
  padding-left: var(--safe-area-inset-left, env(safe-area-inset-left, 0px));
  padding-right: var(--safe-area-inset-right, env(safe-area-inset-right, 0px));
  min-height: 100dvh;
}
/* 安排一餐自带返回、标题和同步状态，只保留系统安全区。 */
.mobile-sub-content.has-meal-header {
  padding-top: var(--safe-area-inset-top, env(safe-area-inset-top, 0px));
}
/* 游戏沉浸态:撤掉页头占位,整屏交给游戏(安全区由游戏页自身内边距处理) */
.mobile-sub-content.is-game-stage {
  padding: 0;
  min-height: 0;
  height: 100dvh;
  overflow: hidden;
}
/* 子页面也常驻底栏:留出与首页同一份高度,避免最后一行被底栏挡住 */
.has-tabbar .mobile-sub-content {
  padding-bottom: calc(var(--mobile-tabbar-space) + var(--mobile-action-space, 0px));
}
/* 末行操作可以滚到默认聊天浮标上方。浮标关闭、列表为空或相册最后一张在左列时不额外占位。 */
body:has(.chat-float-ball, .chat-float-sheet, .mobile-layout .back-to-top) .mobile-tab-content,
body:has(.chat-float-ball, .chat-float-sheet)
  .has-tabbar
  .mobile-sub-content:has(
    .album-grid > .album-card:nth-child(even):last-child .album-actions,
    .sched-actions,
    .file-more,
    .book-more,
    .library-pagination
  ) {
  --mobile-action-space: 72px;
}
.mobile-layout.is-chat-route :deep(.chat-composer),
.mobile-layout.is-chat-route :deep(.assistant-compose) {
  padding: 8px;
}
/* 聊天室:内容区锁成一屏(顶栏与底栏之间),外壳不滚,滚动只留在消息区内部 */
.mobile-layout.is-chat-route {
  height: 100dvh;
  min-height: 0;
  overflow: hidden;
}
.mobile-layout.is-chat-route .mobile-sub-content {
  height: 100%;
  min-height: 0;
  overflow: hidden;
}
/* 聊天页自己铺满这块区域:去掉页面留白与聊天卡外框,圆角/边框/阴影让位给整屏 */
.mobile-layout.is-chat-route :deep(.page.chat-page) {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  padding: 0;
  overflow: hidden;
}
.mobile-layout.is-chat-route :deep(.chat-box) {
  flex: 1;
  height: auto;
  min-height: 0;
  padding: 0;
  border: 0;
  border-radius: 0;
  box-shadow: none;
}
.window-wide-host .mobile-sub-content,
.window-wide-host .mobile-tab-content {
  --mobile-header-space: 0px;
  padding: 0;
  min-height: 100dvh;
}
/* 回顶按钮让开底栏:与底栏同高,再留 14px 呼吸位,避免压住「我的」Tab 的点击区 */
.mobile-layout :deep(.back-to-top) {
  bottom: calc(var(--mobile-tabbar-space) + 14px);
  right: calc(24px + var(--safe-area-inset-right, env(safe-area-inset-right, 0px)));
}
/* 默认聊天浮标距右 8px、宽 48px，回顶在左边留出 8px 间隔。 */
body:has(.chat-float-ball, .chat-float-sheet) .mobile-layout :deep(.back-to-top) {
  right: calc(64px + var(--safe-area-inset-right, env(safe-area-inset-right, 0px)));
  bottom: calc(85px + var(--safe-area-inset-bottom, env(safe-area-inset-bottom, 0px)));
}
</style>
