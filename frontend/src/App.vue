<!-- 根组件:移动端 → MobileLayout;桌面端 → 光影层 + 左侧导航 + 页面内容 -->
<template>
  <el-config-provider :locale="elLocale">
    <AgreementDialog v-if="gate.locked" :gate="gate" @leave="declineAgreement" />
    <main v-else-if="initialError" class="route-unavailable">
      <section class="card" role="alert">
        <h1>{{ $t(initialError === 'offline' ? 'device.offlinePage' : 'device.pageUnavailable') }}</h1>
        <p>{{ $t(initialError === 'offline' ? 'device.offlinePageHint' : 'device.pageUnavailableHint') }}</p>
        <div class="route-actions">
          <a v-if="!isHostedPage" href="/" @click.left.exact.prevent="openCachedHome">{{ $t('device.backHome') }}</a>
          <el-button type="primary" @click="retryInitialRoute">{{ $t('common.retry') }}</el-button>
        </div>
      </section>
    </main>
    <!-- 宿主已绘制普通导航。游戏仍需共用移动端的满屏容器、退出前保存和退房处理。 -->
    <MobileLayout v-else-if="isHostedPage && routeReady && isMobile && isMobileGamePath(route.path)" window-host />
    <router-view v-else-if="standalone || (routeReady && (isHostedPage || immersive))" v-slot="{ Component, route }">
      <component :is="Component" :key="route.path" />
    </router-view>
    <template v-else-if="routeReady">
      <SunLightLayer
        :class="'scene-' + lightScene(route.path)"
        v-if="anyEffectEnabled && !saverCoversScene && !immersive && !userStore.isPureOps"
        :data-warm-holiday="warmHoliday"
      />
      <WindowShell v-if="windowShell" :show-recent="canResume && doingMode === 'home'" />
      <MobileLayout
        v-else-if="isMobile && !userStore.isPureOps"
        :update-pending="webUpdatePending"
        :show-recent="canResume"
        :data-warm-holiday="warmHoliday"
      />
      <WarmLayout v-else-if="isWarm" :holiday="warmHoliday">
        <InstallPrompt inline :paused="webUpdatePending || route.name !== 'Home' || immersive" />
      </WarmLayout>
      <template v-else>
        <AppSidebar v-if="!userStore.isPureOps && !immersive" />
        <main class="app-main" :class="{ 'with-sidebar': !userStore.isPureOps && !immersive, 'wide-workspace': isWorkspace(route.path) }">
          <router-view v-slot="{ Component, route }">
            <transition :name="route.meta.transition || 'fade'" mode="out-in">
              <component :is="Component" :key="route.path" />
            </transition>
          </router-view>
          <InstallPrompt v-if="!isMobile" inline :paused="webUpdatePending || route.name !== 'Home' || immersive" />
        </main>
      </template>
      <template v-if="!isMobile || windowShell">
        <BackToTop v-if="!immersive" />
        <InstallPrompt v-if="windowShell" inline :paused="webUpdatePending || route.name !== 'Home' || immersive" />
      </template>
      <WindowMusicPlayer v-if="windowShell && userStore.isLoggedIn" />
      <MusicPlayer
        v-if="!userStore.isPureOps && !isWindow && (isMobile || !immersive) && floatsStore.music"
        v-show="route.path !== '/tools/ai-playground' || !!route.hash"
      />
      <Teleport v-if="lightAvailable && lightTestMode" to="body"><LightTestConsole /></Teleport>
      <SiteFooter v-if="!isMobile && !immersive" />
      <GardenEntry
        v-if="gardenAvailable"
        :key="String(userStore.userInfo?.id) + ':' + String(userStore.userInfo?.familyId) + ':' + (route.query.gardenPreview === '1')"
        :preview="route.query.gardenPreview === '1'"
        :member="userStore.userInfo?.id"
        :family="userStore.userInfo?.familyId"
      />
      <ScreensaverOverlay v-if="userStore.isLoggedIn && !route.meta.standalone" />
    </template>
    <WindowDesk
      v-if="
        !touchScreen &&
        !kitchenPage &&
        routeReady &&
        !isHostedPage &&
        desk.enabled &&
        route.name !== 'AiPlayground' &&
        !standalone &&
        !userStore.isPureOps &&
        !immersive &&
        !appStore.homeEditMode &&
        !userStore.mustChangePassword
      "
      :key="appStore.generation"
      :destinations="desk.destinations"
      :arrangement="desk.arrangement"
      :plan="desk.plan"
    />
    <PawTrail
      v-if="
        !touchScreen &&
        !kitchenPage &&
        !isHostedPage &&
        !gate.locked &&
        routeReady &&
        desk.enabled &&
        route.name !== 'Wallpaper' &&
        route.name !== 'Homestead'
      "
    />
    <div
      v-if="!gate.locked && route.name === 'Home' && appStore.loadFailed && !webUpdatePending && !userStore.mustChangePassword"
      class="home-load-error"
      role="status"
    >
      <span>{{ $t('home.familyLoadFailed') }}</span>
      <el-button text :loading="appStore.loading" @click="appStore.init()">{{ $t('common.retry') }}</el-button>
    </div>
    <!-- 每日首屏早安页(手机/桌面同一份):每天第一次进站时盖一层全屏,内部自守卫登录态/
         纯 OPS/首登改密/儿童模式/通话/独立页/沉浸页/弹窗,并自带「今天看过」记账 -->
    <MorningOverlay
      v-if="!isHostedPage && routeReady && !standalone && userStore.isLoggedIn && !(gardenAvailable && route.query.garden === 'window')"
    />
    <!-- 首登强制改密(种子账号):全局弹窗,由 store 标记驱动 -->
    <ChangePasswordDialog v-if="userStore.mustChangePassword" />
    <!-- 网页端新版本提示(仅 Web):线上 dist 已更新就提示刷新,别让 PWA 预缓存拖着跑旧 bundle -->
    <WebUpdateBanner
      v-if="!isHostedPage && !isNative && routeReady"
      :mobile="isMobile"
      :suspended="gate.locked || immersive || isMobileGamePath(route.path) || route.path === '/chat'"
      @visibility="webUpdatePending = $event"
      @inset="updateInset = $event"
    />
    <!-- 全局聊天浮窗(懒加载,内部自守卫:登录且非独立页);儿童模式不显示 -->
    <ChatFloat
      v-if="
        !touchScreen &&
        !kitchenPage &&
        !recipeShell &&
        !isHostedPage &&
        !gate.locked &&
        userStore.isLoggedIn &&
        !userStore.isPureOps &&
        !isChild
      "
      :update-inset="updateInset"
    />
    <!-- 上次在做:窄窗口电脑的续做浮卡 -->
    <LastDoingFloat v-if="!touchScreen && !kitchenPage && !recipeShell && !isHostedPage && showDoingFloat" />
    <!-- 1:1 通话覆盖层(懒加载,内部自守卫登录态) -->
    <CallOverlay v-if="!gate.locked && userStore.isLoggedIn && !userStore.isPureOps" />
    <!-- 应用内更新弹窗(仅原生壳):懒加载,Web 端永不加载 Capacitor 运行时 -->
    <AppUpdateDialog v-if="isNative && AppUpdateDialog" />
    <!-- 命令面板(Ctrl/⌘+K):独立页与沉浸页不渲染,外接键盘也可唤起;儿童模式关闭 -->
    <CommandPalette v-if="paletteUsed && allowCommands" />
    <!-- 儿童模式:右下角家长退出入口(需本机密码) -->
    <ChildLock v-if="isChild && !standalone && routeReady" />
  </el-config-provider>
</template>

<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount, provide, nextTick, defineAsyncComponent } from 'vue'
import { useAgreement } from '@/components/privacy/useAgreement'
import AgreementDialog from '@/components/privacy/AgreementDialog.vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import en from 'element-plus/es/locale/lang/en'
import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'
import { useThemeStore } from '@/stores/theme'
import { useFloatsStore } from '@/stores/floats'
import { useWindowDeskStore } from '@/stores/windowDesk'
import { useSunLight, SUN_LIGHT_KEY } from '@/utils/useSunLight'
import { quietContentRoute } from '@/utils/screensaver'
import { isNativeApp } from '@/utils/platform'
import { isHostedPage } from '@/native/hostSession'
import { startSceneRotation } from '@/utils/sceneRotation'
import { initPrefSync } from '@/utils/userPref'
import { useDevice } from '@/composables/useDevice'
import { pinchZoomHeld } from '@/composables/usePinchZoom'
import { ownEvents, useWarmHoliday, WARM_HOLIDAY_KEY } from '@/composables/useWarmHoliday'
import { isWorkspace, lightScene } from '@/utils/adaptiveLayout'
import { isMobileGamePath } from '@/utils/mobileNav'
import { initLastDoing, lastDoingMode, resetLastDoing } from '@/utils/lastDoing'
import { useHotkeys } from '@/composables/useHotkeys'
import { usePenTap } from '@/composables/usePenTap'
const SunLightLayer = defineAsyncComponent(() => import('@/components/SunLightLayer.vue'))
const AppSidebar = defineAsyncComponent(() => import('@/components/AppSidebar.vue'))
const WarmLayout = defineAsyncComponent(() => import('@/components/warm/WarmLayout.vue'))
const WindowShell = defineAsyncComponent(() => import('@/components/window/WindowShell.vue'))
const WindowDesk = defineAsyncComponent(() => import('@/components/WindowDesk.vue'))
// 家圃只开放给开发与非原生回环站点，壳构建不生成预览组件及其素材。
const GardenEntry = import.meta.env.MODE === 'app' ? null : defineAsyncComponent(() => import('@/components/garden/GardenEntry.vue'))
const PawTrail = defineAsyncComponent(() => import('@/components/PawTrail.vue'))
const WindowMusicPlayer = defineAsyncComponent(() => import('@/components/WindowMusicPlayer.vue'))
import BackToTop from '@/components/BackToTop.vue'
import InstallPrompt from '@/components/InstallPrompt.vue'
import MusicPlayer from '@/components/MusicPlayer.vue'
import SiteFooter from '@/components/SiteFooter.vue'
const LightTestConsole = defineAsyncComponent(() => import('@/components/LightTestConsole.vue'))
const ChangePasswordDialog = defineAsyncComponent(() => import('@/components/ChangePasswordDialog.vue'))
import ChildLock from '@/components/ChildLock.vue'
import WebUpdateBanner from '@/components/WebUpdateBanner.vue'
import { initDisplayMode, useDisplayMode } from '@/composables/useDisplayMode'
import { initFeatureGates, isPathHiddenNow } from '@/composables/useFeatureGates'
const ChatFloat = defineAsyncComponent(() => import('@/components/chat/ChatFloat.vue'))
const LastDoingFloat = defineAsyncComponent(() => import('@/components/lastdoing/LastDoingFloat.vue'))
const CallOverlay = defineAsyncComponent(() => import('@/components/chat/CallOverlay.vue'))
// 命令面板(Ctrl/⌘+K):懒加载,内部只对精细指针显示,独立页/沉浸页不挂载
const CommandPalette = defineAsyncComponent(() => import('@/components/CommandPalette.vue'))
const MobileLayout = defineAsyncComponent(() => import('@/layouts/MobileLayout.vue'))
// 手机与窗边的大屏待机共用覆盖层，是否自动进入由本机偏好决定。
const ScreensaverOverlay = defineAsyncComponent(() => import('@/components/screensaver/ScreensaverOverlay.vue'))
// 每日首屏早安页:全端共用,懒加载(天气动效与看板取数只在真正展示时才需要)
const MorningOverlay = defineAsyncComponent(() => import('@/components/morning/MorningOverlay.vue'))
// 应用内更新弹窗:内部 import Capacitor 插件,必须懒加载且只在壳内渲染
const AppUpdateDialog = import.meta.env.IHOMY_IOS_STORE ? null : defineAsyncComponent(() => import('@/components/AppUpdateDialog.vue'))
// 壳内判定(静态读一次,不随运行期变化)
const isNative = isNativeApp()
// 本机 nginx 托管的 dist 也能用显式评审链接验收，正式站点仍由后续入口配置开放。
const localGardenReview = !isNative && ['localhost', '127.0.0.1', '[::1]'].includes(window.location.hostname)
const devGardenReview = import.meta.env.DEV

const { lightAvailable, isMobile: viewportMobile, isWide, isPhone, isTablet } = useDevice()
// 录制、跟做或户型编辑中，旋转设备只重排内容，保留页面草稿和输入焦点。
const recipeShell = ref(null)
const isMobile = computed(() => recipeShell.value?.mobile ?? viewportMobile.value)
const holdPageShell = () => {
  const session = Symbol()
  recipeShell.value = { session, mobile: isMobile.value }
  return () => {
    if (recipeShell.value?.session === session) recipeShell.value = null
  }
}
provide('holdPageShell', holdPageShell)
provide('holdRecipeShell', holdPageShell)
const appStore = useAppStore()
const userStore = useUserStore()
const gate = useAgreement(userStore, () => {
  // 签署前的首页请求可能仍在等待 40322。丢弃旧请求，切到自家首页后再由外壳初始化。
  appStore.reset()
  // 带着 NFC / 二维码进入时保留原目标，协议解锁后由标签页重新校验。
  const entry = router.currentRoute.value
  if (entry.name === 'TouchOpen' || entry.name === 'Touch') return
  if (!isHostedPage) return openCachedHome()
})
function declineAgreement() {
  userStore.logout()
  router.replace('/login')
}
const themeStore = useThemeStore()
// 浮窗开关(音乐页/聊天室可关,拖到底部删除条关的也是这个键)
const floatsStore = useFloatsStore()
const desk = useWindowDeskStore()
const route = useRoute()
const touchScreen = computed(() => route.name === 'Touch' || route.name === 'TouchOpen')
const kitchenPage = computed(() => route.path === '/kitchen' || route.path.startsWith('/kitchen/'))
const gardenAvailable = computed(
  () =>
    (devGardenReview || localGardenReview) &&
    route.name === 'Home' &&
    !route.query.hid &&
    !route.query.home_id &&
    !userStore.isPureOps &&
    !userStore.mustChangePassword &&
    !appStore.homeEditMode &&
    (userStore.isLoggedIn || route.query.gardenPreview === '1'),
)
const router = useRouter()
// 显示模式(老人/儿童):按登录账号贴回这台设备上属于他的记录;登出/切号时跟着换
const { isChild, isElder } = useDisplayMode()
watch(
  () => userStore.userInfo?.id,
  (id) => {
    initDisplayMode(id ?? null)
    // 功能开关与显示模式同一套「按账号存本机」口径,跟着账号一起绑定
    initFeatureGates(id ?? null)
    // 刷新/深链时开关表是空的,落地页可能正好是这个人关掉的功能:贴回记录后补判一次
    const current = router.currentRoute.value
    if (current.name && current.name !== 'Home' && isPathHiddenNow(current.fullPath)) router.replace({ name: 'Home' })
  },
  { immediate: true },
)
// 沉浸式页面(如 3D 光影实验台)：隐藏侧边栏 / 页脚 / 回顶 / 播放器，内容区占满全屏
const immersive = computed(() => !!route.meta.immersive)
// 路由首次解析完成前 currentRoute 是 START_LOCATION(meta 为空),此时按「非独立页」渲染会先挂载整个
// 外壳(侧栏/播放器/暖居/首页)再被卸载——独立页(Kada/壁纸)因此会打出一批与它无关的 ihomy 接口
// (含 OPS 权限 403 弹错、appStore 重复拉首页)。故外壳一律等解析完成后再渲染。
const startup = defineProps({ initialRoute: { type: Promise, required: true } })
const routeReady = ref(false)
const initialError = ref(null)

let openingHome = false

// 首次深链加载失败时 Vue Router 还没有当前页。沿用当前文档的缓存和导航守卫，
// 避免再次请求 HTML，或让浏览器自动重试失败的深链覆盖用户主动选择的首页。
async function openCachedHome() {
  if (openingHome) return
  openingHome = true
  try {
    await router.replace({ name: 'Home' })
    if (!router.currentRoute.value.name) return
    initialError.value = null
    routeReady.value = true
  } catch {
    initialError.value = navigator.onLine ? 'unavailable' : 'offline'
  } finally {
    openingHome = false
  }
}

function retryInitialRoute() {
  if (!openingHome) window.location.reload()
}

function onOffline() {
  if (initialError.value) initialError.value = 'offline'
}

function onBackOnline() {
  if (initialError.value === 'offline') retryInitialRoute()
  else loadFamily()
}

const webUpdatePending = ref(false)
const updateInset = ref(0)
// 独立站点页(咔哒软件首页等)：完全独立全屏，不套 ihomy 外壳/光影/侧栏/页脚
const standalone = computed(() => gate.locked || (routeReady.value && !!route.meta.standalone))
// 全局快捷键:模块级单例,只绑一次;面板状态由这里与 CommandPalette 共享
const allowCommands = computed(
  () => !standalone.value && !immersive.value && !isChild.value && !isHostedPage && !isMobileGamePath(route.path),
)
const { closePalette, openPalette, paletteOpen } = useHotkeys(allowCommands)
const paletteUsed = ref(false)
watch(paletteOpen, (open) => {
  if (open) paletteUsed.value = true
})
// 手写笔点按兜底(iPad + Apple Pencil):全站唯一一处在 document 捕获阶段补发 click,
// 站内所有只吃 @click 的交互(含纸牌双击自动移动)跟着一起恢复
usePenTap()
const { locale } = useI18n()

// 暖居主题:桌面端 + 非纯 OPS 时启用独立外壳
const isWarm = computed(() => themeStore.theme === 'warm' && !isMobile.value && !userStore.isPureOps)
const isWindow = computed(() => themeStore.theme === 'window')
const windowShell = computed(() => isWindow.value && !immersive.value && !userStore.isPureOps)

// 标准站内页面共用纸面；根类也覆盖 Teleport 到 body 的弹窗。
const warmPaperPage = computed(
  () =>
    routeReady.value &&
    themeStore.theme === 'warm' &&
    !standalone.value &&
    !immersive.value &&
    (!userStore.isPureOps || route.meta.ops) &&
    route.name !== 'MindMapEditor' &&
    !isMobileGamePath(route.path),
)
watch(warmPaperPage, (active) => document.documentElement.classList.toggle('warm-paper-page', active), { immediate: true })
onBeforeUnmount(() => document.documentElement.classList.remove('warm-paper-page'))

const familyEvents = computed(() => ownEvents(appStore, userStore, route.query))
const warmHoliday = useWarmHoliday(warmPaperPage, familyEvents)
provide(WARM_HOLIDAY_KEY, warmHoliday)
watch(
  warmHoliday,
  (holiday) => {
    if (holiday === 'christmas') return import('@/styles/warmChristmas.css')
    if (holiday) return import('@/styles/warmFestivals.css')
  },
  { immediate: true },
)

const doingMode = computed(() => lastDoingMode({ isMobile: isMobile.value, isWide: isWide.value }))
const canResume = computed(
  () =>
    routeReady.value &&
    !standalone.value &&
    !immersive.value &&
    !userStore.isPureOps &&
    !userStore.mustChangePassword &&
    !appStore.homeEditMode &&
    !isChild.value &&
    !isElder.value &&
    userStore.isLoggedIn &&
    !route.query.hid &&
    !route.query.home_id,
)
const showDoingFloat = computed(() => canResume.value && doingMode.value === 'float')

// 普通页面允许双指放大。游戏、画板等自管手势，浮层阅读器仍可显式申请放大。
const viewport = document.querySelector('meta[name="viewport"]')
const originalViewport = viewport?.content
const WINDOW_VIEWPORT = 'width=device-width, initial-scale=1, viewport-fit=cover, interactive-widget=resizes-content'
const READING_VIEWPORT =
  'width=device-width, initial-scale=1, maximum-scale=5, user-scalable=yes, viewport-fit=cover, interactive-widget=resizes-content'
const zoomViewport = computed(() => {
  if (!routeReady.value || standalone.value) return ''
  if ((isPhone.value || isTablet.value) && (!!route.meta.zoomable || pinchZoomHeld.value)) return READING_VIEWPORT
  if (windowShell.value || (!immersive.value && !isMobileGamePath(route.path) && route.name !== 'MindMapEditor')) return WINDOW_VIEWPORT
  return ''
})
watch(
  zoomViewport,
  (content) => {
    if (viewport) viewport.content = content || originalViewport
  },
  { immediate: true },
)
onBeforeUnmount(() => {
  if (viewport) viewport.content = originalViewport
})

// 全局光影状态:在 App.vue 创建实例,provide 给 SunLightLayer(渲染)和 AppSidebar(控制台灯)
const sunLight = useSunLight(
  () => !userStore.isPureOps,
  // 色卡与渐变必须显示实际颜色。仅在当前页停用光影，不改用户偏好或屏保策略。
  () => lightAvailable.value && route.name !== 'ColorTool' && !quietContentRoute(route.path) && !immersive.value,
)
let stopRotation
onMounted(() => {
  stopRotation = startSceneRotation(() => {
    sunLight.rearrangeScene()
    if (desk.enabled) desk.rearrange()
  }, sunLight.setWeatherVisible)
})
onBeforeUnmount(() => stopRotation?.())
provide(SUN_LIGHT_KEY, sunLight)
const { anyEffectEnabled, lightTestMode, saverCoversScene } = sunLight

const elLocale = computed(() => (locale.value === 'en' ? en : zhCn))

function loadFamily() {
  if (!routeReady.value || standalone.value || userStore.mustChangePassword || userStore.isPureOps) return
  appStore.init()
}

onMounted(async () => {
  // 原生壳能力(返回键/状态栏/下载/外链/断网提示):懒加载,Web 端 bootNative 直接返回
  if (isNative) import('@/native').then((m) => m.bootNative()).catch((e) => console.warn('[native] 初始化失败', e))
  // 界面偏好同步:页面隐藏/关闭前把未发的那次上传发出去(纯事件绑定,不发请求)
  initPrefSync()
  window.addEventListener('offline', onOffline)
  window.addEventListener('online', onBackOnline)
  // 等首次导航解析完再判定独立页,否则会把独立页当普通页初始化一次 ihomy 家庭数据
  const failure = await startup.initialRoute
  initialError.value = failure && !navigator.onLine ? 'offline' : failure
  routeReady.value = !initialError.value
})
onBeforeUnmount(() => {
  window.removeEventListener('offline', onOffline)
  window.removeEventListener('online', onBackOnline)
})

// 壳内冷启动:外壳与首屏真正画出第一帧后,才让原生撤掉系统启动页
// (MainActivity.watchFirstPaint 轮询这个标记)。撤早了会先闪一帧空白页。
watch(
  routeReady,
  async (ready) => {
    if (!ready) return
    await nextTick()
    requestAnimationFrame(() =>
      requestAnimationFrame(() => {
        window.__ihomyBootPainted = true
        // 试用新页面时，首屏真正绘制后立即确认启动成功。离线和关闭自动更新也要确认。
        // 确认后再做后台更新检查，避免和热更新首轮检查抢同一份清单。
        if (!import.meta.env.IHOMY_IOS_STORE && isNative) {
          import('@/native/webUpdate')
            .then((m) => m.webPainted())
            .then(() => import('@/native/updateCenter').then((m) => m.onAppReady()))
            .catch(() => {})
        }
      }),
    )
  },
  { once: true },
)

watch(
  [
    () => userStore.isLoggedIn,
    () => userStore.userInfo?.id,
    () => userStore.userInfo?.familyId,
    () => route.query.hid,
    () => route.query.home_id,
  ],
  () => {
    appStore.reset()
    loadFamily()
  },
)

// 上次在做:登录后与账号偏好按记录时间合并;退出/切号清空内存态(游客不展示)
watch(
  [() => !gate.locked && userStore.isLoggedIn, () => userStore.userInfo?.id],
  ([logged, uid]) => {
    if (logged && uid && !userStore.isPureOps) initLastDoing()
    else resetLastDoing()
  },
  { immediate: true },
)

// 首次进站、从独立页返回、完成强制改密共用同一个入口。
watch(
  () => routeReady.value && !standalone.value && !userStore.mustChangePassword,
  (ready) => {
    if (ready) {
      loadFamily()
      userStore.ensureUserInfo()
    }
  },
)

// 命令面板只在站内普通页可用:独立页 / 沉浸页即使收到 Ctrl/⌘+K 也不弹,离开时顺手关闭
watch(allowCommands, (allowed) => {
  if (!allowed) closePalette()
})

// ?search=1 兜底:原生壳由 deeplink 直接开面板并清参;Web 直接输入 URL / 刷新会走到这里。
// 打开后立刻把 search 从地址栏摘掉,避免刷新或前进后退时再次弹。
watch(
  () => route.query.search,
  (v) => {
    if (v !== '1') return
    if (allowCommands.value) openPalette()
    const query = { ...route.query }
    delete query.search
    router.replace({ path: route.path, query }).catch(() => {})
  },
)
</script>

<style>
.route-unavailable {
  box-sizing: border-box;
  min-height: 100dvh;
  display: grid;
  place-items: center;
  padding: 24px;
  color: var(--color-text);
  background: var(--color-bg);
}
.route-unavailable .card {
  width: min(100%, 380px);
  padding: 28px;
}
.route-unavailable h1 {
  margin: 0;
  font-size: 20px;
}
.route-unavailable p {
  margin: 10px 0 24px;
  font-size: 14px;
  color: var(--color-text-secondary);
}
.route-unavailable .route-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  gap: 20px;
}
.route-unavailable .route-actions a {
  font-size: 14px;
  color: var(--color-brand);
  line-height: 44px;
}
.home-load-error {
  position: fixed;
  left: 50%;
  bottom: calc(76px + env(safe-area-inset-bottom, 0px));
  transform: translateX(-50%);
  z-index: var(--z-float-top);
  display: flex;
  align-items: center;
  gap: 8px;
  width: max-content;
  max-width: calc(100% - 32px);
  padding: 4px 12px;
  border: 1px solid var(--color-border);
  border-radius: 12px;
  background: var(--color-card);
  color: var(--color-text);
}
/* 主内容区:左侧导航占位,不设 z-index 避免创建 stacking context(光影层需与内容混合) */
.app-main {
  min-height: 100vh;
  position: relative;
  z-index: 10;
  transition: margin-left 0.3s ease;
  contain: style;
}
.app-main.with-sidebar {
  margin-left: var(--shell-nav-w, 220px);
}
.app-main > * {
  position: relative;
}

/* 户型图编辑专注模式(Item 页编辑态时在 <html> 上挂 fp-edit-focus):隐藏左侧导航,内容区占满整屏,画板优先 */
html.fp-edit-focus .app-sidebar {
  display: none;
}
html.fp-edit-focus .app-main.with-sidebar {
  margin-left: 0;
}

/* 页面滑动过渡:当前页面整体向下滑出,新页面从上方滑入 */
/* 仿佛平板手机滑动屏幕切换,配合全局光影层看不出页面在切换 */
.slide-down-enter-active,
.slide-down-leave-active {
  transition:
    transform 0.5s cubic-bezier(0.4, 0, 0.2, 1),
    opacity 0.4s ease;
}
.slide-down-enter-from {
  transform: translateY(-100%);
  opacity: 0;
}
.slide-down-leave-to {
  transform: translateY(100%);
  opacity: 0;
}

/* 兼容性:若浏览器不支持 transform 过渡,fallback 到 fade */
@supports not (transform: translateY(-100%)) {
  .slide-down-enter-active,
  .slide-down-leave-active {
    transition: opacity 0.3s ease;
  }
  .slide-down-enter-from,
  .slide-down-leave-to {
    opacity: 0;
    transform: none;
  }
}

/* 全局页面切换过渡(默认):淡入淡出,无 transform 避免 fixed 定位偏移 */
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.34s ease;
}
.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
