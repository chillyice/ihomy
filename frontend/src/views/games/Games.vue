<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('games.title') }]" />

    <PageToolbar>
      <div class="tb-left">
        <span class="section-label">{{ $t('games.title') }}</span>
        <el-select
          v-if="seriesOptions.length"
          v-model="activeSeries"
          size="small"
          clearable
          class="game-series-filter"
          :placeholder="$t('games.allSeries')"
        >
          <el-option v-if="unsortedCount" :label="$t('games.unsortedSeries')" :value="UNSERIES" />
          <el-option v-for="s in seriesOptions" :key="s" :label="s" :value="s" />
        </el-select>
      </div>
      <div class="tb-right">
        <el-button class="room-toolbar-btn" size="small" round :loading="roomOpening" @click="openRoom">
          <el-icon><Promotion /></el-icon>
          {{ $t('games.room.together') }}
        </el-button>
        <el-button v-if="unsortedCount" size="small" round :loading="autoSeriesLoading" @click="autoClassify">
          <el-icon><MagicStick /></el-icon>
          {{ $t('games.autoSeries') }}
        </el-button>
        <el-button size="small" round @click="wishOpen = true">{{ $t('wish.gameWish') }}</el-button>
        <el-button size="small" round @click="exportSaves">
          <el-icon><Download /></el-icon>
          {{ $t('games.saves.export') }}
        </el-button>
        <el-button size="small" round @click="pickSaveFile">
          <el-icon><Upload /></el-icon>
          {{ $t('games.saves.import') }}
        </el-button>
        <el-button type="primary" size="small" round @click="openImport">
          <el-icon><Plus /></el-icon>
          {{ $t('games.import') }}
        </el-button>
        <!-- 存档文件选择器:浏览器不允许脚本直接开文件对话框,只能点隐藏 input -->
        <input ref="saveFileInput" type="file" accept="application/json,.json" class="game-save-input" @change="onSaveFilePicked" />
      </div>
    </PageToolbar>

    <!-- 进行中的「一起玩」房间:点一下直接进大厅,不用翻邀请卡 -->
    <div v-if="activeRooms.length" class="room-strip">
      <button
        v-for="r in activeRooms"
        :key="r.id"
        type="button"
        class="room-chip"
        :class="String(r.status).toLowerCase()"
        @click="$router.push(`/games/room/${r.id}`)"
      >
        <span class="room-chip-name">{{ r.gameName }}</span>
        <span class="room-chip-meta">{{ roomChipMeta(r) }}</span>
        <el-icon><ArrowRight /></el-icon>
      </button>
    </div>

    <!-- 分类总览:先挑分类,点进去才看这一类里的游戏(只列当前有游戏的分类) -->
    <div v-if="!activeCategory" v-loading="loading" class="game-cat-grid">
      <button
        v-for="c in categoryTiles"
        :key="c.value"
        type="button"
        class="game-cat-card card paper-surface"
        :data-category="c.value"
        @click="activeCategory = c.value"
      >
        <span v-if="theme.theme === 'warm'" class="game-cat-art" aria-hidden="true">
          <GameIcon v-for="key in c.previewKeys" :key="key" :code="key" :size="44" />
          <el-icon v-if="!c.previewKeys.length" :size="32"><Collection /></el-icon>
        </span>
        <span class="game-cat-name">{{ c.label }}</span>
        <span class="game-cat-meta">{{ $t('games.categoryGamesCount', { n: c.count }) }}</span>
        <span class="game-cat-samples">{{ c.samples.join(' / ') }}</span>
      </button>
      <div v-if="!loading && !categoryTiles.length" class="tool-empty">{{ $t('games.empty') }}</div>
    </div>

    <!-- 进了分类:一行返回 + 当前分类 -->
    <div v-else class="game-cat-head">
      <el-button text size="small" class="game-cat-back" @click="activeCategory = ''">
        <el-icon><ArrowLeft /></el-icon>
        {{ $t('games.allCategories') }}
      </el-button>
      <span class="game-cat-current">{{ categoryText(activeCategory) }}</span>
      <span class="game-cat-meta">{{ $t('games.categoryGamesCount', { n: visibleTotal }) }}</span>
    </div>

    <div v-if="activeCategory" v-loading="loading" class="tool-grid">
      <!-- 固定入口(小院/连连看/数独/2048)同样参与分类筛选 -->
      <div v-a11y-click v-for="b in visibleBuiltins" :key="b.key" class="tool-card card paper-surface" @click="$router.push(b.path)">
        <GameIcon :code="b.key" class="builtin-icon" />
        <div class="tool-name">{{ $t(b.titleKey) }}</div>
        <div class="tool-desc">{{ $t(b.descKey) }}</div>
        <div class="tool-meta">
          <div class="tool-meta-left">
            <div class="tool-type-tag cat-tag">{{ categoryText(b.category) }}</div>
          </div>
        </div>
      </div>

      <!-- 导入的小游戏(LINK 为外部网页游戏,点卡片进站内 /games/web/{id} 用 iframe 打开) -->
      <div v-a11y-click v-for="g in visibleGames" :key="g.id" class="tool-card card paper-surface" @click="play(g)">
        <div class="tool-icon">
          <el-icon :size="30">
            <Link v-if="g.type === 'LINK'" />
            <Monitor v-else-if="g.type === DESKTOP_TYPE" />
            <VideoPlay v-else />
          </el-icon>
        </div>
        <div class="tool-name">{{ g.name }}</div>
        <div class="tool-desc">{{ g.description || $t('games.noDesc') }}</div>
        <div class="tool-meta">
          <div class="tool-meta-left">
            <div class="tool-type-tag cat-tag">{{ categoryText(g.category) }}</div>
            <div v-if="g.series" class="tool-type-tag series-tag" :title="$t('games.seriesLabel')">
              <el-icon><Collection /></el-icon>{{ g.series }}
            </div>
            <div class="tool-type-tag">{{ typeText(g) }}</div>
            <div v-if="g.visibility && g.visibility !== 'FAMILY'" class="tool-type-tag vis-tag">{{ visibilityLabel(t, g.visibility) }}</div>
          </div>
          <el-dropdown trigger="click" @command="(cmd) => onGameAction(cmd, g)">
            <span class="game-more" @click.stop
              ><el-icon><MoreFilled /></el-icon
            ></span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="edit">{{ $t('games.edit') }}</el-dropdown-item>
                <el-dropdown-item v-if="g.type === 'LINK' && canVault" command="vault">{{ $t('games.vaultEntry') }}</el-dropdown-item>
                <el-dropdown-item command="delete" divided>{{ $t('games.delete') }}</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>

      <div v-if="!loading && visibleTotal === 0" class="tool-empty">{{ $t('games.emptyFiltered') }}</div>
    </div>

    <!-- 导入对话框(游戏文件 / 网页游戏两种方式) -->
    <el-dialog v-model="importVisible" append-to-body :title="$t('games.import')" width="440px" destroy-on-close>
      <el-radio-group v-model="importMode" size="small" class="import-mode">
        <el-radio-button value="file">{{ $t('games.importModeFile') }}</el-radio-button>
        <el-radio-button value="desktop">{{ $t('games.importModeDesktop') }}</el-radio-button>
        <el-radio-button value="link">{{ $t('games.importModeLink') }}</el-radio-button>
      </el-radio-group>
      <el-form label-position="top">
        <el-form-item v-if="importMode !== 'link'" :label="importMode === 'desktop' ? $t('games.desktopFile') : $t('games.file')">
          <input
            ref="fileInput"
            type="file"
            :accept="importMode === 'desktop' ? desktopFileAccept : importFileAccept"
            class="game-file-input"
            @change="onFilePicked"
          />
        </el-form-item>
        <el-form-item v-else :label="$t('games.url')">
          <el-input v-model="importForm.url" maxlength="500" :placeholder="$t('games.urlPlaceholder')" clearable />
        </el-form-item>
        <el-form-item :label="$t('games.name')">
          <el-input v-model="importForm.name" maxlength="100" :placeholder="$t('games.namePlaceholder')" />
        </el-form-item>
        <el-form-item :label="$t('games.categoryLabel')">
          <el-select v-model="importForm.category" style="width: 100%">
            <el-option v-for="c in GAME_CATEGORIES" :key="c" :label="categoryText(c)" :value="c" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('games.seriesLabel')">
          <el-select
            v-model="importForm.series"
            filterable
            allow-create
            clearable
            default-first-option
            style="width: 100%"
            :placeholder="$t('games.seriesPlaceholder')"
          >
            <el-option v-for="s in seriesOptions" :key="s" :label="s" :value="s" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('games.desc')">
          <el-input v-model="importForm.description" type="textarea" :rows="2" maxlength="500" :placeholder="$t('games.descPlaceholder')" />
        </el-form-item>
        <el-form-item :label="$t('visibility.label')">
          <VisibilityPicker v-model="importForm.visibility" :options="visibilityOptions" />
        </el-form-item>
        <div v-if="needsAudience(importForm.visibility)" class="editor-audience">
          <AudiencePicker v-if="importAudience.canShare" v-model="importAudience.selected" :families="importAudience.families" />
        </div>
      </el-form>
      <template #footer>
        <el-button size="small" @click="importVisible = false">{{ $t('games.cancel') }}</el-button>
        <el-button type="primary" size="small" :loading="importing" @click="submitImport">{{ $t('games.confirm') }}</el-button>
      </template>
    </el-dialog>

    <!-- 编辑对话框 -->
    <el-dialog v-model="editVisible" append-to-body :title="$t('games.edit')" width="440px" destroy-on-close>
      <el-form label-position="top">
        <el-form-item v-if="editGameType === 'LINK'" :label="$t('games.url')">
          <el-input v-model="editForm.linkUrl" maxlength="500" :placeholder="$t('games.urlPlaceholder')" clearable />
        </el-form-item>
        <el-form-item :label="$t('games.name')">
          <el-input v-model="editForm.name" maxlength="100" />
        </el-form-item>
        <el-form-item :label="$t('games.categoryLabel')">
          <el-select v-model="editForm.category" style="width: 100%">
            <el-option v-for="c in GAME_CATEGORIES" :key="c" :label="categoryText(c)" :value="c" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('games.seriesLabel')">
          <el-select
            v-model="editForm.series"
            filterable
            allow-create
            clearable
            default-first-option
            style="width: 100%"
            :placeholder="$t('games.seriesPlaceholder')"
          >
            <el-option v-for="s in seriesOptions" :key="s" :label="s" :value="s" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('games.desc')">
          <el-input v-model="editForm.description" type="textarea" :rows="2" maxlength="500" :placeholder="$t('games.descPlaceholder')" />
        </el-form-item>
        <el-form-item :label="$t('visibility.label')">
          <VisibilityPicker v-model="editForm.visibility" :options="visibilityOptions" />
        </el-form-item>
        <div v-if="needsAudience(editForm.visibility)" class="editor-audience">
          <AudiencePicker v-if="editAudience.canShare" v-model="editAudience.selected" :families="editAudience.families" />
        </div>
      </el-form>
      <template #footer>
        <el-button size="small" @click="editVisible = false">{{ $t('games.cancel') }}</el-button>
        <el-button type="primary" size="small" :loading="saving" @click="submitEdit">{{ $t('games.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 许愿想加的游戏:只有「想加什么游戏」这一个语义,不带来源记录ID -->
    <AddToWishDialog v-model="wishOpen" :source="wishSource" :title-placeholder="$t('wish.gameTitlePlaceholder')" />

    <!-- 加载骨架:建房请求进行中 -->
    <div v-if="roomOpening" v-loading="roomOpening" class="room-opening"></div>
  </div>
</template>

<script setup>
import { computed, ref, reactive, watch, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Plus,
  VideoPlay,
  ArrowRight,
  ArrowLeft,
  MoreFilled,
  Link,
  Monitor,
  MagicStick,
  Collection,
  Promotion,
  Download,
  Upload,
} from '@element-plus/icons-vue'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import GameIcon from '@/components/games/GameIcon.vue'
import AddToWishDialog from '@/components/wish/AddToWishDialog.vue'
import VisibilityPicker from '@/components/common/VisibilityPicker.vue'
import AudiencePicker from '@/components/common/AudiencePicker.vue'
import { audienceApi, gameApi, roomApi } from '@/api'
import { dictText } from '@/utils/dict'
import { visibilityOptions as buildVisibilityOptions, visibilityLabel, needsAudience } from '@/utils/visibility'
import { useAudience } from '@/composables/useAudience'
import { useUserStore } from '@/stores/user'
import { useThemeStore } from '@/stores/theme'
import { GAME_CATEGORIES, countGameCategories, inGameCategory, normalizeGameCategory } from '@/utils/games/gameCategory'
import { importAccept, typeForFile, typeLabel } from '@/utils/games/emulatorSystems'
import { DESKTOP_TYPE, desktopAccept, isDesktopPackage, isDesktopType } from '@/utils/games/desktopGames'
import { GAME_ENTRIES, gameFeatureId } from '@/utils/games/gameEntries'
import { isFeatureVisibleNow } from '@/composables/useFeatureGates'
import { UNSERIES, inGameSeries, normalizeGameSeries, seriesOptionsOf } from '@/utils/games/gameSeries'
import { lastRoomGame, rememberRoomGame } from '@/utils/gameRoom'
import { downloadBlob } from '@/utils/download'
import { getWebVersion } from '@/utils/platform'
import { applySaveFile, buildSaveFile, parseSaveFile, saveFileName, saveStorage } from '@/utils/games/saveFile'

const router = useRouter()
const { t } = useI18n()
const userStore = useUserStore()
const theme = useThemeStore()

/** 导入文件选择器接受的格式:.swf + 全部模拟器 ROM(与后端 GameSystem 同口径) */
const importFileAccept = importAccept()

/** 桌面游戏安装包选择器接受的格式:.exe/.msi/.zip/.7z/.rar(显式类型,后端再校验) */
const desktopFileAccept = desktopAccept()

/** 保险箱写权限(新增条目要 vault:manage);没有权限就不显示「存入保险箱」,避免点了白跑 */
const canVault = computed(() => userStore.isOwner || userStore.hasPerm('vault:manage'))

const games = ref([])
const saveFileInput = ref(null)
const loading = ref(false)
// 从小游戏返回时恢复上次所在的分类:进分类时记住,回本页直接落在对应分类列表
const CAT_REMEMBER_KEY = 'ihomy:games:cat:v1'
const rememberedCat = (() => {
  try {
    const v = sessionStorage.getItem(CAT_REMEMBER_KEY)
    return GAME_CATEGORIES.includes(v) ? v : ''
  } catch {
    // Storage may be disabled.
  }
  return ''
})()
const activeCategory = ref(rememberedCat)
watch(activeCategory, (v) => {
  try {
    if (v) sessionStorage.setItem(CAT_REMEMBER_KEY, v)
    else sessionStorage.removeItem(CAT_REMEMBER_KEY)
  } catch {
    // Storage may be disabled.
  }
})
const activeSeries = ref('')
const autoSeriesLoading = ref(false)

// 固定入口与站内开源小游戏清单在 utils/games/gameEntries.js(功能开关与本页共用)。
// 这里只按当前账号的功能开关过滤:父级「游戏」或单个小游戏被关掉,卡片一并消失。
const builtinGames = computed(() => GAME_ENTRIES.filter((g) => isFeatureVisibleNow(gameFeatureId(g.key))))

const categoryText = (category) => dictText(t, 'game_category', normalizeGameCategory(category))

const seriesOptions = computed(() => seriesOptionsOf(games.value))
const unsortedCount = computed(() => games.value.filter((g) => !normalizeGameSeries(g.series)).length)

/** 分类计数跟随当前系列筛选(系列为空时含固定入口),避免出现「计数有、点进去空白」的组合 */
const categoryPool = computed(() =>
  activeSeries.value ? games.value.filter((g) => inGameSeries(g, activeSeries.value)) : [...builtinGames.value, ...games.value],
)
const categoryCounts = computed(() => countGameCategories(categoryPool.value))

/** 分类总览:每个分类一张卡(数量 + 前几个游戏名),点进去才看游戏列表;空分类不出现 */
const categoryTiles = computed(() =>
  GAME_CATEGORIES.filter((c) => categoryCounts.value[c] > 0).map((c) => {
    const items = categoryPool.value.filter((it) => normalizeGameCategory(it.category) === c)
    return {
      value: c,
      label: categoryText(c),
      count: items.length,
      previewKeys: items
        .filter((it) => it.titleKey)
        .slice(0, 2)
        .map((it) => it.key),
      samples: items.slice(0, 3).map((it) => (it.titleKey ? t(it.titleKey) : it.name)),
    }
  }),
)

/** 选了系列时只看系列内的导入游戏(固定入口不属于任何系列) */
const visibleBuiltins = computed(() =>
  activeSeries.value ? [] : builtinGames.value.filter((b) => inGameCategory(b, activeCategory.value)),
)
const visibleGames = computed(() =>
  games.value.filter((g) => inGameCategory(g, activeCategory.value) && inGameSeries(g, activeSeries.value)),
)
const visibleTotal = computed(() => visibleBuiltins.value.length + visibleGames.value.length)

// 切换系列后,原分类在新范围内可能没有游戏,回到分类总览
watch(activeSeries, () => {
  if (activeCategory.value && !categoryCounts.value[activeCategory.value]) {
    activeCategory.value = ''
  }
})

const wishOpen = ref(false)
const wishSource = computed(() => ({ type: 'GAME', title: t('wish.gameSourceTitle') }))

// ---------- 「一起玩」房间 ----------
// 点「一起玩」直接建房进游戏室:不再预选玩法/人数,进游戏室后房主还能换游戏重新分配席位
const rooms = ref([])
const activeRooms = computed(() => rooms.value.filter((r) => r.status === 'WAITING' || r.status === 'PLAYING').slice(0, 4))
const roomOpening = ref(false)
const roomChipMeta = (r) =>
  `${t(r.mode === 'COOP' ? 'games.room.modeCoop' : 'games.room.modePk')} · ${r.members.length}/${r.maxPlayers}${r.status === 'PLAYING' ? ' · ' + t('games.room.playingTag') : ''}`

const loadRooms = async () => {
  try {
    rooms.value = (await roomApi.list()) || []
  } catch {
    rooms.value = []
  }
}

const myId = computed(() => userStore.userInfo?.id)
/** 我已在其中的进行中房间:点「一起玩」直接回房间,不再重复建房 */
const myActiveRoom = computed(() =>
  rooms.value.find(
    (r) => (r.status === 'WAITING' || r.status === 'PLAYING') && (r.members || []).some((m) => String(m.userId) === String(myId.value)),
  ),
)

/**
 * 工具栏「一起玩」:已有进行中的房间直接回房;否则用默认游戏(上次玩的,没玩过用连连看)
 * 直接建房进游戏室——选游戏/玩法都在房间内完成,邀请也在房间页点「邀请」再发。
 */
const openRoom = async () => {
  if (myActiveRoom.value) {
    router.push(`/games/room/${myActiveRoom.value.id}`)
    return
  }
  if (roomOpening.value) return
  roomOpening.value = true
  try {
    const gameCode = lastRoomGame()
    const created = await roomApi.create({ gameCode })
    rememberRoomGame(gameCode)
    router.push(`/games/room/${created.id}`)
  } catch (e) {
    ElMessage.warning(e?.response?.data?.message || t('games.room.createFailed'))
  } finally {
    roomOpening.value = false
  }
}

const importVisible = ref(false)
const importing = ref(false)
const importMode = ref('file')
const importForm = reactive({ file: null, url: '', name: '', description: '', category: 'OTHER', series: '', visibility: 'FAMILY' })

const editVisible = ref(false)
const saving = ref(false)
const editGameType = ref('')
const editForm = reactive({ id: null, name: '', description: '', linkUrl: '', category: 'OTHER', series: '', visibility: 'FAMILY' })

const visibilityOptions = computed(() => buildVisibilityOptions(t))
const { state: importAudience, load: loadImportAudience } = useAudience('game')
const { state: editAudience, load: loadEditAudience } = useAudience('game')

/** 保存游戏后同步分享家庭:非「亲友圈」档位清空受众(取消对外分享) */
const saveAudience = async (id, visibility, state) => {
  if (!id) return
  const picked = state.loaded && state.canShare ? (needsAudience(visibility) ? [...state.selected] : []) : null
  if (picked === null) return
  try {
    const res = await audienceApi.save('game', id, picked)
    if (picked.length && res?.targetCount === 0) ElMessage.info(t('audience.noTarget'))
  } catch {
    ElMessage.warning(t('audience.saveFailed'))
  }
}

const load = async () => {
  loading.value = true
  try {
    const list = (await gameApi.list()) || []
    games.value = list.map((g) => ({ ...g, category: normalizeGameCategory(g.category) }))
    // 选中的分类被删空时回到分类总览,避免停留在空白列表
    if (activeCategory.value && !categoryCounts.value[activeCategory.value]) {
      activeCategory.value = ''
    }
    if (activeSeries.value && activeSeries.value !== UNSERIES && !seriesOptions.value.includes(activeSeries.value)) {
      activeSeries.value = ''
    }
    if (activeSeries.value === UNSERIES && !unsortedCount.value) {
      activeSeries.value = ''
    }
  } finally {
    loading.value = false
  }
}

/** 自动归类:只处理还没有系列的游戏,已有(手动或先前自动)的系列不会被覆盖 */
const autoClassify = async () => {
  autoSeriesLoading.value = true
  try {
    const res = await gameApi.autoSeries()
    const n = res?.updated || 0
    ElMessage.success(n ? t('games.autoSeriesDone', { n }) : t('games.autoSeriesNone'))
    await load()
  } finally {
    autoSeriesLoading.value = false
  }
}

const typeText = (g) =>
  g.type === 'LINK' ? t('games.typeLink') : isDesktopType(g.type) ? t('games.typeDesktop') : typeLabel(g.type) || g.type

const play = (g) => {
  // 网页游戏在站内嵌入打开(不跳走、不丢 ihomy 外壳);桌面游戏进详情页(只有下载与说明);其余走播放器页
  router.push(g.type === 'LINK' ? `/games/web/${g.id}` : `/games/play/${g.id}`)
}

const openImport = () => {
  importMode.value = 'file'
  importForm.file = null
  importForm.url = ''
  importForm.name = ''
  importForm.description = ''
  importForm.category = 'OTHER'
  importForm.series = ''
  importForm.visibility = 'FAMILY'
  importVisible.value = true
  loadImportAudience(null, 'game', { applyDefaults: true })
}

/** 网址前置粗校验:必须像 http(s) 绝对地址(带 scheme 或至少有域名点分),严格校验交给后端 */
const looksLikeUrl = (url) => /^(https?:\/\/)/i.test(url) || (/^[\w-]+(\.[\w-]+)+/.test(url) && !url.includes(' '))

const onFilePicked = (e) => {
  const f = e.target.files?.[0]
  if (!f) return
  importForm.file = f
  if (!importForm.name.trim()) {
    importForm.name = f.name.replace(/\.[^.]+$/, '')
  }
  e.target.value = ''
}

/** 本机小游戏存档打包下载(模拟器日志/小院存档在服务器,不在此列) */
const exportSaves = () => {
  const built = buildSaveFile({ storage: saveStorage(), appVersion: getWebVersion() })
  if (!built) {
    ElMessage.warning(t('games.saves.exportEmpty'))
    return
  }
  const blob = new Blob([JSON.stringify(built.file, null, 2)], { type: 'application/json' })
  downloadBlob(blob, saveFileName())
  ElMessage.success(t('games.saves.exportDone', { n: built.count }))
}

const pickSaveFile = () => {
  const input = saveFileInput.value
  if (!input) return
  input.value = ''
  input.click()
}

const onSaveFilePicked = async (e) => {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (!file) return
  let text
  try {
    text = await file.text()
  } catch (err) {
    ElMessage.error(t('games.saves.readFailed'))
    return
  }
  const parsed = parseSaveFile(text)
  if (!parsed.ok) {
    ElMessage.error(t(`games.saves.err.${parsed.reason}`))
    return
  }
  try {
    await ElMessageBox.confirm(t('games.saves.confirm', { n: parsed.count }), t('games.saves.importTitle'), {
      type: 'warning',
    })
  } catch (err) {
    return
  }
  try {
    const written = applySaveFile(parsed.file, saveStorage())
    ElMessage.success(t('games.saves.importDone', { n: written }))
  } catch (err) {
    ElMessage.error(t('games.saves.writeFailed'))
  }
}

const submitImport = async () => {
  if (importMode.value === 'link') {
    const url = importForm.url.trim()
    if (!url) {
      ElMessage.warning(t('games.needUrl'))
      return
    }
    if (!looksLikeUrl(url)) {
      ElMessage.warning(t('games.urlInvalid'))
      return
    }
    if (!importForm.name.trim()) {
      ElMessage.warning(t('games.needName'))
      return
    }
    importing.value = true
    try {
      const created = await gameApi.addLink({
        name: importForm.name.trim(),
        url,
        description: importForm.description.trim(),
        category: importForm.category,
        series: normalizeGameSeries(importForm.series),
        visibility: importForm.visibility,
      })
      await saveAudience(created?.id, importForm.visibility, importAudience)
      ElMessage.success(t('games.linkImported'))
      importVisible.value = false
      load()
    } finally {
      importing.value = false
    }
    return
  }
  if (!importForm.file) {
    ElMessage.warning(t('games.needFile'))
    return
  }
  // 桌面游戏安装包由用户显式选类型,不走扩展名自动判定(zip/7z 会被当成街机包)
  const desktop = importMode.value === 'desktop'
  if (desktop) {
    if (!isDesktopPackage(importForm.file.name)) {
      ElMessage.warning(t('games.invalidDesktopFile'))
      return
    }
  } else if (!typeForFile(importForm.file.name) && !/\.swf$/i.test(importForm.file.name)) {
    ElMessage.warning(t('games.invalidFile'))
    return
  }
  if (!importForm.name.trim()) {
    ElMessage.warning(t('games.needName'))
    return
  }
  importing.value = true
  try {
    const fd = new FormData()
    fd.append('file', importForm.file)
    fd.append('name', importForm.name.trim())
    fd.append('description', importForm.description.trim())
    fd.append('category', importForm.category)
    fd.append('series', normalizeGameSeries(importForm.series))
    fd.append('visibility', importForm.visibility)
    if (desktop) fd.append('type', DESKTOP_TYPE)
    const created = await gameApi.import(fd)
    await saveAudience(created?.id, importForm.visibility, importAudience)
    ElMessage.success(t('games.imported'))
    importVisible.value = false
    load()
  } finally {
    importing.value = false
  }
}

const openEdit = (g) => {
  editForm.id = g.id
  editGameType.value = g.type
  editForm.name = g.name
  editForm.description = g.description || ''
  editForm.linkUrl = g.linkUrl || ''
  editForm.category = normalizeGameCategory(g.category)
  editForm.series = normalizeGameSeries(g.series)
  editForm.visibility = g.visibility || 'FAMILY'
  editVisible.value = true
  loadEditAudience(g.id, 'game')
}

const submitEdit = async () => {
  if (!editForm.name.trim()) {
    ElMessage.warning(t('games.needName'))
    return
  }
  saving.value = true
  try {
    const data = {
      name: editForm.name.trim(),
      description: editForm.description.trim(),
      category: editForm.category,
      series: normalizeGameSeries(editForm.series),
      visibility: editForm.visibility,
    }
    if (editGameType.value === 'LINK') data.linkUrl = editForm.linkUrl.trim()
    await gameApi.update(editForm.id, data)
    await saveAudience(editForm.id, editForm.visibility, editAudience)
    ElMessage.success(t('games.saved'))
    editVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

/** 网页游戏的站点登录信息统一存家庭保险箱:带上游戏名与网址打开新建弹窗 */
const openVault = (g) => {
  router.push({
    path: '/vault',
    query: { create: '1', name: g.name, url: g.linkUrl, category: 'SITE' },
  })
}

const removeGame = async (g) => {
  try {
    await ElMessageBox.confirm(t('games.deleteConfirm', { name: g.name }), t('games.delete'), { type: 'warning' })
  } catch (e) {
    return
  }
  await gameApi.remove(g.id)
  ElMessage.success(t('games.deleted'))
  load()
}

const onGameAction = (cmd, g) => {
  if (cmd === 'edit') openEdit(g)
  else if (cmd === 'vault') openVault(g)
  else if (cmd === 'delete') removeGame(g)
}

onMounted(() => {
  load()
  loadRooms()
})
</script>

<style scoped>
.game-cat-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 12px;
  margin-bottom: 16px;
  min-height: 80px;
}
.game-cat-card {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  padding: 16px 18px;
  min-height: 104px;
  text-align: left;
  cursor: pointer;
  font: inherit;
  color: var(--color-text);
  transition:
    transform 0.2s ease,
    border-color 0.16s ease;
}
.game-cat-card:hover {
  transform: translateY(-3px);
  border-color: var(--color-accent);
}
.game-cat-name {
  font-size: 16px;
  font-weight: 600;
}
.game-cat-meta {
  font-size: 12px;
  color: var(--color-text-secondary);
  opacity: 0.85;
}
.game-cat-samples {
  margin-top: auto;
  font-size: 12px;
  line-height: 1.5;
  color: var(--color-text-secondary);
  opacity: 0.65;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.game-cat-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 16px;
}
.game-cat-back {
  padding-left: 0;
}
.game-cat-current {
  font-size: 15px;
  font-weight: 600;
}
.game-series-filter {
  width: 150px;
}
.tool-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 16px;
  min-height: 120px;
}
.tool-card {
  position: relative;
  cursor: pointer;
  transition: transform 0.2s ease;
  contain: layout style;
}
.tool-card:hover {
  transform: translateY(-3px);
}
.builtin-icon {
  display: grid;
  margin-bottom: 14px;
}
.tool-icon {
  width: 56px;
  height: 56px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(var(--color-brand-rgb), 0.14);
  color: var(--color-accent, var(--color-brand));
  margin-bottom: 14px;
}
.tool-name {
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 6px;
}
.tool-desc {
  font-size: 13px;
  color: var(--color-text-secondary, #8a8a8a);
  line-height: 1.5;
  min-height: 20px;
}
.tool-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 12px;
}
.tool-meta-left {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  flex-wrap: wrap;
  row-gap: 4px;
}
.tool-type-tag {
  font-size: 11px;
  padding: 2px 6px;
  border-radius: 4px;
  background: rgba(0, 0, 0, 0.06);
  color: var(--color-text-secondary, #999);
  font-weight: 500;
}
.tool-type-tag.cat-tag {
  background: rgba(var(--color-brand-rgb), 0.14);
  color: var(--color-accent);
}
.tool-type-tag.series-tag {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  max-width: 100%;
  background: transparent;
  border: 1px solid var(--color-border);
  color: var(--color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tool-type-tag.vis-tag {
  background: rgba(var(--color-brand-rgb), 0.1);
  color: var(--color-brand);
}
.editor-audience {
  margin: 4px 0 14px;
}
.game-more {
  display: inline-flex;
  align-items: center;
  padding: 2px 6px;
  border-radius: 6px;
  color: var(--color-text-secondary, #999);
  cursor: pointer;
}
.game-more:hover {
  color: var(--color-accent, var(--color-brand));
  background: rgba(0, 0, 0, 0.04);
}
.tool-empty {
  grid-column: 1 / -1;
  text-align: center;
  padding: 40px 0;
  color: var(--color-text-secondary, #999);
  font-size: 13px;
}
.game-save-input {
  display: none;
}
.game-file-input {
  width: 100%;
  font-size: 13px;
  color: var(--color-text-secondary, #888);
}
.import-mode {
  margin-bottom: 16px;
}
.room-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}
.room-chip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 7px 12px;
  border-radius: 999px;
  border: 1px solid rgba(var(--color-brand-rgb), 0.35);
  background: rgba(var(--color-brand-rgb), 0.08);
  color: var(--color-text);
  font-size: 13px;
  cursor: pointer;
  transition:
    border-color 0.16s ease,
    background-color 0.16s ease;
}
.room-chip:hover {
  border-color: var(--color-accent);
}
.room-chip.playing {
  border-color: rgba(103, 194, 58, 0.5);
  background: rgba(103, 194, 58, 0.1);
}
.room-chip-name {
  font-weight: 600;
}
.room-chip-meta {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.room-opening {
  position: fixed;
  inset: 0;
  z-index: 10;
}

/* 分类盒面只取当前可见的游戏封面。 */
html.theme-warm .game-cat-grid {
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 174px), 1fr));
  gap: 16px;
}
html.theme-warm .game-cat-card {
  --box-spine: var(--color-brand);
  display: grid;
  grid-template-columns: 1fr auto;
  grid-template-rows: auto auto 1fr;
  grid-template-areas: 'art count' 'name name' 'samples samples';
  align-items: start;
  gap: 6px;
  padding: 16px 14px 14px 17px;
  border: 1px solid var(--mat-edge);
  border-inline-start: 5px solid var(--box-spine);
  border-radius: 4px 10px 10px 4px;
  box-shadow:
    0 3px var(--color-card-2),
    0 4px var(--mat-edge);
}
html.theme-warm .game-cat-card:is([data-category='BOARD'], [data-category='SIMULATION']) {
  --box-spine: var(--color-green);
}
html.theme-warm .game-cat-card:is([data-category='CARD'], [data-category='ACTION'], [data-category='ARCADE']) {
  --box-spine: var(--color-accent);
}
.game-cat-art {
  grid-area: art;
  display: flex;
  align-items: center;
  min-height: 48px;
  color: var(--color-brand);
}
.game-cat-art > :nth-child(2) {
  margin-inline-start: -16px;
  transform: rotate(9deg);
  box-shadow: 0 0 0 2px var(--color-card);
}
html.theme-warm .game-cat-name {
  grid-area: name;
  font-size: 18px;
  font-weight: 700;
}
html.theme-warm .game-cat-card .game-cat-meta {
  grid-area: count;
  justify-self: end;
  border-bottom: 1px solid var(--mat-edge);
  padding-block: 2px;
  font-variant-numeric: tabular-nums;
  color: var(--color-brand);
  opacity: 1;
}
html.theme-warm .game-cat-samples {
  grid-area: samples;
  margin: 0;
  opacity: 1;
}
html.theme-warm .tool-card {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  grid-template-rows: auto 1fr auto;
  align-items: start;
  column-gap: 14px;
  border-color: var(--mat-edge);
  border-radius: 6px 12px 12px 6px;
}
html.theme-warm .tool-card :is(.builtin-icon, .tool-icon) {
  grid-row: span 2;
  margin: 0;
}
html.theme-warm .tool-meta {
  grid-column: 1 / -1;
  border-top: 1px dashed var(--mat-edge);
  padding-top: 8px;
}
html.theme-warm :is(.game-cat-card, .tool-card):is(:hover, :focus-visible) {
  border-color: var(--color-brand);
  box-shadow: var(--shadow);
}
@media (max-width: 600px) {
  html.theme-warm .game-cat-grid {
    grid-template-columns: repeat(auto-fit, minmax(min(100%, 142px), 1fr));
    gap: 10px;
  }
  html.theme-warm .game-cat-card {
    padding: 10px;
  }
}
</style>
