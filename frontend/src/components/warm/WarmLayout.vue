<!-- 暖居(Warm Dwelling)主题桌面外壳:顶栏 + studio 外框 + 230px 侧栏 + 主区 -->
<!-- 光影(丁达尔体积光/窗影/尘/台灯)由全局 SunLightLayer 提供,此处只做布局 + 天气 AI 全屏底图 -->
<template>
  <div class="gc-root" :class="{ scrolled: scrolled }" :data-warm-holiday="holiday">
    <!-- 全屏氛围底图层(最底,压在 SunLightLayer 之下):默认每日天气 AI 生图,也可换成用户自己的背景。
         长时间不动的整屏展示改由统一屏保负责(设置 → 外观与显示 → 屏保) -->
    <div
      v-if="bgLayer"
      class="gc-weatherbg"
      :style="{ backgroundImage: bgLayer.image, backgroundSize: bgLayer.size, '--bg-base-opacity': bgLayer.opacity }"
    ></div>

    <div class="gc-wrap" :class="{ 'wide-workspace': isWorkspace(route.path), 'side-hidden': sideHidden, 'desk-edges': reserveDesk }">
      <!-- 顶栏:家庭名 + 返回按钮 + 工具栏(滚动时胞吐进来) + 晨暮叠放开关 -->
      <div class="gc-topbar">
        <button
          v-if="!canDragNav"
          class="gc-back gc-sidebar-toggle"
          type="button"
          :aria-label="sideHidden ? $t('mobile.showSidebar') : $t('mobile.hideSidebar')"
          :title="sideHidden ? $t('mobile.showSidebar') : $t('mobile.hideSidebar')"
          :aria-expanded="!sideHidden"
          aria-controls="warm-sidebar"
          @click="collapsed = !collapsed"
        >
          <svg
            width="20"
            height="20"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            stroke-width="1.7"
            stroke-linecap="round"
            aria-hidden="true"
          >
            <rect x="2.5" y="4" width="19" height="16" rx="3" />
            <path d="M9 4v16" />
            <path :d="sideHidden ? 'm14 9 3 3-3 3' : 'm17 9-3 3 3 3'" />
          </svg>
        </button>
        <div v-a11y-click class="gc-brand" :title="$t('warm.backHome')" @click="navigate('/')">
          <FamilyCover class="gc-logo" :src="appStore.family?.coverImage" :fallback="appIcon.image" />
          <div>
            <h1 class="gc-title">{{ familyName || 'ihomy' }}</h1>
            <p class="gc-sub">{{ familyDescription || $t('warm.tagline') }}</p>
          </div>
        </div>
        <button v-if="canBack" class="gc-back" :title="$t('warm.backPrev')" @click="navigateBack(router)">
          <svg
            viewBox="0 0 24 24"
            width="16"
            height="16"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
            stroke-linejoin="round"
          >
            <path d="M19 12H5" />
            <path d="M12 19l-7-7 7-7" />
          </svg>
        </button>
        <div class="gc-pin" :class="{ on: scrolled }"></div>
        <div class="gc-ctl">
          <SearchTrigger v-if="!scrolled && !route.meta.immersive" :compact="compactShell" />
          <div class="gc-lightpair">
            <WarmLampToggle v-if="lampAvailable" />
            <WarmModeToggle />
          </div>
        </div>
      </div>

      <!-- 模拟应用 -->
      <div class="gc-studio">
        <div class="gc-app">
          <!-- 侧栏:按分类分组,组头可折叠,默认只展开内容组 -->
          <aside id="warm-sidebar" v-show="!sideHidden" class="gc-side">
            <!-- 用户信息(固定,不随侧栏滚动):头像 + 昵称 + 所在家庭,点击进设置;未登录显示登录/注册 -->
            <div
              v-a11y-click
              class="gc-user"
              :title="userStore.isLoggedIn ? $t('warm.personalSettings') : $t('home.loginRegister')"
              @click="userStore.isLoggedIn ? navigate('/settings') : navigate('/login')"
            >
              <el-avatar :size="38" :src="userInfo?.avatar">{{ userInitial }}</el-avatar>
              <div class="gc-user-meta">
                <div class="gc-user-name">{{ userStore.isLoggedIn ? userInfo?.nickname || $t('warm.me') : $t('home.loginRegister') }}</div>
                <div class="gc-user-fam">{{ familyName || 'ihomy' }}</div>
              </div>
              <!-- 迷你天气(与光尘侧栏同款):图标 + 当前温度;悬浮看当地天气详情与全部预警;点击进天气页 -->
              <el-tooltip :trigger-keys="[]" v-if="sidebarWeather" placement="top-end" popper-class="mini-weather-popper">
                <template #content>
                  <div class="gc-mw-tip">
                    <div class="gc-mw-tip-head">
                      <span class="gc-mw-tip-city">{{ sidebarWeather.city || $t('weatherPage.title') }}</span>
                      <i v-if="sidebarWeather.iconCode" :class="'qi-' + sidebarWeather.iconCode" aria-hidden="true"></i>
                      <b v-if="sidebarWeather.temp != null" class="gc-mw-tip-temp">{{ sidebarWeather.temp }}°</b>
                    </div>
                    <div v-if="sidebarWeather.text" class="gc-mw-tip-text">{{ sidebarWeather.text }}</div>
                    <div v-if="tipReadings.length" class="gc-mw-tip-meta">
                      <span v-for="r in tipReadings" :key="r">{{ r }}</span>
                    </div>
                    <div v-if="sidebarWarnings.length" class="gc-mw-tip-warns">
                      <div v-for="w in sidebarWarnings" :key="w.id" class="gc-mw-warn-row">
                        <span class="gc-mw-warn-dot" :style="{ background: warnLevelColor(w.level) }"></span>
                        <span
                          >{{ w.typeName }} {{ w.level }}{{ $t('sidebar.warning') }} {{ (w.startTime || '').slice(5, 16) }} ~
                          {{ (w.endTime || '').slice(5, 16) }}</span
                        >
                      </div>
                    </div>
                  </div>
                </template>
                <span class="gc-mini-weather" v-a11y-click :aria-label="tipAriaLabel" @click.stop="navigate('/weather')">
                  <i :class="'qi-' + sidebarWeather.iconCode" class="gc-mw-icon"></i>
                  <span class="gc-mw-temp">{{ sidebarWeather.temp }}°</span>
                  <span v-if="topWarningBadge" class="gc-mw-warn" :style="{ color: warnLevelColor(topWarningBadge.level) }">
                    <WarnTriangle />
                  </span>
                </span>
              </el-tooltip>
            </div>
            <LastDoingCard v-if="showDockCard" variant="dock" />
            <nav class="gc-nav">
              <div v-for="g in navGroups" :key="g.category" class="gc-nav-group">
                <button
                  class="gc-nav-group-head"
                  :aria-expanded="!!expanded[g.category]"
                  :aria-current="!expanded[g.category] && g.items.some((m) => isActive(m.path, route)) ? 'location' : undefined"
                  @click="toggleGroup(g.category)"
                >
                  <svg
                    class="gc-chev"
                    :class="{ open: expanded[g.category] }"
                    viewBox="0 0 24 24"
                    width="12"
                    height="12"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="2"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  >
                    <path d="M9 18l6-6-6-6" />
                  </svg>
                  <span class="gc-group-label" :data-ornament="ornaments?.get(g)">{{ g.label }}</span>
                </button>
                <div v-if="expanded[g.category]" class="gc-nav-group-body">
                  <div
                    v-a11y-click
                    v-for="m in g.items"
                    :key="m.code"
                    class="gc-nav-item"
                    :aria-current="isActive(m.path, route) ? 'location' : undefined"
                    :class="{
                      act: isActive(m.path, route),
                      'widget-src': canDragNav && m.draggable && !m.added,
                      'widget-added': canDragNav && m.draggable && m.added,
                      'widget-none': canDragNav && !m.draggable,
                    }"
                    @click="onNavClick(m)"
                    @pointerdown="onNavMousedown(m, $event)"
                  >
                    <span class="gc-dot"></span>{{ m.title }}
                    <span v-if="canDragNav && m.draggable && m.added" class="gc-added-badge">{{ $t('warm.addedBadge') }}</span>
                  </div>
                </div>
              </div>
            </nav>
          </aside>

          <!-- 主区 -->
          <main class="gc-main" ref="mainEl">
            <ElderHome v-if="route.path === '/home' && isElder" />
            <WarmHome v-else-if="route.path === '/home'" :weather-bg="weatherBg" :holiday="holiday" />
            <router-view v-else v-slot="{ Component, route }">
              <transition :name="route.meta.transition || 'fade'" mode="out-in">
                <component :is="Component" :key="route.path" />
              </transition>
            </router-view>
          </main>
        </div>
      </div>
      <slot />
    </div>
  </div>

  <!-- 拖拽幽灵:导航胶囊形态(侧栏) ↔ 4×2 卡片形态(内容区,进入网格后交给网格占位呈现) -->
  <Teleport to="body">
    <div v-if="dragging" class="gc-drag-ghost" :class="{ 'is-card': overGrid }" :style="{ left: x + 'px', top: y + 'px' }">
      <span class="gc-drag-dot"></span>
      <span class="gc-drag-title">{{ label }}</span>
    </div>
  </Teleport>
</template>

<script setup>
import { computed, inject, watch, ref, onMounted, onBeforeUnmount, provide, nextTick, defineAsyncComponent } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { useAppIconStore } from '@/stores/appIcon'
import FamilyCover from '@/components/FamilyCover.vue'
import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'
import { SUN_LIGHT_KEY } from '@/utils/useSunLight'
import { useWeatherBg } from '@/composables/useWeatherBg'
import { useWarmOrnaments } from '@/composables/useWarmOrnaments'
import { initWarmBg, warmBgLayer, warmBgState } from '@/utils/warmBackground'
import WarmHome from '@/components/warm/WarmHome.vue'
import WarmLampToggle from '@/components/warm/WarmLampToggle.vue'
import WarmModeToggle from '@/components/warm/WarmModeToggle.vue'
import { useWarmWidgetDrag } from '@/utils/widgetDragData'
import { addedCodes } from '@/utils/warmHomeShared'
import { buildNavItems, groupNavItems, isActive } from '@/utils/navModules'
import { nextScrolled } from '@/utils/warmToolbar'
import { parentPathOf } from '@/utils/navParent'
import { navigateBack } from '@/utils/appBack'
import { warnLevelColor, topWarning } from '@/utils/dict'
import { useDisplayMode } from '@/composables/useDisplayMode'
import { isFeatureVisibleNow } from '@/composables/useFeatureGates'
import { useDevice, useSidebar } from '@/composables/useDevice'
import { isWorkspace } from '@/utils/adaptiveLayout'
import { useWindowDeskStore } from '@/stores/windowDesk'
import SearchTrigger from '@/components/SearchTrigger.vue'
import { lastDoingMode } from '@/utils/lastDoing'
import LastDoingCard from '@/components/lastdoing/LastDoingCard.vue'
import WarnTriangle from '@/components/WarnTriangle.vue'
import { ElMessage } from 'element-plus'

defineProps({ holiday: String })
const router = useRouter()
const route = useRoute()
const { t } = useI18n()
const appIcon = useAppIconStore()
const appStore = useAppStore()
const userStore = useUserStore()
const desk = useWindowDeskStore()
const reserveDesk = computed(
  () => route.name !== 'Home' && !route.meta.immersive && desk.enabled && desk.plan.length > 0 && !userStore.mustChangePassword,
)
const { isChild, isElder } = useDisplayMode()
const ElderHome = defineAsyncComponent(() => import('@/components/ElderHome.vue'))
const sunLight = inject(SUN_LIGHT_KEY)
// 侧栏模块拖入首页的共享拖拽状态(幽灵形态/位置由本组件渲染)
const { dragging, label, x, y, overGrid, startDrag } = useWarmWidgetDrag()
const { isWide, compactShell } = useDevice()
const collapsed = useSidebar()
const showDockCard = computed(() => userStore.isLoggedIn && lastDoingMode({ isMobile: false, isWide: isWide.value }) === 'dock')

const familyName = computed(() => appStore.familyName)
const familyDescription = computed(() => appStore.family?.description || '')

// 台灯开关:光影总开关全关时没有灯可开,不摆一颗永远暗着的按钮
const lampAvailable = computed(() => !!sunLight?.effectsEnabled?.value)

// 当前登录用户信息(侧栏顶部 .user 位置:头像 + 昵称 + 所在家庭)
const userInfo = computed(() => userStore.userInfo)
const userInitial = computed(() => (userInfo.value?.nickname || t('warm.me')).charAt(0))

// 侧栏迷你天气(与光尘侧栏同款):简版天气 + 预警徽标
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

// 天气→AI 生图的全屏氛围背景(「活窗」放大到整屏,最底层)
const { weatherBg, load: loadWeatherBg } = useWeatherBg()
// 外壳在设置页和首页之间常驻；回到天气窗时读取刚保存的风格。
watch(
  () => route.path === '/home',
  (home) => {
    if (home && sunLight?.weather?.value) loadWeatherBg(sunLight.weather.value)
  },
)
watch(
  () => sunLight?.weather?.value,
  (w) => {
    if (w) loadWeatherBg(w)
  },
  { immediate: true },
)

// 背景来源:默认天气图,用户也可在「设置 → 外观与显示 → 暖居背景」换成内置氛围或自己的照片。
// 本机偏好模块加载即生效;账号同步(换设备恢复)在 initWarmBg 里做一次。
initWarmBg()
const bgLayer = computed(() => warmBgLayer(warmBgState, { weatherUrl: weatherBg.value, isLoggedIn: userStore.isLoggedIn }))

// 背景照片待机浮现已并入统一屏保(components/screensaver/ScreensaverOverlay.vue):
// 长时间不动整屏展示、轻点退出;此处只保留常驻的氛围底图。

// 折叠状态:默认只展开内容组,其余组收起(点击组头切换)
const expanded = ref({ content: true })
const toggleGroup = (key) => {
  expanded.value = { ...expanded.value, [key]: !expanded.value[key] }
}

// 导航分组:复用共享单一数据源(NAV_PATHS + 分组规则),仅注入暖居特有的拖拽标记
const navGroups = computed(() => {
  const items = buildNavItems(appStore.modules, {
    hasOps: userStore.isOps || userStore.isOwner,
    child: isChild.value,
    isVisible: isFeatureVisibleNow,
  }).map((m) => {
    const draggable = m.code !== 'settings' && m.code !== 'ops'
    return { ...m, draggable, added: draggable ? addedCodes.value.has(m.code) : false }
  })
  return groupNavItems(items)
})
const ornaments = useWarmOrnaments(navGroups, 'sidebar', true)
const navigate = (path) => {
  if (route.path !== path) router.push(path)
}

// 编辑模式下:侧栏模块可拖入首页(仅首页,鼠标事件驱动,自定义幽灵随鼠标跨边界变形)
// settings/ops 是虚拟入口(不在 appStore.modules 内),draggable=false →「不可拖入」状态
const canDragNav = computed(() => appStore.homeEditMode && route.path === '/home')
const sideHidden = computed(() => collapsed.value && !canDragNav.value)
const onNavClick = (m) => {
  if (canDragNav.value && m.draggable) return
  navigate(m.path)
}
const onNavMousedown = (m, e) => {
  if (!canDragNav.value || !m.draggable) return
  if (m.added) {
    ElMessage.info(t('warm.alreadyAdded'))
    return
  } // 已拖入冲突:提示,不启动拖拽
  startDrag(m.code, m.title, e)
}

// 主区内部滚动:工具栏滚出内容窗口顶部时触发胞吐
const mainEl = ref(null)
const scrolled = ref(false)
const pinned = ref(false) // toolbar 是否在顶栏(反向延迟回来,配合 holder 渐显让内容平滑下移)
const threshold = ref(36)
// 胞吐一次会从内容流里拿掉的高度(工具栏 + 下边距):页面总高同步少这么多。
// 记账本这类「外壳工具栏 + 页签工具栏」双层页面一次会拿掉两份,临界页高下尤其明显。
// 胞吐期间工具栏在顶栏里量不到,只能沿用缓存值;所以进页/换页/改窗口尺寸 + 越过阈值那一刻都现量。
let pinLossPx = 0
const readPinLoss = () =>
  [...(mainEl.value?.querySelectorAll('.page-toolbar') ?? [])].reduce(
    (sum, el) => sum + el.offsetHeight + (parseFloat(getComputedStyle(el).marginBottom) || 0),
    0,
  )
const measureThreshold = () => {
  const main = mainEl.value
  if (!main) return
  const toolbar = main.querySelector('.page-toolbar')
  if (!toolbar) return // 本页没有工具栏,或工具栏正胞吐在顶栏里:沿用上次量值
  threshold.value = toolbar.getBoundingClientRect().top - main.getBoundingClientRect().top
  const loss = readPinLoss()
  if (loss > 0) pinLossPx = loss
}
const onMainScroll = () => {
  const el = mainEl.value
  if (!el) return
  // 窄窗口保留原位工具栏，避免多行筛选项塞入单行页头被裁掉。
  if (compactShell.value) {
    scrolled.value = false
    return
  }
  // 还没滚到阈值线(且未胞吐):不可能切换状态,先省掉这次布局读取
  if (!scrolled.value && el.scrollTop <= threshold.value - 4) return
  // 未胞吐时现量:工具栏可能晚于进页渲染(外壳工具栏先出、页签工具栏后出),缓存会少算;
  // 已胞吐时工具栏在顶栏里量不到,沿用缓存值
  if (!scrolled.value) {
    const loss = readPinLoss()
    if (loss > 0) pinLossPx = loss
  }
  const next = nextScrolled({
    scrolled: scrolled.value,
    scrollTop: el.scrollTop,
    scrollHeight: el.scrollHeight,
    clientHeight: el.clientHeight,
    threshold: threshold.value,
    loss: pinLossPx,
  })
  if (next !== scrolled.value) scrolled.value = next
}
const reMeasure = () => {
  measureThreshold()
  onMainScroll()
}
watch([sideHidden, compactShell], () => nextTick(reMeasure))
onMounted(() => {
  reMeasure()
  mainEl.value?.addEventListener('scroll', onMainScroll, { passive: true })
  window.addEventListener('resize', reMeasure, { passive: true })
})
onBeforeUnmount(() => {
  clearTimeout(pinTimer)
  mainEl.value?.removeEventListener('scroll', onMainScroll)
  window.removeEventListener('resize', reMeasure)
})
watch(
  () => route.fullPath,
  () =>
    nextTick(() => {
      // 换页后内容高度变了(scrollTop 被夹回顶部)但可能没有 scroll 事件,主动复核一次
      pinLossPx = 0
      reMeasure()
    }),
)

// pinned 跟随 scrolled:正向立即进顶栏,反向延迟回来(等 holder 渐显完成后 toolbar 再回位)
let pinTimer = null
watch(scrolled, (val) => {
  clearTimeout(pinTimer)
  if (val) {
    pinned.value = true
  } else {
    pinTimer = setTimeout(() => {
      pinned.value = false
    }, 450)
  }
})

provide('gc-scrolled', scrolled)
provide('gc-pinned', pinned)

// 工具栏胞吐 FLIP:工具栏视觉转移(pinned)时,从内容窗口顶部平滑飞到顶栏(细胞膜),外壳随后渐隐融合(膜溶解)
// 用 Web Animations API 做位移(避免内联 transition 覆盖外壳渐隐的 CSS transition)
watch(pinned, async (val) => {
  const toolbar = document.querySelector('.page-toolbar')
  if (!toolbar) return
  toolbar.classList.remove('fused')
  const first = toolbar.getBoundingClientRect()
  await nextTick()
  const last = toolbar.getBoundingClientRect()
  let dx, dy
  if (val) {
    // 正向:钳制起始位置到内容窗口顶部(避免滚动过快时从屏幕外滑入)
    const mainTop = mainEl.value?.getBoundingClientRect().top ?? last.top
    const startTop = Math.max(first.top, mainTop)
    dx = first.left - last.left
    dy = startTop - last.top
  } else {
    dx = first.left - last.left
    dy = first.top - last.top
  }
  if (!window.matchMedia('(prefers-reduced-motion: reduce)').matches && (Math.abs(dx) > 1 || Math.abs(dy) > 1)) {
    toolbar.animate([{ transform: `translate(${dx}px, ${dy}px)` }, { transform: 'translate(0, 0)' }], {
      duration: 450,
      easing: 'cubic-bezier(.4,0,.2,1)',
    })
  }
  // 外壳渐隐:FLIP 位移后半段开始膜融合
  if (val) setTimeout(() => toolbar.classList.add('fused'), 200)
})

const canBack = computed(() => !!parentPathOf(route.fullPath, router.getRoutes(), userStore.isPureOps ? '/ops' : '/home'))
</script>

<style>
.gc-root {
  min-height: 100vh;
  color: var(--color-text);
}

/* 全屏氛围底图(最底层,压在 SunLightLayer 之下):基础浓度由用户设置(默认=天气图的 30%);
   浓度走自定义属性,内联只覆写变量。长时间不动的整屏展示由统一屏保接管 */
.gc-weatherbg {
  position: fixed;
  inset: 0;
  z-index: 0;
  --bg-base-opacity: 0.3;
  background-size: cover;
  background-position: center;
  opacity: var(--bg-base-opacity);
  pointer-events: none;
}

/* ===== 预览壳 ===== */
.gc-wrap {
  position: relative;
  z-index: 10;
  max-width: 1180px;
  margin: 0 auto;
  height: 100vh;
  height: 100dvh;
  /* 给固定备案行留出独立空间，安装提示留在工作区外。 */
  padding: max(24px, var(--safe-area-inset-top)) max(20px, var(--safe-area-inset-right)) calc(30px + var(--safe-area-inset-bottom))
    max(20px, var(--safe-area-inset-left));
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  transition: max-width 0.35s ease;
}
.gc-wrap.wide-workspace {
  max-width: 1680px;
}
/* 桌沿有物件时给正文留出独立边界，避免遮住相册标题和侧栏操作。 */
.gc-wrap.desk-edges {
  padding-left: max(44px, var(--safe-area-inset-left));
  padding-right: max(44px, var(--safe-area-inset-right));
}
.gc-wrap.side-hidden .gc-app {
  grid-template-columns: minmax(0, 1fr);
}
.gc-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 18px;
  flex-wrap: nowrap;
  flex-shrink: 0;
  height: 44px;
}
.gc-brand {
  display: flex;
  align-items: center;
  gap: 14px;
  cursor: pointer;
  min-width: 0;
  /* 家庭名/简介过长时连品牌区一起截断,不挤走右侧返回键与晨暮开关 */
  max-width: min(520px, 41vw);
}
.gc-brand > div {
  min-width: 0;
}
.gc-logo {
  width: 44px;
  height: 44px;
  border-radius: 14px;
  display: block;
  object-fit: cover;
  box-shadow: var(--shadow);
  flex-shrink: 0;
}
.gc-title {
  font-size: 18px;
  margin: 0;
  font-weight: 650;
  letter-spacing: 0.3px;
  color: var(--color-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.gc-sub {
  margin: 2px 0 0;
  font-size: 12.5px;
  color: var(--color-text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.gc-ctl {
  display: flex;
  gap: 10px;
  align-items: center;
}
.gc-lightpair {
  display: flex;
  align-items: center;
}
/* 返回按钮(历史返回,无历史时隐藏) */
.gc-back {
  all: unset;
  cursor: pointer;
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  border: 1px solid var(--color-border);
  background: var(--color-card);
  color: var(--color-text-secondary);
  flex-shrink: 0;
  box-shadow: var(--shadow);
  transition:
    color 0.2s,
    background 0.2s;
}
.gc-back:focus-visible {
  outline: 2px solid var(--leaf-ink);
  outline-offset: 3px;
}
@media (any-pointer: coarse) {
  .gc-back,
  .gc-lightpair .warm-lamp,
  .gc-nav .gc-nav-group-head,
  .gc-nav .gc-nav-item {
    min-height: 44px;
    min-width: 44px;
  }
}
@media (max-width: 1079px) {
  .gc-wrap {
    padding-top: max(14px, var(--safe-area-inset-top));
    padding-right: max(14px, var(--safe-area-inset-right));
    padding-left: max(14px, var(--safe-area-inset-left));
  }
  .gc-topbar {
    gap: 8px;
    margin-bottom: 12px;
  }
  .gc-wrap .gc-main {
    padding: 16px;
  }
  .gc-ctl {
    gap: 4px;
  }
}
.gc-back:hover {
  color: var(--color-text);
  background: var(--color-card-2);
}
/* 工具栏胞吐进来的插槽(顶栏中间,左对齐) */
.gc-pin {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  justify-content: flex-start;
  height: 100%;
  overflow: hidden;
}
/* ===== studio 外框(钉在浏览器视口内,内容内部滚动) ===== */
.gc-studio {
  flex: 1;
  min-height: 0;
  display: flex;
  border-radius: 22px;
  overflow: hidden;
  /* 极淡双色底衬:右上陶土粉(--blob-1)+ 左下鼠尾草绿(--blob-3),压在最底不抢暖木米主调 */
  background:
    radial-gradient(560px 320px at 82% 4%, rgba(var(--blob-1), 0.12), transparent 64%),
    radial-gradient(520px 340px at 6% 96%, rgba(var(--blob-3), 0.12), transparent 62%), var(--color-bg);
  border: 1px solid var(--color-border);
  box-shadow: var(--shadow-hover);
}
.gc-app {
  display: grid;
  grid-template-columns: 230px minmax(0, 1fr);
  height: 100%;
  width: 100%;
}

/* 侧栏:纵向 flex,用户信息固定在顶部,导航在下方独立滚动 */
.gc-side {
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: linear-gradient(180deg, var(--color-card), var(--color-card-2));
  border-right: 1px solid var(--color-line);
}
.gc-nav {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 12px 14px 16px;
}
.gc-nav-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px 12px;
  border-radius: 11px;
  font-size: 13.5px;
  color: var(--color-text-secondary);
  cursor: pointer;
  margin-bottom: 2px;
  transition: 0.2s;
}
.gc-nav-item:hover {
  background: var(--color-line);
  color: var(--color-text);
}
.gc-nav-item.act {
  background: var(--color-brand);
  color: var(--color-card);
  box-shadow: var(--shadow);
}
/* 编辑模式三态:待拖入(可拖入且未添加)/ 已拖入冲突(已添加)/ 不可拖入(settings·ops) */
.gc-nav-item.widget-src {
  cursor: grab;
  touch-action: none;
  background: rgba(var(--color-brand-rgb), 0.1);
  border: 1px dashed rgba(var(--color-brand-rgb), 0.45);
  transition:
    background 0.2s,
    border-color 0.2s,
    box-shadow 0.2s,
    transform 0.2s;
}
.gc-nav-item.widget-src:hover {
  background: rgba(var(--color-brand-rgb), 0.22);
  border-color: rgba(var(--color-brand-rgb), 0.7);
  box-shadow: 0 6px 20px rgba(var(--color-brand-rgb), 0.16);
  transform: translateX(3px);
}
.gc-nav-item.widget-src:active {
  cursor: grabbing;
}
/* 已拖入冲突:降透明 + 禁用光标 + 灰色虚线,右侧「已在首页」角标 */
.gc-nav-item.widget-added {
  cursor: not-allowed;
  opacity: 0.5;
  border: 1px dashed var(--color-border);
}
.gc-nav-item.widget-added:hover {
  background: transparent;
}
.gc-added-badge {
  margin-left: auto;
  flex-shrink: 0;
  font-size: 10.5px;
  padding: 2px 7px;
  border-radius: 8px;
  color: var(--color-text-tertiary);
  background: var(--color-line);
}
/* 不可拖入(编辑模式下 settings/ops):降透明,仍可点击导航 */
.gc-nav-item.widget-none {
  opacity: 0.45;
}
.gc-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: currentColor;
  opacity: 0.7;
  flex-shrink: 0;
}

/* 拖拽幽灵:导航胶囊形态,进入网格时放大并渐隐(交给 WarmHome 网格占位呈现 4×2 卡片) */
.gc-drag-ghost {
  position: fixed;
  z-index: var(--z-immersive);
  pointer-events: none;
  transform: translate(14px, 12px);
  transform-origin: top left;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px 14px;
  border-radius: 11px;
  background: var(--color-card);
  border: 1px dashed var(--color-accent, var(--color-brand));
  box-shadow: var(--shadow-hover);
  color: var(--color-text);
  font-size: 13.5px;
  white-space: nowrap;
  opacity: 1;
  transition:
    transform 0.3s cubic-bezier(0.34, 1.56, 0.64, 1),
    opacity 0.22s ease,
    padding 0.3s,
    border-radius 0.3s;
}
.gc-drag-ghost.is-card {
  transform: translate(14px, 12px) scale(1.6);
  opacity: 0;
  padding: 24px;
  border-radius: 16px;
}
.gc-drag-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--color-accent, var(--color-brand));
  flex-shrink: 0;
}
.gc-drag-title {
  font-weight: 600;
}

/* 侧栏用户信息(预览 .side .user):头像 + 昵称 + 所在家庭;固定在侧栏顶部不随导航滚动 */
.gc-user {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 20px 20px 16px;
  border-bottom: 1px solid var(--color-line);
  cursor: pointer;
}
.gc-user .el-avatar {
  flex-shrink: 0;
  background: var(--color-green);
  color: var(--color-card);
  font-weight: 700;
}
.gc-user-meta {
  flex: 1;
  min-width: 0;
}
.gc-user-name {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--color-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.gc-user-fam {
  font-size: 11.5px;
  color: var(--color-text-tertiary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
/* 迷你天气(与光尘侧栏同款):图标 + 温度 + 预警徽标,点击进天气详情页 */
.gc-mini-weather {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 3px 6px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.2s;
}
.gc-mini-weather:hover {
  background: var(--color-line);
}
.gc-mw-icon {
  font-size: 16px;
  line-height: 1;
  color: var(--color-text);
}
.gc-mw-temp {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
}
.gc-mw-warn {
  display: inline-flex;
  align-items: center;
  font-size: 14px;
}
/* 弹层挂在 body 下,本文件是非 scoped 样式块,直接写类名即可(别包 :global) */
.mini-weather-popper {
  max-width: 320px;
}
/* 悬浮详情:城市 + 天气 + 读数,整块竖向排;读数小字并排换行 */
.gc-mw-tip {
  min-width: 152px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.gc-mw-tip-head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}
.gc-mw-tip-city {
  font-weight: 600;
}
.gc-mw-tip-head > i {
  font-size: 15px;
  line-height: 1;
}
.gc-mw-tip-temp {
  margin-left: auto;
  font-size: 15px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.gc-mw-tip-text {
  font-size: 12px;
  line-height: 1.6;
  opacity: 0.85;
}
.gc-mw-tip-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 2px 10px;
  font-size: 12px;
  line-height: 1.6;
  opacity: 0.9;
  font-variant-numeric: tabular-nums;
}
.gc-mw-tip-warns {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-top: 2px;
  padding-top: 4px;
  border-top: 1px solid rgba(255, 255, 255, 0.18);
}
.gc-mw-warn-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  line-height: 1.6;
}
.gc-mw-warn-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: none;
}

/* 侧栏分组:组头可折叠,默认只展开内容组 */
.gc-nav-group {
  margin-bottom: 4px;
}
.gc-nav-group-head {
  all: unset;
  display: flex;
  align-items: center;
  gap: 7px;
  width: 100%;
  padding: 9px 12px;
  box-sizing: border-box;
  font-size: 11.5px;
  font-weight: 650;
  letter-spacing: 0.5px;
  color: var(--color-text-tertiary);
  cursor: pointer;
  transition: color 0.2s;
}
.gc-nav-group-head:hover {
  color: var(--color-text-secondary);
}
.gc-chev {
  flex-shrink: 0;
  transition: transform 0.2s ease;
}
.gc-chev.open {
  transform: rotate(90deg);
}
.gc-group-label {
  flex: 1;
}
.gc-nav-group-body {
  display: flex;
  flex-direction: column;
}
.gc-nav-group-body .gc-nav-item {
  padding-left: 28px;
}

/* 主区(内部滚动) */
.gc-main {
  min-width: 0;
  min-height: 0;
  overflow-y: auto;
  padding: 24px;
}
/* 登录/注册页在暖居内容区内垂直居中:覆盖 .login-page 的 100vh,按内容区实际高度填充(否则被顶栏/studio 顶得偏下并产生滚动)。
 * 加 html.theme-warm 前缀提权:Login.vue 的 scoped .login-page{min-height:100vh} 懒加载注入更晚、同权时会把这里覆盖掉。 */
html.theme-warm .gc-main .login-page {
  min-height: 100%;
}

/* ===== 户型图编辑专注模式(Item 页编辑态时在 <html> 上挂 fp-edit-focus)=====
 * 画板优先:隐藏侧栏导航,外壳拉宽到主区净宽=85vw(gc-wrap 左右 padding 共 40px),
 * studio 的双色渐变底衬一并取消,减少画布周围的视觉噪音。 */
html.fp-edit-focus .gc-side {
  display: none;
}
html.fp-edit-focus .gc-app {
  grid-template-columns: 1fr;
}
html.fp-edit-focus .gc-wrap {
  max-width: calc(85vw + 40px);
}
html.fp-edit-focus .gc-studio {
  background: var(--color-bg);
}

/* 暖居下 Item 页按主区可视高度撑满(fp-page 默认 100dvh 比 gc-main 可视区高约 158px,
 * 画板底部被裁掉要滚动才能看全);height:100% 让画板一屏铺满、不再产生内部滚动。 */
html.theme-warm .gc-main .fp-page {
  height: 100%;
}

/* 按钮/标签(暖居专属) */
.gc-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid var(--color-border);
  background: var(--color-line);
  color: var(--color-text-secondary);
  border-radius: 11px;
  padding: 9px 16px;
  font-size: 13px;
  cursor: pointer;
  transition: 0.2s;
  font-weight: 550;
}
.gc-btn:hover {
  background: var(--color-card-2);
  color: var(--color-text);
}
.gc-btn.ghost {
  background: transparent;
}
.gc-btn.sm {
  padding: 6px 12px;
  font-size: 12px;
  border-radius: 9px;
}

/* 窄窗保留顶栏的展开侧栏入口，切换移动外壳后由底栏接管。 */
</style>
