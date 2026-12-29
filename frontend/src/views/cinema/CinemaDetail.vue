<!--
  放映厅作品详情(媒体引擎):电影显示元数据 + 播放;剧集另带分季分集与逐集观看状态。
  从「继续观看」进来时带 ?ep=分集id,自动定位到该集所在季度。
-->
<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('cinema.title'), to: '/cinema' }, { label: detail?.name || '...' }]" />

    <div v-loading="loading" class="detail">
      <el-empty v-if="!loading && !detail" :description="userStore.isLoggedIn ? $t('cinema.notFound') : $t('cinema.loginRequired')">
        <el-button v-if="!userStore.isLoggedIn" type="primary" @click="goLogin">{{ $t('cinema.goLogin') }}</el-button>
      </el-empty>

      <template v-else-if="detail">
        <div class="detail-head card paper-surface">
          <div class="poster-box">
            <img v-if="detail.imageUrl" :src="detail.imageUrl" class="poster" :alt="detail.name" />
            <div v-else class="poster poster-placeholder">🎬</div>
          </div>
          <div class="meta">
            <div class="title-row">
              <h2 class="title">{{ detail.name }}</h2>
              <span v-if="detail.year" class="year">{{ detail.year }}</span>
              <el-tag v-if="detail.played" size="small" type="success">{{ $t('cinema.watched') }}</el-tag>
              <el-tag v-else-if="detail.type === 'Series' && detail.unplayedCount" size="small" type="warning">
                {{ $t('cinema.unplayedEpisodes', { n: detail.unplayedCount }) }}
              </el-tag>
              <el-tooltip v-if="userStore.isLoggedIn" :content="$t('chat.share.toChat')" placement="top" :show-after="300">
                <el-button text circle class="chat-share-btn" @click="shareToChatRoom">
                  <el-icon><ChatDotRound /></el-icon>
                </el-button>
              </el-tooltip>
            </div>
            <div v-if="detail.originalTitle" class="original">{{ detail.originalTitle }}</div>
            <div class="facts">
              <template v-if="detail.isFamilyVideo">
                <span>{{ $t('cinema.' + detail.mediaType) }}</span>
                <span v-if="detail.language">{{ detail.language }}</span>
                <span v-if="detail.episodeCount">{{ detail.episodeCount }}{{ $t('cinema.episodeSuffix') }}</span>
              </template>
              <span v-if="detail.rating">⭐ {{ detail.rating }}</span>
              <span v-if="detail.officialRating">{{ detail.officialRating }}</span>
              <span v-if="detail.premiereDate">{{ detail.premiereDate }}</span>
              <span v-if="detail.runtimeMinutes">{{ detail.runtimeMinutes }}{{ $t('cinema.minutesSuffix') }}</span>
              <span v-if="detail.type === 'Series' && detail.seasonCount"> {{ detail.seasonCount }}{{ $t('cinema.seasonSuffix') }} </span>
            </div>
            <div v-if="detail.genres?.length" class="tags">
              <span v-for="g in detail.genres" :key="g" class="tag">#{{ g }}</span>
            </div>
            <div v-if="detail.countries?.length || detail.studios?.length" class="credits">
              <div v-if="detail.countries?.length">{{ $t('cinema.regionMeta') }}{{ detail.countries.join(' / ') }}</div>
              <div v-if="detail.studios?.length">{{ $t('cinema.studioMeta') }}{{ detail.studios.join(' / ') }}</div>
            </div>
            <div v-if="detail.directors?.length" class="credits">{{ $t('cinema.directorMeta') }}{{ detail.directors.join(' / ') }}</div>
            <div v-if="detail.actors?.length" class="credits">
              {{ $t('cinema.actorsMeta') }}
              {{ detail.actors.map((a) => (a.role ? `${a.name}(${a.role})` : a.name)).join(' / ') }}
            </div>
            <p v-if="detail.overview" class="overview">{{ detail.overview }}</p>
            <div class="actions">
              <TouchBind v-if="!detail.sharedFrom" :kind="detail.isFamilyVideo ? 'VIDEO' : 'MEDIA'" :id="itemId" />
              <el-button type="primary" :loading="opening" @click="openPlayer(primaryTarget())">
                <el-icon><VideoPlay /></el-icon>{{ resumeLabel }}
              </el-button>
              <el-button v-if="!detail.isFamilyVideo" :loading="marking" @click="togglePlayed(primaryTarget(), !detail.played)">
                {{ detail.played ? $t('cinema.markUnwatched') : $t('cinema.markWatched') }}
              </el-button>
              <el-button v-if="userStore.isLoggedIn && !detail.isFamilyVideo" @click="wishOpen = true">
                <el-icon><Star /></el-icon>{{ $t('wish.wantToWatch') }}
              </el-button>
            </div>
          </div>
        </div>

        <!-- 剧集:分季分集 -->
        <div v-if="detail.type === 'Series'" class="card episodes-card">
          <div class="eps-head">
            <div class="section-label">{{ $t('cinema.episodeList') }}</div>
            <el-select v-model="season" size="small" style="width: 150px">
              <el-option
                v-for="s in detail.seasons"
                :key="s.id"
                :value="s.seasonNumber"
                :label="s.name + (s.unplayedCount ? ` · ${$t('cinema.unplayedEpisodes', { n: s.unplayedCount })}` : '')"
              />
            </el-select>
          </div>
          <div v-if="currentEpisodes.length" class="ep-list">
            <div v-for="e in currentEpisodes" :key="e.id" class="ep-item" :class="{ played: e.played }">
              <div v-a11y-click class="ep-thumb" @click="openPlayer(e)">
                <img v-if="e.imageUrl" :src="e.imageUrl" :alt="e.name" loading="lazy" />
                <div v-else class="ep-thumb-ph">▶</div>
                <span v-if="progressOf(e)" class="ep-progress" :style="{ width: progressOf(e) + '%' }" />
              </div>
              <div class="ep-main">
                <div class="ep-name">
                  <span class="ep-code">E{{ String(e.episodeNumber || 0).padStart(2, '0') }}</span>
                  {{ e.name }}
                  <el-tag v-if="e.played" size="small" type="success">{{ $t('cinema.watched') }}</el-tag>
                </div>
                <div class="ep-meta">
                  <span v-if="e.runtimeMinutes">{{ e.runtimeMinutes }}{{ $t('cinema.minutesSuffix') }}</span>
                  <span v-if="progressOf(e)">{{ $t('cinema.resumePercent', { p: Math.round(progressOf(e)) }) }}</span>
                </div>
                <div v-if="e.overview" class="ep-overview">{{ e.overview }}</div>
              </div>
              <div class="ep-actions">
                <el-button size="small" type="primary" plain @click="openPlayer(e)">{{ $t('cinema.play') }}</el-button>
                <el-button size="small" text @click="togglePlayed(e, !e.played)">
                  {{ e.played ? $t('cinema.markUnwatched') : $t('cinema.markWatched') }}
                </el-button>
              </div>
            </div>
          </div>
          <el-empty v-else :description="$t('cinema.noEpisodes')" />
        </div>
      </template>
    </div>

    <el-dialog
      v-if="detail?.isFamilyVideo"
      v-model="player.visible"
      append-to-body
      :title="detail.name"
      width="800px"
      top="5vh"
      destroy-on-close
      @close="playback?.track(localVideo, true)"
      @closed="videoUrl = ''"
    >
      <video
        v-if="videoUrl"
        ref="localVideo"
        :src="videoUrl"
        controls
        autoplay
        playsinline
        class="player-video"
        @loadedmetadata="playback?.restore($event.target)"
        @timeupdate="playback?.track($event.target)"
        @ended="playback?.track($event.target, true)"
        @pause="playback?.track($event.target, true)"
      />
    </el-dialog>
    <MediaPlayer v-else v-model="player.visible" :item="player.item" :work-id="itemId" @played="reload" />

    <!-- 加入愿望单:来源带媒体引擎条目ID(字符串)与片名快照 -->
    <AddToWishDialog
      v-model="wishOpen"
      :source="{ type: 'CINEMA', id: itemId, title: detail?.name }"
      :default-title="detail?.name || ''"
      :default-category="WISH_SOURCE_DEFAULT_CATEGORY.CINEMA"
    />
  </div>
</template>

<script setup>
import TouchBind from '@/components/TouchBind.vue'
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { VideoPlay, Star, ChatDotRound } from '@element-plus/icons-vue'
import { mediaApi, videoApi, userPrefApi } from '@/api'
import { familyPlayback } from './familyPlayback'
import { cinemaSource, familyVideoDetail } from '@/utils/cinemaDetail'
import { useUserStore } from '@/stores/user'
import { ElMessage } from 'element-plus'
import Breadcrumb from '@/components/Breadcrumb.vue'
import MediaPlayer from '@/components/MediaPlayer.vue'
import AddToWishDialog from '@/components/wish/AddToWishDialog.vue'
import { WISH_SOURCE_DEFAULT_CATEGORY } from '@/utils/wish'
import { shareToChat } from '@/utils/chatShare'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const detail = ref(null)
const loading = ref(false)
const marking = ref(false)
const opening = ref(false)
const videoUrl = ref('')
const localVideo = ref(null)
let playback = null
onBeforeUnmount(() => playback?.track(localVideo.value, true))
const season = ref(null)
const player = ref({ visible: false, item: null })
const wishOpen = ref(false)

const itemId = computed(() => route.params.itemId)

// 分享到聊天室:放映厅影片卡(标题/年份/海报快照,deep link 回本页)
const shareToChatRoom = () => {
  const d = detail.value
  if (!d || !itemId.value) return
  shareToChat({
    objType: 'VIDEO',
    objId: itemId.value,
    title: d.name,
    sub: d.year ? String(d.year) : '',
    url: `/cinema/${itemId.value}`,
    cover: d.imageUrl || '',
  })
}

const currentEpisodes = computed(() => {
  const eps = detail.value?.episodes || []
  if (season.value == null) return eps
  return eps.filter((e) => e.seasonNumber === season.value)
})

const resumeLabel = computed(() => {
  const d = detail.value
  if (!d) return t('cinema.play')
  if (d.type === 'Series') return t('cinema.playSeries')
  return d.positionTicks > 0 ? t('cinema.continueWatching') : t('cinema.play')
})

// 已看比例:看过的分集不再显示进度(媒体服务器可能留着上次的位置)
const progressOf = (item) => {
  if (!item || item.played) return 0
  if (item.playedPercentage != null) return Math.min(99, item.playedPercentage)
  if (!item.positionTicks || !item.runtimeMinutes) return 0
  return Math.min(99, (item.positionTicks / 10000000 / 60 / item.runtimeMinutes) * 100)
}

const load = async () => {
  if (!userStore.isLoggedIn) return
  loading.value = true
  try {
    const id = itemId.value
    const source = cinemaSource(id)
    if (source !== 'media') {
      const match = source === 'video' ? familyVideoDetail(await videoApi.list({}), id) : null
      if (itemId.value === id) detail.value = match
      return
    }
    const work = await mediaApi.work(id)
    if (itemId.value !== id) return
    detail.value = work
    // 带 ?ep= 进来(继续观看):定位到该集所在季度
    const ep = String(route.query.ep || '')
    const hit = ep ? (detail.value.episodes || []).find((e) => e.id === ep) : null
    if (hit) season.value = hit.seasonNumber
    else if (season.value == null) season.value = detail.value.seasons?.[0]?.seasonNumber ?? null
  } catch {
    detail.value = null
  } finally {
    loading.value = false
  }
}

const reload = () => load()

// 分享链接进来的游客:给登录引导并带回本页(不要显示成「作品不存在」)
const goLogin = () => router.push({ name: 'Login', query: { redirect: route.fullPath } })

// 剧集主按钮:定位到「该看的那一集」= 季度内第一个未看,没有则第一集
const primaryTarget = () => {
  const d = detail.value
  if (!d) return null
  if (d.type !== 'Series') return d
  const eps = d.episodes || []
  const target =
    eps.find((e) => e.id === route.query.ep) || eps.find((e) => e.positionTicks > 0 && !e.played) || eps.find((e) => !e.played) || eps[0]
  return target ? { ...target, seriesName: d.name } : d
}

const openPlayer = async (item) => {
  if (!item?.id || opening.value) return
  if (item.isFamilyVideo) {
    opening.value = true
    try {
      const account = userStore.userInfo?.id,
        family = userStore.userInfo?.familyId
      const current = () =>
        account === userStore.userInfo?.id && family === userStore.userInfo?.familyId && String(item.id) === itemId.value
      const resume = familyPlayback({ api: userPrefApi, current, family, id: item.id })
      const [{ url }] = await Promise.all([videoApi.playUrl(item.id), resume.load()])
      if (!current()) return
      playback = resume
      if (!url) return ElMessage.error(t('cinema.playFailed'))
      videoUrl.value = url
      player.value.visible = true
    } catch {
      // 请求拦截器已展示错误，不回退到列表里的过期地址。
    } finally {
      opening.value = false
    }
    return
  }
  player.value.item = item
  player.value.visible = true
}

const togglePlayed = async (item, played) => {
  if (!item?.id) return
  marking.value = true
  try {
    await mediaApi.played(item.id, played)
    ElMessage.success(played ? t('cinema.markedWatched') : t('cinema.markedUnwatched'))
    await load()
  } finally {
    marking.value = false
  }
}

watch(itemId, () => {
  player.value = { visible: false, item: null }
  videoUrl.value = ''
  detail.value = null
  season.value = null
  load()
})

onMounted(async () => {
  const id = itemId.value
  await load()
  if (route.query.tap === 'PLAY' && id === itemId.value && detail.value) await openPlayer(primaryTarget())
})
</script>

<style scoped>
.detail {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.detail-head {
  display: flex;
  gap: 24px;
  padding: 20px;
}
.player-video {
  display: block;
  width: 100%;
  max-height: 70vh;
  background: #000;
  border-radius: 8px;
}
.poster-box {
  flex: 0 0 220px;
}
.poster {
  width: 220px;
  height: 330px;
  object-fit: cover;
  border-radius: 10px;
  background: #1c2b3a;
  display: block;
}
.poster-placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 54px;
  color: rgba(255, 255, 255, 0.25);
}
.meta {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.title {
  font-size: 22px;
  font-weight: 600;
  color: var(--color-text);
}
.year {
  font-size: 15px;
  color: var(--color-text-secondary);
}
.original {
  font-size: 13px;
  color: var(--color-text-secondary);
}
.facts {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.tags {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.tags .tag {
  background: rgba(46, 116, 181, 0.08);
  color: var(--color-accent);
  padding: 1px 8px;
  border-radius: 10px;
  font-size: 12px;
}
.credits {
  font-size: 13px;
  color: var(--color-text-secondary);
}
.overview {
  font-size: 14px;
  line-height: 1.7;
  color: var(--color-text);
}
.actions {
  display: flex;
  gap: 10px;
  margin-top: auto;
  padding-top: 12px;
}
.episodes-card {
  padding: 20px;
}
.eps-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.ep-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.ep-item {
  display: flex;
  gap: 14px;
  padding: 10px;
  border-radius: 10px;
  background: rgba(31, 58, 95, 0.03);
}
.ep-item.played {
  opacity: 0.72;
}
.ep-thumb {
  position: relative;
  flex: 0 0 132px;
  height: 76px;
  border-radius: 8px;
  overflow: hidden;
  cursor: pointer;
  background: #1c2b3a;
}
.ep-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.ep-thumb-ph {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: rgba(255, 255, 255, 0.5);
}
.ep-progress {
  position: absolute;
  left: 0;
  bottom: 0;
  height: 3px;
  background: var(--color-brand);
}
.ep-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.ep-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text);
  display: flex;
  align-items: center;
  gap: 8px;
}
.ep-code {
  color: var(--color-text-secondary);
  font-weight: 400;
}
.ep-meta {
  font-size: 12px;
  color: var(--color-text-secondary);
  display: flex;
  gap: 12px;
}
.ep-overview {
  font-size: 12px;
  color: var(--color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}
.ep-actions {
  display: flex;
  flex-direction: column;
  gap: 6px;
  justify-content: center;
  flex-shrink: 0;
}

@media (max-width: 768px) {
  .detail-head {
    flex-direction: column;
  }
  .poster {
    width: 100%;
    height: auto;
    max-height: 420px;
  }
  .poster-placeholder {
    aspect-ratio: 2 / 3;
  }
  .poster-box {
    flex: none;
  }
  .ep-item {
    flex-wrap: wrap;
  }
  .ep-thumb {
    flex: 0 0 100px;
    height: 60px;
  }
}
</style>
