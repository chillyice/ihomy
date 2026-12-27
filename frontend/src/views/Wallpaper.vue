<!-- 壁纸页 /wallpaper(meta.public + meta.standalone):家庭私有「只读氛围屏」。
     定位:桌面壁纸/常开副屏用,只做展示——时钟、天气、家人照片轮播、纪念日、待办、动态流、计划、提醒、太阳驱动的光影。
     设计边界(勿扩张):除首次登录与「积分签到」外不含任何写操作、不上传、不导航;要写博客传照片回正常 ihomy 窗口。
     交互(V9.93 起):天气 AI 生图为常驻底图(与暖居外壳同源 useWeatherBg);照片/纪念日/待办
          三个小组件常驻显示,整卡可拖拽,位置固化进 localStorage(浏览器与 WE 环境各自记忆);
          角落控件仍保留「移动浮现、静止 2.2s 淡出」(待机浮现照片的旧逻辑已移除)。
     照片组件(V16.63 起):由扇形卡堆改为「一次一张」的可切换轮播(左右键 / 圆点 / 6s 自动),
          切换控件不触发整卡拖拽;组件启用清单按账号同步(桌面壁纸里点不到角落面板也能跟着浏览器走)。
     组件可增删:组件库 WIDGET_DEFS 列出可用小组件(照片/纪念日/待办 + 动态流/家庭计划/提醒 +
          本月收支/积分/今日菜谱/健康),在角落控件的「组件」面板里点一下即添加/移除,
          启用态落 localStorage ihomy:wallpaper:widgets:v1(默认开照片/纪念日/待办,与旧版视觉一致;
          新组件默认关)。新增组件的落点:注册表加一条 + 模板加 isOn('id') 分支 + 样式补默认坐标;
          未启用的组件不取数(壁纸请求数不随组件库膨胀),账本按成员档位(NONE 不取数)。
          原角落控件里的「复制壁纸令牌」按钮已移除,令牌入口只留设置页一处。
     主题:独立产品页自带配色——主题偏好存本页自己的键(缺省暖居),不跟站点 ihomy-theme 走;
          「自动」由太阳高度角驱动(useSunLight 内 applyAuto)。
     装帧:暖居主题下与暖居首页同材质(纸纹底 + 水粉卡纸小组件 + 亚麻书布控件);其他主题保持原样。
     体积:本页刻意不引 Element Plus(原生 input/button + 主题 CSS 变量),保证壁纸首屏轻量。
     Wallpaper Engine:壳页(wallpaper-engine/)顶层跳转本页,属性面板的主题/晨暮走查询参数、令牌走 hash(见 onMessage)。 -->
<template>
  <div class="wp" :class="{ 'has-bg': !!weatherBg }" @mousemove="onMove" @touchstart.passive="onMove">
    <!-- 兜底底色:用户关掉毛玻璃等特效时也不留白 -->
    <div class="wp-base" aria-hidden="true"></div>

    <!-- 天气→AI 生图氛围底图(z=1,压在兜底底色之上、光影层之下;无图时隐藏走主题渐变) -->
    <div
      class="wp-weatherbg"
      :class="{ on: weatherBg }"
      :style="weatherBg ? { backgroundImage: `url(${weatherBg})` } : null"
      aria-hidden="true"
    ></div>

    <!-- 全局光影层(体积光/窗影/尘/台灯/天气特效);太阳与天气状态由 App.vue provide -->
    <SunLightLayer />

    <!-- 常态环境层:时钟 + 天气(壁纸的主体内容,固定左下不可拖) -->
    <div class="wp-ambient">
      <div class="wp-time">{{ clock.time }}</div>
      <div class="wp-meta">
        {{ clock.date }} · {{ clock.week }}
        <span v-if="familyName"> · {{ familyName }}</span>
      </div>
      <div v-if="weather && (temperature != null || weather.text || weather.city)" class="wp-weather">
        <span v-if="temperature != null" class="wp-temp">{{ temperature }}°</span>
        <span class="wp-wtext">{{ weather.text }}</span>
        <span class="wp-wcity">{{ weather.city }}</span>
      </div>
    </div>

    <!-- 小组件:组件库见 WIDGET_DEFS,默认只开照片/纪念日/待办,其余在角落「组件」面板里添加。
         常驻显示、整卡可拖拽、位置记忆;光影层仍在其上(照片被光柱/浮尘覆盖) -->
    <div
      v-if="isOn('photos') && photos.length"
      class="wp-widget wpw-photos"
      :class="{ placed: widgetPos.photos, dragging: dragId === 'photos' }"
      :style="widgetStyle('photos')"
      @pointerdown="onWidgetDown('photos', $event)"
    >
      <div class="wp-stage">
        <div class="wp-viewport">
          <Transition :name="photoDir > 0 ? 'wps-next' : 'wps-prev'">
            <img
              v-if="topPhoto"
              :key="topPhoto.id || topPhoto.url"
              class="wp-photo"
              :src="topPhoto.url"
              :alt="topPhoto.description || ''"
              draggable="false"
            />
          </Transition>
          <template v-if="photos.length > 1">
            <button type="button" class="wp-nav prev" :aria-label="$t('wallpaper.prevPhoto')" @pointerdown.stop @click.stop="prevPhoto">
              <svg viewBox="0 0 24 24"><path d="M15 5l-7 7 7 7" /></svg>
            </button>
            <button type="button" class="wp-nav next" :aria-label="$t('wallpaper.nextPhoto')" @pointerdown.stop @click.stop="nextPhoto">
              <svg viewBox="0 0 24 24"><path d="M9 5l7 7-7 7" /></svg>
            </button>
            <div v-if="photos.length <= 12" class="wp-dots">
              <button
                v-for="(p, i) in photos"
                :key="p.id || p.url"
                type="button"
                class="wp-dot"
                :class="{ on: i === photoIndex }"
                :aria-label="String(i + 1)"
                :aria-current="i === photoIndex"
                @pointerdown.stop
                @click.stop="goPhoto(i)"
              ></button>
            </div>
            <div v-else class="wp-count">{{ photoIndex + 1 }} / {{ photos.length }}</div>
          </template>
        </div>
      </div>
      <div v-if="topPhoto?.description" class="wp-cap">{{ topPhoto.description }}</div>
    </div>

    <div
      v-if="isOn('anni') && userStore.isLoggedIn && anniEvents.length"
      class="wp-widget wpw-anni"
      :class="{ placed: widgetPos.anni, dragging: dragId === 'anni' }"
      :style="widgetStyle('anni')"
      @pointerdown="onWidgetDown('anni', $event)"
    >
      <div class="wpw-title">{{ $t('wallpaper.widgetAnni') }}</div>
      <div class="wpw-body">
        <div v-for="(ev, i) in anniEvents" :key="i" class="wpw-row">
          <div class="wpw-info">
            <div class="wpw-name">{{ ev.label }}</div>
            <div class="wpw-sub">{{ fmtEventDate(ev.date) }}</div>
          </div>
          <div class="wpw-days" :class="{ today: ev.days === 0 }">
            <template v-if="ev.days === 0">{{ $t('wallpaper.today') }}</template>
            <template v-else
              >{{ ev.days }}<span class="wpw-days-unit">{{ $t('wallpaper.daysUnit') }}</span></template
            >
          </div>
        </div>
      </div>
    </div>

    <div
      v-if="isOn('task') && userStore.isLoggedIn && todoTasks.length"
      class="wp-widget wpw-task"
      :class="{ placed: widgetPos.task, dragging: dragId === 'task' }"
      :style="widgetStyle('task')"
      @pointerdown="onWidgetDown('task', $event)"
    >
      <div class="wpw-title">{{ $t('wallpaper.widgetTodo') }}</div>
      <div class="wpw-body">
        <div v-for="tk in todoTasks" :key="tk.id" class="wpw-row">
          <div class="wpw-name wpw-task-name">{{ tk.title }}</div>
          <div v-if="tk.rewardType === 'POINTS'" class="wpw-reward">
            {{ $t('task.rewardPointsText', { points: tk.rewardPoints }) }}
          </div>
          <div v-else-if="tk.rewardType === 'ITEM'" class="wpw-reward">{{ tk.rewardItem }}</div>
        </div>
      </div>
    </div>

    <!-- 家庭动态流(只读;启用才取数,未开时不打这个请求) -->
    <div
      v-if="isOn('feed') && feedItems.length"
      class="wp-widget wpw-feed"
      :class="{ placed: widgetPos.feed, dragging: dragId === 'feed' }"
      :style="widgetStyle('feed')"
      @pointerdown="onWidgetDown('feed', $event)"
    >
      <div class="wpw-title">{{ $t('wallpaper.wFeed') }}</div>
      <div class="wpw-body">
        <div v-for="(f, i) in feedItems" :key="i" class="wpw-row">
          <div class="wpw-info">
            <div class="wpw-name">{{ feedText(f) }}</div>
            <div class="wpw-sub">{{ feedTypeLabel(f) }}</div>
          </div>
        </div>
      </div>
    </div>

    <!-- 家庭计划(只读) -->
    <div
      v-if="isOn('plan') && plans.length"
      class="wp-widget wpw-plan"
      :class="{ placed: widgetPos.plan, dragging: dragId === 'plan' }"
      :style="widgetStyle('plan')"
      @pointerdown="onWidgetDown('plan', $event)"
    >
      <div class="wpw-title">{{ $t('wallpaper.wPlan') }}</div>
      <div class="wpw-body">
        <div v-for="p in plans" :key="p.id" class="wpw-row">
          <div class="wpw-info">
            <div class="wpw-name">{{ p.title }}</div>
            <div class="wpw-sub">{{ fmtPlanSub(p) }}</div>
          </div>
        </div>
      </div>
    </div>

    <!-- 提醒事项(只读) -->
    <div
      v-if="isOn('reminder') && reminders.length"
      class="wp-widget wpw-reminder"
      :class="{ placed: widgetPos.reminder, dragging: dragId === 'reminder' }"
      :style="widgetStyle('reminder')"
      @pointerdown="onWidgetDown('reminder', $event)"
    >
      <div class="wpw-title">{{ $t('wallpaper.wReminder') }}</div>
      <div class="wpw-body">
        <div v-for="r in reminders" :key="r.id" class="wpw-row">
          <div class="wpw-info">
            <div class="wpw-name">{{ r.title }}</div>
            <div class="wpw-sub">{{ fmtRemindSub(r) }}</div>
          </div>
        </div>
      </div>
    </div>

    <!-- 本月收支(账本可读的成员才显示;数字卡只有三列,不做趋势图;本月无记录时给空态) -->
    <div
      v-if="isOn('book') && userStore.canReadBook"
      class="wp-widget wpw-book"
      :class="{ placed: widgetPos.book, dragging: dragId === 'book' }"
      :style="widgetStyle('book')"
      @pointerdown="onWidgetDown('book', $event)"
    >
      <div class="wpw-title">{{ $t('wallpaper.wBook') }}</div>
      <div v-if="bookSummary?.count" class="wpw-nums">
        <div class="wpw-num">
          <div class="wpw-num-v income">+{{ moneyText(bookSummary.income) }}</div>
          <div class="wpw-num-k">{{ $t('wallpaper.bookIncome') }}</div>
        </div>
        <div class="wpw-num">
          <div class="wpw-num-v expense">−{{ moneyText(bookSummary.expense) }}</div>
          <div class="wpw-num-k">{{ $t('wallpaper.bookExpense') }}</div>
        </div>
        <div class="wpw-num">
          <div class="wpw-num-v">{{ moneyText(bookSummary.balance) }}</div>
          <div class="wpw-num-k">{{ $t('wallpaper.bookBalance') }}</div>
        </div>
      </div>
      <div v-else class="wpw-sub">{{ $t('wallpaper.bookEmpty') }}</div>
    </div>

    <!-- 积分(余额 + 连续天数 + 签到;签到是本页唯一的写操作,控件不触发拖拽) -->
    <div
      v-if="isOn('points')"
      class="wp-widget wpw-points"
      :class="{ placed: widgetPos.points, dragging: dragId === 'points' }"
      :style="widgetStyle('points')"
      @pointerdown="onWidgetDown('points', $event)"
    >
      <div class="wpw-title">{{ $t('wallpaper.wPoints') }}</div>
      <template v-if="pointsStats">
        <div class="wpw-points-row">
          <span class="wpw-big">{{ pointsStats.balance ?? 0 }}</span>
          <span v-if="pointsStats.streak" class="wpw-points-sub">{{ $t('wallpaper.pointsStreak', { n: pointsStats.streak }) }}</span>
        </div>
        <div class="wpw-sub">
          <span v-if="pointsStats.checkedToday">{{ $t('wallpaper.pointsChecked') }}</span>
          <button v-else type="button" class="wpw-checkin" :disabled="checkingIn" @pointerdown.stop @click.stop="doCheckin">
            {{ checkingIn ? $t('wallpaper.checkinBusy') : $t('wallpaper.pointsCheckin', { n: pointsStats.todayPoints ?? 5 }) }}
          </button>
        </div>
      </template>
      <div v-else class="wpw-sub">{{ $t('wallpaper.pointsEmpty') }}</div>
    </div>

    <!-- 今日菜谱(只读:后端今日推荐,最多三条;没有菜谱时给空态) -->
    <div
      v-if="isOn('kitchen')"
      class="wp-widget wpw-kitchen"
      :class="{ placed: widgetPos.kitchen, dragging: dragId === 'kitchen' }"
      :style="widgetStyle('kitchen')"
      @pointerdown="onWidgetDown('kitchen', $event)"
    >
      <div class="wpw-title">{{ $t('wallpaper.wKitchen') }}</div>
      <div v-if="recipes.length" class="wpw-body">
        <div v-for="r in recipes" :key="r.id" class="wpw-row">
          <div class="wpw-name">{{ r.name }}</div>
        </div>
      </div>
      <div v-else class="wpw-sub">{{ $t('wallpaper.kitchenEmpty') }}</div>
    </div>

    <!-- 健康摘要(只读,永远是本人数据:昨晚睡眠 + 今日步数;与首页健康卡同源同口径;无数据给空态) -->
    <div
      v-if="isOn('health') && userStore.isLoggedIn"
      class="wp-widget wpw-health"
      :class="{ placed: widgetPos.health, dragging: dragId === 'health' }"
      :style="widgetStyle('health')"
      @pointerdown="onWidgetDown('health', $event)"
    >
      <div class="wpw-title">{{ $t('wallpaper.wHealth') }}</div>
      <div v-if="healthSummary?.hasData" class="wpw-body">
        <div class="wpw-row">
          <div class="wpw-name">{{ $t('wallpaper.healthSleep') }}</div>
          <div class="wpw-v">{{ healthSleepRow ? sleepText($t, healthSleepRow.sleepMin) : '—' }}</div>
        </div>
        <div class="wpw-row">
          <div class="wpw-name">{{ $t('wallpaper.healthSteps') }}</div>
          <div class="wpw-v">{{ healthStepsText }}</div>
        </div>
      </div>
      <div v-else class="wpw-sub">{{ $t('wallpaper.healthEmpty') }}</div>
    </div>

    <!-- 角落控件:鼠标移动浮现、静止隐去(壁纸不留常驻界面) -->
    <div class="wp-ui" :class="{ visible: uiVisible }">
      <div class="wp-seg">
        <button
          v-for="t in themeStore.themes"
          :key="t.id"
          class="wp-segbtn"
          :class="{ on: themeStore.theme === t.id }"
          @click="themeStore.setTheme(t.id)"
        >
          {{ t.label[locale === 'en' ? 'en' : 'zh'] }}
        </button>
      </div>
      <div class="wp-seg">
        <button
          class="wp-segbtn"
          :class="{ on: themeStore.autoMode }"
          :title="$t('wallpaper.autoHint')"
          @click="themeStore.setAutoMode(true)"
        >
          {{ $t('wallpaper.auto') }}
        </button>
        <button class="wp-segbtn" :class="{ on: !themeStore.autoMode && themeStore.mode === 'dawn' }" @click="themeStore.setMode('dawn')">
          {{ $t('wallpaper.dawn') }}
        </button>
        <button class="wp-segbtn" :class="{ on: !themeStore.autoMode && themeStore.mode === 'dusk' }" @click="themeStore.setMode('dusk')">
          {{ $t('wallpaper.dusk') }}
        </button>
      </div>
      <!-- 语言:WE 里 CEF 是 en-us,i18n 默认跟随浏览器语言会走英文,这里可显式切(WE 属性面板亦有同名选项) -->
      <div class="wp-seg">
        <button class="wp-segbtn" :class="{ on: locale === 'zh-CN' }" @click="setLang('zh-CN')">中</button>
        <button class="wp-segbtn" :class="{ on: locale === 'en' }" @click="setLang('en')">EN</button>
      </div>
      <!-- 组件:壁纸上显示哪些小组件在这里增删(点一下即添加/移除,启停记忆在 localStorage)。
           面板打开期间角落控件不自动淡出,否则用户点第二下之前控件就没了 -->
      <div class="wp-seg">
        <button class="wp-segbtn" :class="{ on: panelOpen }" @click="togglePanel">{{ $t('wallpaper.widgets') }}</button>
      </div>
      <div v-if="panelOpen" class="wp-widgets">
        <div class="wp-widgets-cap">{{ $t('wallpaper.widgetsTitle') }}</div>
        <button
          v-for="w in WIDGET_DEFS"
          :key="w.id"
          class="wp-widgets-row"
          :class="{ on: isOn(w.id) }"
          :aria-pressed="isOn(w.id)"
          @click="toggleWidget(w.id)"
        >
          <span class="wp-widgets-mark">{{ isOn(w.id) ? '✓' : '＋' }}</span>
          <span>{{ $t(w.label) }}</span>
        </button>
      </div>
    </div>

    <!-- 未登录:一次性登录卡(登录后本页只读;未登录时不显示任何家庭内容,演示家庭数据也不显示) -->
    <div v-if="!userStore.isLoggedIn" class="wp-login">
      <form class="wp-login-card" @submit.prevent="doLogin">
        <div class="wp-login-title"><IhomyWordmark /></div>
        <div class="wp-login-sub">{{ $t('wallpaper.loginSub') }}</div>
        <input
          v-model="form.email"
          class="wp-input"
          type="email"
          name="username"
          autocomplete="username"
          inputmode="email"
          autocapitalize="off"
          autocorrect="off"
          spellcheck="false"
          :placeholder="$t('wallpaper.email')"
        />
        <input
          v-model="form.password"
          class="wp-input"
          type="password"
          name="password"
          autocomplete="current-password"
          :placeholder="$t('wallpaper.password')"
        />
        <div class="wp-captcha">
          <input
            v-model="form.captchaCode"
            class="wp-input"
            name="captcha"
            autocomplete="off"
            autocapitalize="off"
            autocorrect="off"
            spellcheck="false"
            :placeholder="$t('wallpaper.captcha')"
          />
          <img
            v-a11y-click
            v-if="captchaImage"
            :src="captchaImage"
            class="wp-captcha-img"
            :alt="$t('wallpaper.captcha')"
            :title="$t('wallpaper.captchaRefresh')"
            @click="loadCaptcha"
          />
        </div>
        <div v-if="loginError" class="wp-login-err">{{ loginError }}</div>
        <button class="wp-login-btn" type="submit" :disabled="loggingIn">
          {{ loggingIn ? $t('wallpaper.loggingIn') : $t('wallpaper.login') }}
        </button>
      </form>
    </div>
  </div>
</template>

<script setup>
import IhomyWordmark from '@/components/IhomyWordmark.vue'
import { ref, reactive, computed, inject, watch, onMounted, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import SunLightLayer from '@/components/SunLightLayer.vue'
import { SUN_LIGHT_KEY } from '@/utils/useSunLight'
import { useUserStore } from '@/stores/user'
import { useThemeStore, setThemePersist } from '@/stores/theme'
import { DEFAULT_THEME, THEMES, loadTheme } from '@/theme'
import { useWeatherBg } from '@/composables/useWeatherBg'
import { authApi, publicApi, homeApi, taskApi, planApi, reminderApi, bookApi, pointsApi, healthApi, kitchenApi } from '@/api'
import { syncPref, writePref } from '@/utils/userPref'
import { formatYuan } from '@/utils/money'
import { formatMetric, sleepText } from '@/utils/healthMetrics'
import { applyLocale } from '@/i18n'

const { locale, t } = useI18n()
const route = useRoute()
const userStore = useUserStore()
const themeStore = useThemeStore()
// 全局光影状态(App.vue provide):天气与太阳时隙都从这里取,本页不重复请求
const sunLight = inject(SUN_LIGHT_KEY, null)
const weather = computed(() => {
  const value = sunLight?.weather?.value
  return value && typeof value === 'object' && !Array.isArray(value) ? value : null
})
const temperature = computed(() => {
  const raw = weather.value?.temp
  if (typeof raw !== 'number' && !(typeof raw === 'string' && raw.trim())) return null
  const degrees = Number(raw)
  return Number.isFinite(degrees) ? Math.round(degrees) : null
})

// 天气→AI 生图氛围底图(与暖居外壳同源同缓存键;当前天气无图自动回退上一张,不留白)
const { weatherBg, load: loadWeatherBg } = useWeatherBg()
watch(
  weather,
  (w) => {
    if (w) loadWeatherBg(w)
  },
  { immediate: true },
)

// ========== 时钟(每秒对表,仅在显示串变化时写 ref,避免每帧无谓渲染) ==========
const clock = reactive({ time: '', date: '', week: '' })
let clockTimer = null
const syncClock = () => {
  const d = new Date()
  const time = `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
  const date = t('wallpaper.dateFmt', { m: d.getMonth() + 1, d: d.getDate() })
  const week = t(`weatherPage.w${d.getDay()}`)
  if (time !== clock.time) clock.time = time
  if (date !== clock.date) clock.date = date
  if (week !== clock.week) clock.week = week
}

// ========== 家人照片轮播(仅登录后拉取;未登录不显示任何家庭内容) ==========
const photos = ref([])
const photoIndex = ref(0)
// 切换方向:1 下一张 / -1 上一张,只决定入场滑动的方向
const photoDir = ref(1)
const familyName = ref('')
// 纪念日组件数据:后端已算好下一次日期与剩余天数(stats.upcomingEvents,与首页卡片同源)
const anniEvents = ref([])
const topPhoto = computed(() => photos.value[photoIndex.value] || null)
const nextPhoto = () => {
  const n = photos.value.length
  if (n < 2) return
  photoDir.value = 1
  photoIndex.value = (photoIndex.value + 1) % n
}
const prevPhoto = () => {
  const n = photos.value.length
  if (n < 2) return
  photoDir.value = -1
  photoIndex.value = (photoIndex.value - 1 + n) % n
}
const goPhoto = (i) => {
  if (i === photoIndex.value) return
  photoDir.value = i > photoIndex.value ? 1 : -1
  photoIndex.value = i
}
const loadPhotos = async () => {
  if (!userStore.isLoggedIn) return
  try {
    // 带 JWT 调公开聚合:后端识别为成员 → 返回 family 全量最新照片 + stats(纪念日 upcomingEvents 一并复用)
    const data = await publicApi.getHome()
    const list = Array.isArray(data?.photos) ? data.photos : []
    photos.value = list.filter((p) => p && p.url)
    if (photoIndex.value >= photos.value.length) photoIndex.value = 0
    if (!photos.value.length) stopSlide()
    if (data?.family?.name) familyName.value = data.family.name
    // 纪念日组件数据:后端已算好下一次日期与剩余天数(与首页卡片同源,零新增请求)
    anniEvents.value = Array.isArray(data?.stats?.upcomingEvents) ? data.stats.upcomingEvents.slice(0, 5) : []
  } catch (e) {
    // 网络/权限异常:保持环境层,照片/纪念日区留空即可(壁纸不弹错误提示)
  }
}

// ========== 待办组件(悬赏任务里进行中/待领取的,只读展示;壁纸不做任何写操作) ==========
const TODO_N = 5
const todoTasks = ref([])
const loadTodos = async () => {
  if (!userStore.isLoggedIn) return
  try {
    const list = await taskApi.list()
    // 进行中的排前面(更具体),待领取的在后;各保内部原有顺序
    todoTasks.value = (Array.isArray(list) ? list : [])
      .filter((tk) => tk && (tk.status === 'IN_PROGRESS' || tk.status === 'OPEN'))
      .sort((a, b) => (a.status === 'IN_PROGRESS' ? 0 : 1) - (b.status === 'IN_PROGRESS' ? 0 : 1))
      .slice(0, TODO_N)
  } catch (e) {
    // 静默:壁纸不弹错误
  }
}

// ========== 壁纸组件库:壁纸上显示哪些小组件,由角落「组件」面板增删 ==========
// 新增一种组件 = 这里加一条 + 模板里加一个 isOn('id') 的渲染分支(默认坐标在样式里)。
// 组件一律只读;未启用的组件不取数,组件库变大也不会多打请求(壁纸请求数是刻意控住的)。
const WIDGET_DEFS = [
  { id: 'photos', label: 'wallpaper.wPhotos' },
  { id: 'anni', label: 'wallpaper.widgetAnni' },
  { id: 'task', label: 'wallpaper.widgetTodo' },
  { id: 'feed', label: 'wallpaper.wFeed' },
  { id: 'plan', label: 'wallpaper.wPlan' },
  { id: 'reminder', label: 'wallpaper.wReminder' },
  { id: 'book', label: 'wallpaper.wBook' },
  { id: 'points', label: 'wallpaper.wPoints' },
  { id: 'kitchen', label: 'wallpaper.wKitchen' },
  { id: 'health', label: 'wallpaper.wHealth' },
]
// 默认开照片/纪念日/待办(与 V9.93 的常驻组件一致,升级后视觉不变);新增组件默认关,由用户自己添加
const DEFAULT_WIDGETS = ['photos', 'anni', 'task']
const WIDGETS_KEY = 'ihomy:wallpaper:widgets:v1'
// 账号级同步键:桌面壁纸(WE)里角落面板点不到鼠标,在浏览器里开好的组件要能跟着账号过去
const WIDGETS_PREF = 'wallpaper.widgets'
const enabled = ref(
  (() => {
    try {
      const raw = JSON.parse(localStorage.getItem(WIDGETS_KEY) || 'null')
      return Array.isArray(raw) ? raw.filter((id) => WIDGET_DEFS.some((w) => w.id === id)) : [...DEFAULT_WIDGETS]
    } catch (e) {
      return [...DEFAULT_WIDGETS]
    }
  })(),
)
const isOn = (id) => enabled.value.includes(id)
const saveWidgets = () => writePref(WIDGETS_KEY, WIDGETS_PREF, JSON.stringify(enabled.value))
// 登录后与账号对齐:服务端有这份清单就以它为准(换设备/换到 WE 即恢复);本机有而账号没有则交上去
const syncWidgets = async () => {
  const remote = await syncPref(WIDGETS_KEY, WIDGETS_PREF)
  if (!remote) return
  try {
    const arr = JSON.parse(remote)
    if (Array.isArray(arr)) {
      enabled.value = arr.filter((id) => WIDGET_DEFS.some((w) => w.id === id))
    }
  } catch (e) {
    /* 远端不是合法清单:保持本机现状 */
  }
}
const panelOpen = ref(false)
const togglePanel = () => {
  panelOpen.value = !panelOpen.value
  if (panelOpen.value) onMove()
}
const toggleWidget = (id) => {
  const i = enabled.value.indexOf(id)
  if (i >= 0) enabled.value.splice(i, 1)
  else enabled.value.push(id)
  saveWidgets()
  // 只补拉「刚加进来」这一个组件的数据(移除的留着数据无副作用,再加回来时立即可见);
  // 逐个全量重载会让连点几下变成一串重复请求
  if (i < 0) loadWidgetData(id)
  if (id === 'photos') startSlide()
}

// 组件数据:动态流/计划/提醒各自独立取数,只有启用了才打请求;
// 传 only 时只拉这一个(面板里新添一个组件时不惊动其它组件)
const feedItems = ref([])
const plans = ref([])
const reminders = ref([])
const bookSummary = ref(null)
const pointsStats = ref(null)
const recipes = ref([])
const healthSummary = ref(null)
const WIDGET_ROWS = 4
const loadWidgetData = async (only) => {
  if (!userStore.isLoggedIn) return
  if ((!only || only === 'feed') && isOn('feed')) {
    try {
      // 用成员视角的 /home/feed(而不是游客 publicView 的 /public/feed):壁纸显示本家庭动态
      const list = await homeApi.getFeed(8)
      feedItems.value = (Array.isArray(list) ? list : []).slice(0, WIDGET_ROWS)
    } catch (e) {
      /* 静默:壁纸不弹错误 */
    }
  }
  if ((!only || only === 'plan') && isOn('plan')) {
    try {
      const list = await planApi.list()
      plans.value = (Array.isArray(list) ? list : [])
        .filter((p) => p && p.status === 'ACTIVE')
        .sort((a, b) => String(a.targetDate || '9999').localeCompare(String(b.targetDate || '9999')))
        .slice(0, WIDGET_ROWS)
    } catch (e) {
      /* 静默 */
    }
  }
  if ((!only || only === 'reminder') && isOn('reminder')) {
    try {
      const list = await reminderApi.list()
      // 亲友圈分享来的提醒只读:完成态跟所属家庭走,壁纸上不列(避免误当自己的待办)
      reminders.value = (Array.isArray(list) ? list : [])
        .filter((r) => r && r.done !== 1 && !r.readOnly)
        .sort((a, b) => String(a.remindDate + a.remindTime).localeCompare(String(b.remindDate + b.remindTime)))
        .slice(0, WIDGET_ROWS)
    } catch (e) {
      /* 静默 */
    }
  }
  // 账本:档位 NONE 的成员看不了账目,连摘要也不取(与首页收支卡同口径)
  if ((!only || only === 'book') && isOn('book') && userStore.canReadBook) {
    try {
      bookSummary.value = await bookApi.summary()
    } catch (e) {
      /* 静默 */
    }
  }
  if ((!only || only === 'points') && isOn('points')) {
    try {
      pointsStats.value = await pointsApi.stats()
    } catch (e) {
      /* 静默 */
    }
  }
  // 今日菜谱:后端按家庭已有菜谱挑今日推荐(与首页菜谱卡同源)
  if ((!only || only === 'kitchen') && isOn('kitchen')) {
    try {
      const data = await kitchenApi.menu()
      recipes.value = (Array.isArray(data?.todayRecommend) ? data.todayRecommend : []).slice(0, 3)
    } catch (e) {
      /* 静默 */
    }
  }
  // 健康摘要只回本人(他人数据是 404),游客态由登录判断挡在前面
  if ((!only || only === 'health') && isOn('health')) {
    try {
      healthSummary.value = await healthApi.summary(7)
    } catch (e) {
      /* 静默 */
    }
  }
}

// 积分签到(本页唯一的写操作):成功后本地即时刷新余额/连续天数,失败(已签/网络)再拉一次概览对齐
const checkingIn = ref(false)
const doCheckin = async () => {
  if (checkingIn.value || pointsStats.value?.checkedToday) return
  checkingIn.value = true
  try {
    const res = await pointsApi.checkin()
    pointsStats.value = {
      ...(pointsStats.value || {}),
      balance: res?.balance ?? pointsStats.value?.balance ?? 0,
      streak: res?.streak ?? pointsStats.value?.streak ?? 0,
      checkedToday: true,
      todayPoints: 0,
    }
  } catch (e) {
    try {
      pointsStats.value = await pointsApi.stats()
    } catch (err) {
      /* 静默:壁纸不弹错误 */
    }
  } finally {
    checkingIn.value = false
  }
}

// 账本金额:整数省掉小数位(壁纸上的数字卡求紧凑,零头才显示两位小数)
const moneyText = (v) => formatYuan(v, Number(v) % 1 ? 2 : 0)
// 健康:今日行取最后一条;睡眠按「入睡日」落库,卡上取最近一条有睡眠的记录(与首页健康卡同口径)
const healthToday = computed(() => {
  const items = healthSummary.value?.items
  return Array.isArray(items) && items.length ? items[items.length - 1] : null
})
const healthSleepRow = computed(() => {
  const items = healthSummary.value?.items
  if (!Array.isArray(items)) return null
  for (let i = items.length - 1; i >= 0; i--) if (items[i].sleepMin != null) return items[i]
  return null
})
const healthStepsText = computed(() => {
  const v = healthToday.value?.steps
  return v != null ? `${formatMetric('STEPS', v)} ${t('wallpaper.stepsUnit')}` : '—'
})

// 动态流一行:一行文本 + 类型标签(与移动端首页动态流同口径,文案走 i18n)
const FEED_TYPES = ['blog', 'diary', 'photo', 'video', 'wish', 'task', 'recipe', 'book']
const feedTypeLabel = (f) => (FEED_TYPES.includes(f.type) ? t('wallpaper.feedType.' + f.type) : '')
const feedText = (f) => {
  if (f.type === 'photo') return t('wallpaper.feedPhotoCount', { n: f.count || 0 })
  if (f.type === 'diary') return (f.content || '').slice(0, 40)
  return f.title || ''
}
// 计划一行:目标日期 + 子任务进度(后端 list 已带 doneCount/totalCount)
const fmtPlanSub = (p) => {
  const parts = []
  if (p.targetDate) parts.push(fmtEventDate(p.targetDate))
  if (p.totalCount) parts.push(`${p.doneCount || 0}/${p.totalCount}`)
  return parts.join(' · ')
}
// 提醒一行:重复型显示「每日/每周/每月」(复用提醒页文案),一次性显示日期,后面统一带时间
const REPEAT_KEYS = { DAILY: 'reminder.daily', WEEKLY: 'reminder.weekly', MONTHLY: 'reminder.monthly' }
const fmtRemindSub = (r) => {
  const when = REPEAT_KEYS[r.repeatType] ? t(REPEAT_KEYS[r.repeatType]) : fmtEventDate(r.remindDate)
  return [when, (r.remindTime || '').slice(0, 5)].filter(Boolean).join(' ')
}

let photoRefreshTimer = null
// 家人随时会加照片/领任务:10 分钟级刷新(成员视图后端不缓存,别频繁打)。
// 页内登录的场景也要起算,否则登录后只加载一次、之后新数据再不出现。
const startPhotoRefresh = () => {
  if (photoRefreshTimer) return
  photoRefreshTimer = setInterval(() => {
    loadPhotos()
    loadTodos()
    loadWidgetData()
  }, 600000)
}

// 轮播:常驻跑(每 6s 换一张);照片不足 2 张不起
let slideTimer = null
const startSlide = () => {
  if (slideTimer || photos.value.length < 2) return
  slideTimer = setInterval(nextPhoto, 6000)
}
const stopSlide = () => {
  if (slideTimer) {
    clearInterval(slideTimer)
    slideTimer = null
  }
}
// 照片初始只有 1 张或稍后才补到多张时,自动启停轮播(否则永远停在第一张)
watch(
  () => photos.value.length,
  (n) => {
    if (n < 2) stopSlide()
    else startSlide()
  },
)

// 进入已登录状态后的统一收尾:页内登录、hash 令牌、WE 晚到令牌三条路都走这里
const enterLoggedIn = async () => {
  await loadPhotos()
  loadTodos()
  // 组件启用清单先与账号对齐,再按最终清单取数(WE 里点不到面板,靠浏览器开好后同步过来)
  await syncWidgets()
  loadWidgetData()
  startSlide()
  startPhotoRefresh()
}

// ========== 角落控件隐去(移动浮现、静止 2.2s 淡出;照片/小组件已常驻,不再有待机浮现) ==========
const UI_HIDE_MS = 2200
// 组件面板开着时给更长的停留:用户要连点几下增删,2.2s 太短会点到一半控件就淡走
const PANEL_HIDE_MS = 15000
const uiVisible = ref(false)
let uiHideTimer = null
const onMove = () => {
  uiVisible.value = true
  clearTimeout(uiHideTimer)
  uiHideTimer = setTimeout(
    () => {
      if (panelOpen.value) panelOpen.value = false
      uiVisible.value = false
    },
    panelOpen.value ? PANEL_HIDE_MS : UI_HIDE_MS,
  )
}

// ========== 小组件拖拽:pointerdown 拖动,位置固化 px 落 localStorage ==========
// 默认位置由 CSS 给(照片居中、纪念日右上、待办右下);拖过一次就固化为 px 坐标,
// 浏览器与 Wallpaper Engine 各是独立 localStorage,互不影响。
const WIDGET_POS_KEY = 'ihomy:wallpaper:widget-pos:v1'
const widgetPos = reactive(
  (() => {
    try {
      return JSON.parse(localStorage.getItem(WIDGET_POS_KEY) || '{}')
    } catch (e) {
      return {}
    }
  })(),
)
const dragId = ref('')
let dragCtx = null
// pointermove 一帧可能触发多次:合并到下一帧写一次位置,壁纸页长时间开着也不掉帧
let dragRaf = 0
let pendingMove = null
const clamp = (v, lo, hi) => Math.min(Math.max(v, lo), Math.max(lo, hi))

const saveWidgetPos = () => {
  try {
    localStorage.setItem(WIDGET_POS_KEY, JSON.stringify(widgetPos))
  } catch (e) {
    /* 无痕环境存不了就仅本次会话生效 */
  }
}

const applyWidgetMove = () => {
  dragRaf = 0
  if (!dragCtx || !pendingMove) return
  const e = pendingMove
  pendingMove = null
  const { id, dx, dy, w, h } = dragCtx
  widgetPos[id] = {
    x: clamp(e.clientX - dx, 0, window.innerWidth - w),
    y: clamp(e.clientY - dy, 0, window.innerHeight - h),
  }
}

const onWidgetDown = (id, e) => {
  if (e.button !== 0) return
  // 小屏长列表可在正文区上下滑动，标题仍用于拖动整张卡片。
  const list = e.target.closest?.('.wpw-body')
  if (list && list.scrollHeight > list.clientHeight + 1) return
  const r = e.currentTarget.getBoundingClientRect()
  // 把 CSS 默认位置固化成 px 坐标,从当前视觉位置无缝接管
  widgetPos[id] = { x: r.left, y: r.top }
  dragCtx = { id, dx: e.clientX - r.left, dy: e.clientY - r.top, w: r.width, h: r.height }
  dragId.value = id
  // 拖拽开始才挂监听器,结束即摘(事件监听器按需挂载,不要常驻)
  window.addEventListener('pointermove', onWidgetMove)
  window.addEventListener('pointerup', onWidgetUp)
  window.addEventListener('pointercancel', onWidgetUp)
  e.preventDefault()
}
const onWidgetMove = (e) => {
  if (!dragCtx) return
  pendingMove = e
  if (!dragRaf) dragRaf = requestAnimationFrame(applyWidgetMove)
}
const onWidgetUp = () => {
  if (dragRaf) {
    cancelAnimationFrame(dragRaf)
    dragRaf = 0
  }
  // 松手前最后一段位移还没上屏时,补到最终位置
  if (dragCtx && pendingMove) applyWidgetMove()
  dragCtx = null
  pendingMove = null
  dragId.value = ''
  window.removeEventListener('pointermove', onWidgetMove)
  window.removeEventListener('pointerup', onWidgetUp)
  window.removeEventListener('pointercancel', onWidgetUp)
  saveWidgetPos()
}
const widgetStyle = (id) => ({
  ...(widgetPos[id] ? { left: `${Math.round(widgetPos[id].x)}px`, top: `${Math.round(widgetPos[id].y)}px` } : {}),
  zIndex: dragId.value === id ? 60 : 30,
})
// 显示器切换/分辨率调整:把已固化的位置拉回可视区内
const onWinResize = () => {
  for (const id of Object.keys(widgetPos)) {
    const p = widgetPos[id]
    if (!p) continue
    const el = document.querySelector('.wpw-' + id)
    if (!el) continue
    const r = el.getBoundingClientRect()
    widgetPos[id] = { x: clamp(p.x, 0, window.innerWidth - r.width), y: clamp(p.y, 0, window.innerHeight - r.height) }
  }
}

// 纪念日下次日期后端给 ISO 串(YYYY-MM-DD),按当前语言格式化(复用 dateFmt)
const fmtEventDate = (iso) => {
  const m = /^(\d{4})-(\d{1,2})-(\d{1,2})$/.exec(iso || '')
  if (!m) return iso || ''
  return t('wallpaper.dateFmt', { m: Number(m[2]), d: Number(m[3]) })
}

// ========== 登录(一次性;token 落 localStorage,后续由 request.js 401 自动续期) ==========
const form = reactive({ email: '', password: '', captchaCode: '' })
const captchaId = ref('')
const captchaImage = ref('')
const loggingIn = ref(false)
const loginError = ref('')
const loadCaptcha = async () => {
  try {
    const data = await authApi.captcha()
    captchaId.value = data.captchaId
    captchaImage.value = data.image
  } catch (e) {
    loginError.value = t('wallpaper.captchaFailed')
  }
}
const doLogin = async () => {
  if (loggingIn.value) return
  loginError.value = ''
  if (!form.email.trim() || !form.password || !form.captchaCode.trim()) {
    loginError.value = t('wallpaper.needAll')
    return
  }
  loggingIn.value = true
  try {
    await userStore.login({
      email: form.email.trim(),
      password: form.password,
      captchaId: captchaId.value,
      captchaCode: form.captchaCode.trim(),
    })
    form.password = ''
    form.captchaCode = ''
    await enterLoggedIn()
  } catch (e) {
    loginError.value = t('wallpaper.loginFailed')
    form.captchaCode = ''
    loadCaptcha()
  } finally {
    loggingIn.value = false
  }
}

// ========== 主题与 WE 偏好(独立产品页:主题偏好自己一份,缺省暖居) ==========
// 壁纸不跟站点主题走:偏好存本页自己的键 ihomy:wallpaper:theme:v1(缺省暖居),
// 在角落里改主题/晨暮只影响壁纸,不会覆盖站点的 ihomy-theme(壁纸是独立产品页,自带配色接管 html)。
// 壳页把属性面板的 theme/mode/lang 挂在查询串上带过来(见 wallpaper-engine/index.html),
// 有查询参数时以它为准并写回壁纸偏好。初始化在 setup 里同步做,避免首帧先闪一下站点主题。
// 只做一次:属性本身就是页面加载时一次性送达的,后续改面板需重启预览。
const WP_THEME_KEY = 'ihomy:wallpaper:theme:v1'
const loadWpTheme = () => {
  try {
    const raw = JSON.parse(localStorage.getItem(WP_THEME_KEY) || 'null')
    if (!raw || typeof raw !== 'object') return { ...DEFAULT_THEME }
    return {
      theme: THEMES[raw.theme] ? raw.theme : DEFAULT_THEME.theme,
      mode: raw.mode === 'dawn' || raw.mode === 'dusk' ? raw.mode : DEFAULT_THEME.mode,
      autoMode: typeof raw.autoMode === 'boolean' ? raw.autoMode : DEFAULT_THEME.autoMode,
    }
  } catch (e) {
    return { ...DEFAULT_THEME }
  }
}
const saveWpTheme = () => {
  try {
    localStorage.setItem(WP_THEME_KEY, JSON.stringify({ theme: themeStore.theme, mode: themeStore.mode, autoMode: themeStore.autoMode }))
  } catch (e) {
    /* 无痕环境:仅本次会话生效 */
  }
}
const applyInitialPrefs = () => {
  const q = route.query
  const saved = loadWpTheme()
  const qTheme = THEMES[q.theme] ? q.theme : ''
  const qMode = q.mode === 'dawn' || q.mode === 'dusk' ? q.mode : ''
  themeStore.setPreference(
    {
      theme: qTheme || saved.theme,
      mode: qMode || saved.mode,
      autoMode: q.mode === 'auto' ? true : qMode ? false : saved.autoMode,
    },
    { sweep: false },
  )
  // WE 的 CEF 语言是 en-us,i18n 默认跟随浏览器语言 → 壁纸在 WE 里会走英文,故用属性显式指定
  if (q.lang === 'zh') applyLocale('zh-CN')
  else if (q.lang === 'en') applyLocale('en')
}
// 本页一切主题变化(角落控件 / WE 属性 / 日出日落自动切晨暮)都落到壁纸自己的偏好
setThemePersist(false)
applyInitialPrefs()
watch(() => [themeStore.theme, themeStore.mode, themeStore.autoMode], saveWpTheme)

// 角落控件里的语言切换(与 WE 属性面板等效;未登录时也能用)。applyLocale 会一并写进 ihomy-lang。
const setLang = (l) => applyLocale(l)

// ========== 壁纸令牌:桌面壁纸拿不到键盘,登录卡填不了,改由属性面板粘令牌换取正式会话 ==========
// 令牌走 URL hash(不发给服务器);换到会话后由 userStore 落进 WE 自己的 localStorage,
// 之后靠 request.js 的 401 自动续期(两个 token 都轮换)保活,不必每次开屏都靠属性面板。
// 注:令牌的投递时机见壳页(wallpaper-engine/index.html)的 go() —— WE 分次投递属性,壳页要等静默再跳,
// 否则令牌会被丢掉(V9.90 修)。
const exchangeToken = async (tk) => {
  if (!tk) return false
  // ⚠ 本地已有会话时不要用属性里的令牌覆盖:续期会轮换 refresh token,属性面板那份是用户最初粘的旧值
  // (已失效),覆盖会把有效登录态冲掉。等到会话真的失效时,401 流程会登出清空,下个开屏自然重新引导。
  if (userStore.refreshToken) return false
  try {
    userStore.setToken('', tk)
    await userStore.refresh()
    return true
  } catch (e) {
    // 令牌无效/过期:清掉,静默保持未登录(壁纸不弹错误提示),重新复制一个即可
    userStore.setToken('', '')
    localStorage.removeItem('userInfo')
    return false
  }
}

const bootstrapToken = async () => {
  const m = /(?:^|[#&])token=([^&]+)/.exec(window.location.hash || '')
  if (!m) return
  let tk
  try {
    tk = decodeURIComponent(m[1])
  } catch (e) {
    return
  }
  await exchangeToken(tk)
}

// WE 属性桥补充:WE 也会在**页面已加载之后**才把用户改过的值(令牌就是)投给当前页面。挂一份监听,
// 令牌晚到就当场换会话,不必等下个开屏;没有这个桥时,晚到的令牌到不了页面(壳页已经带着 hash 跳走了)。
// 页内 localStorage 一旦拿到会话就长期有效,所以「晚到一次」也够用。
const wePropsListener = {
  applyUserProperties: (p) => {
    const tk = p && p.token ? String(p.token.value || '').trim() : ''
    if (!tk) return
    exchangeToken(tk).then(async (ok) => {
      if (ok) await enterLoggedIn()
    })
  },
}

// 「复制壁纸令牌」已从本页移除(只保留设置页 个性化设置 → 壁纸氛围屏 那一个入口):
// 壁纸页是给桌面/副屏看的,令牌复制属于「配置」动作,留在设置页一处即可。

// ========== Wallpaper Engine 属性桥(可选) ==========
// WE 网页壁纸的壳页(wallpaper-engine/index.html)把属性面板的主题/晨暮 postMessage 进来,
// 因为桌面壁纸未必拿得到鼠标,控件点不动时靠这里换主题。普通浏览器访问完全不受影响。
// 只认形状正确的消息,且忽略自身派发的消息(e.source === window);不读任何家庭数据。
const onMessage = (e) => {
  if (e.source === window) return
  const msg = e.data && e.data.ihomyWallpaper
  if (!msg || typeof msg !== 'object') return
  if (msg.theme) themeStore.setTheme(msg.theme)
  if (msg.mode === 'auto') themeStore.setAutoMode(true)
  else if (msg.mode === 'dawn' || msg.mode === 'dusk') themeStore.setMode(msg.mode)
}

onMounted(async () => {
  window.addEventListener('message', onMessage)
  window.addEventListener('resize', onWinResize)
  // 注册 WE 属性桥(见 wePropsListener):令牌晚到时还能当场换会话
  window.wallpaperPropertyListener = wePropsListener
  document.title = 'ihomy'
  syncClock()
  clockTimer = setInterval(syncClock, 1000)
  // 先尝试用属性面板带来的令牌换会话,再决定拉照片还是拉验证码
  await bootstrapToken()
  if (userStore.isLoggedIn) {
    await enterLoggedIn()
  } else {
    loadCaptcha()
  }
})

onBeforeUnmount(() => {
  window.removeEventListener('message', onMessage)
  window.removeEventListener('resize', onWinResize)
  if (window.wallpaperPropertyListener === wePropsListener) delete window.wallpaperPropertyListener
  // 恢复主题变更落站点偏好(本页是独立产品页,只在停留期间用壁纸自己那份);
  // 万一是站内 SPA 转进来的,离开时把站点主题放回去(壁纸偏好已存好,不会被覆盖)
  setThemePersist(true)
  themeStore.setPreference(loadTheme(), { sweep: false })
  clearInterval(clockTimer)
  clearInterval(photoRefreshTimer)
  clearTimeout(uiHideTimer)
  stopSlide()
  // 若卸载时还挂着拖拽监听(极端时序),一并摘掉
  if (dragRaf) cancelAnimationFrame(dragRaf)
  window.removeEventListener('pointermove', onWidgetMove)
  window.removeEventListener('pointerup', onWidgetUp)
  window.removeEventListener('pointercancel', onWidgetUp)
})
</script>

<style scoped>
.wp {
  position: fixed;
  inset: 0;
  overflow: hidden;
  color: var(--color-text);
}

/* 兜底底色(压在所有光影层之下:SunLightLayer 的 glass-bg 是 z=2) */
.wp-base {
  position: fixed;
  inset: 0;
  z-index: 0;
  pointer-events: none;
  background: linear-gradient(160deg, var(--color-bg) 0%, var(--color-bg-2) 100%);
}

/* 天气 AI 生图底图(z=1,兜底底色之上、光影层之下);无图时 opacity 0 走主题渐变,有图 1s 淡入。
   ::after 自下而上压一层暗色渐变,保证左下时钟/天气行在浅色图片上仍可读 */
.wp-weatherbg {
  position: fixed;
  inset: 0;
  z-index: 1;
  pointer-events: none;
  background-size: cover;
  background-position: center;
  opacity: 0;
  transition: opacity 1.2s ease;
}
.wp-weatherbg.on {
  opacity: 1;
}
.wp-weatherbg::after {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(0, 0, 0, 0.16) 0%, rgba(0, 0, 0, 0) 30%, rgba(0, 0, 0, 0.02) 55%, rgba(0, 0, 0, 0.42) 100%);
}
/* 有底图时环境层文字压白(浅色图片上保持可读) */
.wp.has-bg .wp-time,
.wp.has-bg .wp-wtext,
.wp.has-bg .wp-temp {
  color: #fff;
  text-shadow: 0 2px 20px rgba(0, 0, 0, 0.4);
}
.wp.has-bg .wp-meta,
.wp.has-bg .wp-wcity {
  color: rgba(255, 255, 255, 0.85);
  text-shadow: 0 1px 12px rgba(0, 0, 0, 0.35);
}

/* ===== 常态环境层:时钟 + 天气(左下,固定不可拖) ===== */
.wp-ambient {
  position: fixed;
  inset: 0;
  z-index: 10;
  pointer-events: none;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  padding: clamp(28px, 4.5vw, 72px);
  gap: 2px;
}
.wp-time {
  font-size: clamp(52px, 8.5vw, 118px);
  font-weight: 250;
  line-height: 1;
  letter-spacing: 0.01em;
  font-variant-numeric: tabular-nums;
}
.wp-meta {
  margin-top: 6px;
  font-size: 13.5px;
  letter-spacing: 0.08em;
  color: var(--color-text-secondary);
}
.wp-weather {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-top: 14px;
}
.wp-temp {
  font-size: 26px;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
}
.wp-wtext {
  font-size: 15px;
}
.wp-wcity {
  font-size: 13px;
  color: var(--color-text-secondary);
}

/* ===== 小组件:常驻可拖拽卡(照片轮播/纪念日/待办;z=30,拖拽中 60,仍低于光影浮尘/体积光 76/78) =====
   不用 backdrop-filter:壁纸长开、光影层持续动画,磨砂会每帧重算(性能规范) */
.wp-widget {
  position: fixed;
  z-index: 30;
  cursor: grab;
  box-sizing: border-box;
  border-radius: 16px;
  background: rgba(var(--color-card-rgb), 0.82);
  border: 1px solid var(--color-border);
  box-shadow: 0 14px 40px rgba(0, 0, 0, 0.16);
  user-select: none;
  -webkit-user-drag: none;
  touch-action: none;
  transition:
    scale 0.2s var(--ease-spring),
    box-shadow 0.2s ease;
}
.wp-widget.dragging {
  cursor: grabbing;
  box-shadow: 0 22px 56px rgba(0, 0, 0, 0.26);
  scale: 1.02;
  will-change: left, top;
}
/* 拖过一次位置固化为 left/top px(内联),清掉默认定位的 right/bottom/transform */
.wp-widget.placed {
  right: auto;
  bottom: auto;
  transform: none;
}
.wpw-photos {
  left: 50%;
  top: 45%;
  transform: translate(-50%, -50%);
  background: none;
  border: none;
  box-shadow: none;
  border-radius: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
}
.wpw-anni {
  top: clamp(20px, 4vh, 48px);
  right: clamp(24px, 4vw, 64px);
  width: 264px;
  padding: 12px 16px 10px;
}
.wpw-task {
  bottom: clamp(88px, 13vh, 150px);
  right: clamp(24px, 4vw, 64px);
  width: 264px;
  padding: 12px 16px 10px;
}
/* 组件面板加进来的三个默认位:左列上/中 + 右列中部(避开左下的时钟与已占的三处)。
   只是初始位置,拖过一次即固化为 px,与屏幕尺寸无关 */
.wpw-feed {
  top: clamp(20px, 5vh, 56px);
  left: clamp(24px, 4vw, 64px);
  width: 288px;
  padding: 12px 16px 10px;
}
.wpw-plan {
  top: clamp(190px, 34vh, 360px);
  left: clamp(24px, 4vw, 64px);
  width: 288px;
  padding: 12px 16px 10px;
}
.wpw-reminder {
  top: clamp(150px, 27vh, 290px);
  right: clamp(24px, 4vw, 64px);
  width: 288px;
  padding: 12px 16px 10px;
}
/* 第二轮组件默认位:顶部中间并排两条数字带(照片堆上方)、左列计划之下、右列提醒与待办之间、底部中间。
   与上一批同一套思路——只是初始位置,拖一次即固化为 px。
   收支在中心线左侧、积分在右侧(不是上下叠:两条都压在照片堆顶上会互相挤) */
.wpw-book {
  top: clamp(20px, 3vh, 34px);
  left: 50%;
  transform: translateX(calc(-100% - 6px));
  width: 306px;
  padding: 12px 16px 10px;
}
.wpw-points {
  top: clamp(20px, 3vh, 34px);
  left: 50%;
  transform: translateX(6px);
  width: 306px;
  padding: 12px 16px 12px;
}
.wpw-kitchen {
  top: clamp(590px, 56vh, 660px);
  left: clamp(24px, 4vw, 64px);
  width: 288px;
  padding: 12px 16px 10px;
}
.wpw-health {
  top: clamp(468px, 45vh, 520px);
  right: clamp(24px, 4vw, 64px);
  width: 264px;
  padding: 12px 16px 10px;
}
/* 收支三列(收/支/结余):数字主、标签小,整数不带小数位 */
.wpw-nums {
  display: flex;
  justify-content: space-between;
  gap: 12px;
}
.wpw-num {
  min-width: 0;
}
.wpw-num-v {
  font-size: 17px;
  font-weight: 650;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.wpw-num-v.income {
  color: var(--color-brand);
}
.wpw-num-v.expense {
  color: var(--color-accent);
}
.wpw-num-k {
  margin-top: 2px;
  font-size: 10.5px;
  letter-spacing: 0.12em;
  color: var(--color-text-secondary);
}
/* 积分:一个大数字 + 连续天数 */
.wpw-points-row {
  display: flex;
  align-items: baseline;
  gap: 10px;
}
.wpw-big {
  font-size: 30px;
  font-weight: 600;
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
}
.wpw-points-sub {
  font-size: 11.5px;
  color: var(--color-text-secondary);
}
/* 签到按钮:小纸签,不抢大数字的视觉;拖拽从整卡起手,这里单独吞掉 pointerdown */
.wpw-checkin {
  padding: 2px 10px;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--color-brand);
  font-size: 11px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
  cursor: pointer;
  transition:
    background 0.2s ease,
    transform 0.15s ease;
}
.wpw-checkin:hover {
  background: rgba(var(--color-brand-rgb), 0.2);
}
.wpw-checkin:active {
  transform: translateY(1px);
}
.wpw-checkin:disabled {
  opacity: 0.6;
  cursor: default;
}
/* 健康两行:数字右对齐 */
.wpw-v {
  flex-shrink: 0;
  font-size: 13px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.wpw-title {
  font-size: 11.5px;
  font-weight: 650;
  letter-spacing: 0.14em;
  color: var(--color-text-secondary);
  margin-bottom: 4px;
}
.wpw-body {
  display: flex;
  flex-direction: column;
}
.wpw-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  padding: 7px 0;
}
.wpw-row + .wpw-row {
  border-top: 1px solid var(--color-border);
}
.wpw-info {
  min-width: 0;
}
.wpw-name {
  font-size: 13.5px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wpw-sub {
  font-size: 11px;
  color: var(--color-text-secondary);
  margin-top: 2px;
  font-variant-numeric: tabular-nums;
}
.wpw-days {
  flex-shrink: 0;
  font-size: 17px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
.wpw-days-unit {
  font-size: 11px;
  font-weight: 500;
  margin-left: 2px;
  color: var(--color-text-secondary);
}
.wpw-days.today {
  color: var(--color-accent);
  font-size: 13px;
  font-weight: 700;
}
.wpw-task-name {
  flex: 1;
}
.wpw-reward {
  flex-shrink: 0;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--color-brand);
  font-variant-numeric: tabular-nums;
}

/* 照片轮播:一次一张(左右键 / 圆点 / 6s 自动);舞台只负责尺寸,暖居主题再把舞台当册页 */
.wp-stage {
  position: relative;
  /* 桌面 WebKit 的数字字宽随字体变化。矮屏按高度收窄，避免照片压到时钟末位。 */
  width: min(46vw, 60vh, 640px);
  aspect-ratio: 4 / 3;
  border-radius: 14px;
  overflow: hidden;
  background: var(--color-line);
  box-shadow: 0 18px 46px rgba(0, 0, 0, 0.24);
}
.wp-viewport {
  position: relative;
  width: 100%;
  height: 100%;
  overflow: hidden;
}
.wp-photo {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
/* 切换动画:旧图淡出、新图从行进方向轻推入(只动 transform/opacity) */
.wps-next-enter-active,
.wps-next-leave-active,
.wps-prev-enter-active,
.wps-prev-leave-active {
  transition:
    transform 0.55s cubic-bezier(0.22, 1, 0.36, 1),
    opacity 0.4s ease;
}
.wps-next-enter-from {
  transform: translateX(9%);
  opacity: 0;
}
.wps-next-leave-to {
  transform: translateX(-9%);
  opacity: 0;
}
.wps-prev-enter-from {
  transform: translateX(-9%);
  opacity: 0;
}
.wps-prev-leave-to {
  transform: translateX(9%);
  opacity: 0;
}
.wp-nav {
  position: absolute;
  top: 50%;
  transform: translateY(-50%);
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  padding: 0;
  border: none;
  border-radius: 50%;
  cursor: pointer;
  color: #fff;
  background: rgba(0, 0, 0, 0.35);
  opacity: 0.6;
  transition:
    background 0.2s ease,
    opacity 0.2s ease,
    transform 0.2s ease;
}
.wp-nav:hover {
  opacity: 1;
  background: rgba(0, 0, 0, 0.58);
  transform: translateY(-50%) scale(1.06);
}
.wp-nav.prev {
  left: 10px;
}
.wp-nav.next {
  right: 10px;
}
.wp-nav svg {
  width: 16px;
  height: 16px;
  fill: none;
  stroke: currentColor;
  stroke-width: 2.4;
  stroke-linecap: round;
  stroke-linejoin: round;
}
.wp-dots {
  position: absolute;
  left: 50%;
  bottom: 12px;
  transform: translateX(-50%);
  z-index: 2;
  display: flex;
  gap: 6px;
  max-width: calc(100% - 32px);
  flex-wrap: wrap;
  justify-content: center;
}
.wp-dot {
  width: 7px;
  height: 7px;
  padding: 0;
  border: none;
  border-radius: 50%;
  cursor: pointer;
  background: rgba(255, 255, 255, 0.5);
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.35);
  transition:
    background 0.2s ease,
    transform 0.2s ease;
}
.wp-dot.on {
  background: #fff;
  transform: scale(1.25);
}
.wp-count {
  position: absolute;
  right: 12px;
  bottom: 10px;
  z-index: 2;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  color: #fff;
  background: rgba(0, 0, 0, 0.38);
}
/* 屏幕不够高时相册收一档:顶部两条数字带与左下时钟都要留位置(1080p 及以上不受影响)。
   右列的健康卡与左侧的菜谱卡也跟着收:矮屏里它们各自的原位会压住右下默认开着的待办、压住钟面 */
@media (max-height: 840px) {
  .wp-stage {
    width: min(34vw, 460px);
  }
  .wpw-health {
    top: clamp(398px, 56vh, 470px);
  }
  .wpw-kitchen {
    left: clamp(340px, 30vw, 440px);
  }
}
.wp-cap {
  margin-top: 20px;
  padding: 7px 18px;
  border-radius: 999px;
  max-width: 46vw;
  font-size: 13px;
  color: #fff;
  background: rgba(0, 0, 0, 0.38);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ===== 角落控件:移动浮现、静止隐去(右下,避让左下时钟) ===== */
.wp-ui {
  position: fixed;
  right: clamp(24px, 4vw, 64px);
  bottom: clamp(24px, 4vw, 64px);
  z-index: 40;
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  justify-content: flex-end;
  opacity: 0;
  transform: translateY(6px);
  pointer-events: none;
  transition:
    opacity 0.5s ease,
    transform 0.5s ease;
}
.wp-ui.visible {
  opacity: 1;
  transform: none;
  pointer-events: auto;
}
/* 窄屏(手机/竖屏副屏):右下角控件会换行并压住左下角的日期/天气行,改挂右上角。
   注意 `.wp-widgets` 的覆写要写在它自己的基础规则之后(同特异性看源序),故放在文件此处下方 */
@media (max-width: 768px) {
  .wp-ui {
    top: clamp(18px, 4vw, 28px);
    bottom: auto;
  }
}
.wp-seg {
  display: flex;
  gap: 2px;
  padding: 3px;
  border-radius: 12px;
  background: rgba(var(--color-card-rgb), 0.74);
  border: 1px solid var(--color-border);
}
.wp-segbtn {
  all: unset;
  cursor: pointer;
  padding: 6px 12px;
  border-radius: 9px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--color-text-secondary);
  transition:
    background 0.2s ease,
    color 0.2s ease;
  white-space: nowrap;
}
.wp-segbtn:hover {
  color: var(--color-text);
}
.wp-segbtn.on {
  background: var(--color-brand);
  color: var(--color-brand-text);
}

/* 组件面板:浮在控件行上方、右对齐,宽度随内容收窄(不再跟着按钮行拉满整行);
   脱离文档流以免撑开 .wp-ui 的换行布局;窄屏改排到下方(见紧随其后的 media) */
.wp-widgets {
  position: absolute;
  right: 0;
  bottom: calc(100% + 10px);
  width: max-content;
  min-width: 140px;
  /* 组件多了以后面板会比屏幕还高:限高 + 内部滚动(壁纸页不引 EP,这里用原生滚动) */
  max-height: min(62vh, 460px);
  overflow-y: auto;
  box-sizing: border-box;
  padding: 8px;
  border-radius: 12px;
  background: rgba(var(--color-card-rgb), 0.86);
  border: 1px solid var(--color-border);
  box-shadow: 0 14px 40px rgba(0, 0, 0, 0.18);
}
.wp-widgets-cap {
  font-size: 11px;
  font-weight: 650;
  letter-spacing: 0.14em;
  color: var(--color-text-secondary);
  padding: 2px 6px 6px;
}
.wp-widgets-row {
  all: unset;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 8px;
  border-radius: 8px;
  font-size: 12.5px;
  color: var(--color-text-secondary);
  transition:
    background 0.2s ease,
    color 0.2s ease;
}
.wp-widgets-row:hover {
  background: var(--color-card-2);
  color: var(--color-text);
}
.wp-widgets-row.on {
  color: var(--color-text);
}
.wp-widgets-mark {
  width: 14px;
  text-align: center;
  font-weight: 700;
}
.wp-widgets-row.on .wp-widgets-mark {
  color: var(--leaf-ink);
}
/* 窄屏控件挂右上角,面板改排到控件行下方(往上排会顶出屏幕) */
@media (max-width: 768px) {
  .wp-widgets {
    top: calc(100% + 10px);
    bottom: auto;
  }
}

/* ===== 登录卡(z=90,压在体积光 78 之上保证表单清晰;灯光层 pointer-events:none 不挡输入) =====
   遮罩本身 pointer-events:none、只让卡片吃点击 —— 否则未登录时全屏遮罩会把右下角主题切换按钮一起挡住 */
.wp-login {
  position: fixed;
  inset: 0;
  z-index: 90;
  pointer-events: none;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: rgba(0, 0, 0, 0.3);
}
.wp-login-card {
  width: min(360px, 92vw);
  padding: 30px 26px 24px;
  border-radius: 16px;
  display: flex;
  flex-direction: column;
  gap: 12px;
  pointer-events: auto;
  background: var(--color-card);
  border: 1px solid var(--color-border);
  box-shadow: var(--shadow-hover);
}
.wp-login-title {
  font-size: 22px;
  font-weight: 600;
  letter-spacing: 0.04em;
}
.wp-login-sub {
  font-size: 12.5px;
  color: var(--color-text-secondary);
  margin-bottom: 4px;
}
.wp-input {
  width: 100%;
  box-sizing: border-box;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid var(--color-border);
  background: var(--color-card-2);
  color: var(--color-text);
  font-size: 14px;
  font-family: inherit;
  outline: none;
}
.wp-input:focus {
  border-color: var(--leaf-accent);
}
.wp-captcha {
  display: flex;
  gap: 10px;
  align-items: center;
}
.wp-captcha-img {
  height: 40px;
  width: 108px;
  flex-shrink: 0;
  border-radius: 8px;
  cursor: pointer;
  object-fit: cover;
  border: 1px solid var(--color-border);
}
.wp-login-err {
  font-size: 12.5px;
  color: var(--color-accent);
}
.wp-login-btn {
  all: unset;
  cursor: pointer;
  text-align: center;
  padding: 11px 16px;
  border-radius: 12px;
  font-size: 14px;
  font-weight: 600;
  background: var(--color-brand);
  color: var(--color-brand-text);
  transition: background 0.2s ease;
}
.wp-login-btn:hover {
  background: var(--color-brand-hover);
}
.wp-login-btn[disabled] {
  opacity: 0.6;
  cursor: default;
}

/* ===== 暖居主题装帧(旧画册水粉材质;光尘/窗边保持上面的通用样式) =====
   与暖居首页同口径:纸纹大底 + 水粉卡纸小组件 + 亚麻书布控件 + 相纸张贴。
   暖居永久禁玻璃(main.css 已全局关掉 backdrop-filter),这里也不写毛玻璃。 */
html.theme-warm .wp-base {
  background-image: var(--home-paper-ground);
  background-size: auto, var(--home-grain-size);
}
/* 纸面深度:右上窗光 + 左下一点暖影,避免整屏平涂 */
html.theme-warm .wp-base::after {
  content: '';
  position: absolute;
  inset: 0;
  background:
    radial-gradient(ellipse at 72% 16%, rgba(255, 238, 200, 0.3), transparent 62%),
    radial-gradient(ellipse at 14% 92%, rgba(90, 64, 42, 0.16), transparent 70%);
}

/* 小组件 = 整张水粉卡纸(与首页网格卡同一张边纹;照片堆自带相纸框,不铺卡纸) */
html.theme-warm .wp-widget:not(.wpw-photos) {
  isolation: isolate;
  background: transparent;
  border-color: transparent;
  border-radius: 5px;
  box-shadow: none;
  padding: 16px 18px 14px;
}
html.theme-warm .wp-widget:not(.wpw-photos)::before {
  content: '';
  position: absolute;
  inset: 0;
  z-index: -1;
  pointer-events: none;
  border-image: var(--card-art, url('@/assets/materials/painted-card.webp?no-inline'))
    var(--card-cut, 48 124 72 48 fill / 12px 30px 18px 12px) stretch;
  filter: var(--painted-card-tone, saturate(0.78));
}
html.theme-warm .wp-widget.dragging {
  box-shadow: none;
}
/* 按内容丰富度分纸:列表类用压过的叠层纸,条目类用带压痕的纤维纸(与首页分配一致) */
html.theme-warm .wpw-feed,
html.theme-warm .wpw-plan,
html.theme-warm .wpw-kitchen {
  --card-art: url('@/assets/materials/painted-card-pressed.webp?no-inline');
  --card-cut: 106 54 46 132 fill / 24px 12px 12px 31px;
}
html.theme-warm .wpw-anni,
html.theme-warm .wpw-task,
html.theme-warm .wpw-reminder,
html.theme-warm .wpw-book,
html.theme-warm .wpw-points,
html.theme-warm .wpw-health {
  --card-art: url('@/assets/materials/painted-card-laid.webp?no-inline');
  --card-cut: 38 38 60 59 fill / 10px 10px 15px 15px;
}
/* 卡面标题:色相锚点竖条取该卡的 --chip(--blob-N),与首页卡标题同款 */
html.theme-warm .wpw-anni,
html.theme-warm .wpw-reminder {
  --chip: var(--blob-1);
}
html.theme-warm .wpw-task,
html.theme-warm .wpw-plan {
  --chip: var(--blob-5);
}
html.theme-warm .wpw-feed {
  --chip: var(--blob-3);
}
html.theme-warm .wpw-book {
  --chip: var(--blob-4);
}
html.theme-warm .wpw-points {
  --chip: var(--blob-2);
}
html.theme-warm .wpw-kitchen {
  --chip: var(--blob-3);
}
html.theme-warm .wpw-health {
  --chip: var(--blob-1);
}
html.theme-warm .wpw-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
  font-size: 12.5px;
  letter-spacing: 0.02em;
  color: var(--color-text);
}
html.theme-warm .wpw-title::before {
  content: '';
  flex-shrink: 0;
  width: 3px;
  height: 11px;
  border-radius: 2px;
  background: rgba(var(--chip, var(--color-brand-rgb)), 0.9);
}
html.theme-warm .wpw-row + .wpw-row {
  border-top-color: var(--color-line);
}

/* 照片轮播 = 摊开的一页家庭相册:纸面册页 + 书布书脊,印片用相角贴住,说明写在册页下缘 */
html.theme-warm .wp-stage {
  padding: 16px 16px 13px 24px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background-color: var(--color-card-2);
  background-image: linear-gradient(rgba(var(--color-card-rgb), 0.55), rgba(var(--color-card-rgb), 0.55)), var(--home-grain);
  background-size: auto, var(--home-grain-size);
  box-shadow:
    0 22px 48px rgba(74, 53, 32, 0.26),
    0 2px 6px rgba(74, 53, 32, 0.14);
}
/* 书脊:亚麻书布压条,与角落分段器同一块布 */
html.theme-warm .wp-stage::before {
  content: '';
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 11px;
  z-index: 3;
  pointer-events: none;
  background-color: var(--color-card-2);
  background-image: var(--album-cloth-texture);
  background-blend-mode: soft-light;
  background-size: 128px 128px;
  box-shadow: var(--shadow-inset);
}
html.theme-warm .wpw-photos.dragging .wp-stage {
  box-shadow: 0 26px 60px rgba(74, 53, 32, 0.34);
}
/* 照片 = 相册里的印片:暖白卡纸承托,四角用相角压住 */
html.theme-warm .wp-viewport {
  border-radius: 3px;
  background: var(--color-card);
  box-shadow:
    0 14px 30px rgba(74, 53, 32, 0.26),
    0 1px 3px rgba(74, 53, 32, 0.18);
}
html.theme-warm .wp-photo {
  border-radius: 1px;
}
/* 相角:四枚三角压在照片四角(渐变画,不加 DOM) */
html.theme-warm .wp-viewport::before {
  content: '';
  position: absolute;
  inset: 0;
  z-index: 2;
  pointer-events: none;
  background-image:
    linear-gradient(to bottom right, rgba(138, 106, 78, 0.55) 0 50%, transparent 50%),
    linear-gradient(to bottom left, rgba(138, 106, 78, 0.55) 0 50%, transparent 50%),
    linear-gradient(to top right, rgba(138, 106, 78, 0.55) 0 50%, transparent 50%),
    linear-gradient(to top left, rgba(138, 106, 78, 0.55) 0 50%, transparent 50%);
  background-size: 16px 16px;
  background-position:
    left top,
    right top,
    left bottom,
    right bottom;
  background-repeat: no-repeat;
}
/* 说明 = 写在册页下缘的一行小字(细线压头,不做纸签) */
html.theme-warm .wp-cap {
  margin-top: 10px;
  padding: 0;
  max-width: 100%;
  border: none;
  border-radius: 0;
  background: none;
  box-shadow: none;
  transform: none;
  color: var(--color-text-secondary);
  font-size: 12.5px;
  letter-spacing: 0.08em;
  text-align: center;
}
html.theme-warm .wp-cap::before {
  content: '';
  display: block;
  width: 20px;
  height: 1px;
  margin: 0 auto 6px;
  background: var(--color-line);
}

/* 角落控件:分段器换成亚麻书布,组件面板是压在书布上的纸签 */
html.theme-warm .wp-seg {
  background-color: var(--color-card-2);
  background-image: var(--album-cloth-texture);
  background-blend-mode: soft-light;
  background-size: 128px 128px;
  border-color: var(--color-border);
  box-shadow: var(--shadow-inset);
}
html.theme-warm .wp-segbtn.on {
  background: var(--color-brand);
  color: var(--color-brand-text);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.28),
    0 1px 2px rgba(58, 46, 34, 0.22);
}
html.theme-warm .wp-widgets {
  background-color: var(--color-card);
  background-image: linear-gradient(rgba(var(--color-card-rgb), 0.9), rgba(var(--color-card-rgb), 0.9)), var(--home-grain);
  background-size: auto, var(--home-grain-size);
  border-color: var(--color-border);
  border-radius: 8px;
  box-shadow: var(--shadow-hover);
}

/* 登录卡:麦色衬纸卡片 + 羊皮输入框(暖居内不做玻璃) */
html.theme-warm .wp-login {
  background: var(--overlay-scrim);
}
html.theme-warm .wp-login-card {
  background-color: var(--color-card);
  background-image: linear-gradient(rgba(var(--color-card-rgb), 0.94), rgba(var(--color-card-rgb), 0.94)), var(--home-grain);
  background-size: auto, var(--home-grain-size);
  border-color: var(--color-border);
  border-radius: 18px;
  box-shadow:
    var(--shadow-hover),
    inset 0 1px 0 rgba(255, 255, 255, 0.5);
}
html.theme-warm .wp-login-btn {
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.28),
    0 2px 6px rgba(58, 46, 34, 0.24);
}
/* 竖屏先给顶部切换器和底部时间留出空间，三张默认卡片分列在剩余区域内。
   只改变尚未拖动的默认落点；已保存的坐标仍由 widgetStyle 和 onWinResize 约束。 */
@media (max-width: 768px) and (orientation: portrait) {
  .wp {
    --wp-top: max(76px, calc(env(safe-area-inset-top) + 56px));
    --wp-bottom: max(170px, calc(env(safe-area-inset-bottom) + 150px));
    --wp-space: calc(100dvh - var(--wp-top) - var(--wp-bottom));
    --wp-photo: clamp(120px, min(56vw, calc(var(--wp-space) * 0.43)), 368px);
    --wp-card-height: max(84px, calc((var(--wp-space) - var(--wp-photo) * 0.75 - 58px) / 2));
  }
  .wp-ambient {
    padding: 20px 20px max(20px, env(safe-area-inset-bottom));
  }
  .wp-meta,
  .wp-wcity {
    overflow: hidden;
    white-space: nowrap;
    text-overflow: ellipsis;
  }
  .wp-ui {
    top: max(14px, env(safe-area-inset-top));
    left: 12px;
    right: 12px;
    gap: 6px;
  }
  .wp-segbtn {
    padding-inline: clamp(6px, 1.8vw, 11px);
  }
  .wpw-photos:not(.placed) {
    top: calc(var(--wp-top) + var(--wp-space) * 0.5);
  }
  .wp-stage {
    width: var(--wp-photo);
    box-sizing: border-box;
  }
  .wpw-photos .wp-cap {
    max-width: var(--wp-photo);
    margin-top: 8px;
  }
  .wpw-anni:not(.placed),
  .wpw-task:not(.placed) {
    right: 16px;
  }
  .wpw-anni:not(.placed) {
    top: var(--wp-top);
  }
  .wpw-task:not(.placed) {
    bottom: var(--wp-bottom);
  }
  .wpw-anni,
  .wpw-task {
    width: min(264px, calc(100vw - 32px));
    display: flex;
    flex-direction: column;
    max-height: var(--wp-card-height);
  }
  .wpw-anni .wpw-body,
  .wpw-task .wpw-body {
    min-height: 0;
    overflow-y: auto;
    overscroll-behavior: contain;
    touch-action: pan-y;
  }
  .wpw-row {
    flex-shrink: 0;
  }
  .wp-widgets {
    max-height: calc(100dvh - 128px);
  }
}
@media (orientation: portrait) and (max-width: 768px) and (max-height: 710px) {
  .wp {
    --wp-top: max(72px, calc(env(safe-area-inset-top) + 48px));
    --wp-bottom: max(142px, calc(env(safe-area-inset-bottom) + 126px));
  }
  .wp-time {
    font-size: 44px;
  }
  .wp-weather {
    margin-top: 6px;
  }
  .wp-ambient {
    padding-bottom: max(14px, env(safe-area-inset-bottom));
  }
  .wp .wp-widget.wpw-anni,
  .wp .wp-widget.wpw-task {
    padding-block: 8px;
  }
  .wpw-row {
    padding-block: 4px;
  }
}
</style>
