<!-- 日记本翻书视图:双页信纸展示(桌面)/单页(移动),左右方向键+按钮翻页,目录跳转 -->
<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('diary.title'), to: '/diary' }, { label: bookTitle }]" />

    <div v-loading="loading" class="book-main" ref="mainRef">
      <div v-if="!loading && entries.length" class="book-wrap">
        <!-- 缩放外壳:小屏按可用宽度等比缩放信纸(与编辑页一致);翻页动画挂在外壳,缩放 transform 挂在内层互不覆盖 -->
        <div
          :key="pos + (singlePage ? 'm' : 'd')"
          class="book-scaler"
          :class="['flip-' + dir, { scaled: spreadScale < 1 }]"
          :style="scalerStyle"
        >
          <div ref="spreadRef" class="book-spread" :style="spreadStyle">
            <template v-if="!singlePage">
              <DiaryPage
                :page="pages[pos * 2] || blankPage"
                :no="pos * 2 + 1"
                side="left"
                :can-edit="canEdit(pages[pos * 2])"
                :can-delete="canDelete(pages[pos * 2])"
                shareable
                @action="(a) => onAction(a, pages[pos * 2])"
              />
              <DiaryPage
                :page="pages[pos * 2 + 1] || blankPage"
                :no="pos * 2 + 2"
                side="right"
                :can-edit="canEdit(pages[pos * 2 + 1])"
                :can-delete="canDelete(pages[pos * 2 + 1])"
                shareable
                @action="(a) => onAction(a, pages[pos * 2 + 1])"
              />
            </template>
            <DiaryPage
              v-else
              :page="pages[pos] || blankPage"
              :no="pos + 1"
              side="single"
              :can-edit="canEdit(pages[pos])"
              :can-delete="canDelete(pages[pos])"
              shareable
              @action="(a) => onAction(a, pages[pos])"
            />
          </div>
        </div>

        <div class="book-toolbar paper-surface">
          <button class="ghost-btn" :disabled="!canPrev" @click="flip(-1)">
            <svg
              viewBox="0 0 24 24"
              width="14"
              height="14"
              fill="none"
              stroke="currentColor"
              stroke-width="2"
              stroke-linecap="round"
              stroke-linejoin="round"
            >
              <path d="M15 18l-6-6 6-6" />
            </svg>
            {{ $t('diary.prevPage') }}
          </button>
          <el-dropdown trigger="click" @command="jumpToEntry">
            <button class="ghost-btn">
              <svg
                viewBox="0 0 24 24"
                width="14"
                height="14"
                fill="none"
                stroke="currentColor"
                stroke-width="1.8"
                stroke-linecap="round"
                stroke-linejoin="round"
              >
                <path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20" />
                <path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z" />
              </svg>
              {{ $t('diary.toc') }}
            </button>
            <template #dropdown>
              <el-dropdown-menu class="toc-menu">
                <el-dropdown-item v-for="(e, i) in entries" :key="e.id" :command="i">
                  <span class="toc-date">{{ shortDate(e.createdAt) }}</span>
                  <span class="toc-pages">{{ e._pages }}P</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
          <span class="page-indicator">{{ indicator }}</span>
          <button class="ghost-btn" :disabled="!canNext" @click="flip(1)">
            {{ $t('diary.nextPage') }}
            <svg
              viewBox="0 0 24 24"
              width="14"
              height="14"
              fill="none"
              stroke="currentColor"
              stroke-width="2"
              stroke-linecap="round"
              stroke-linejoin="round"
            >
              <path d="M9 18l6-6-6-6" />
            </svg>
          </button>
        </div>
      </div>

      <div v-if="!loading && !entries.length" class="empty-state">
        <el-empty :description="$t('diary.emptyBook')">
          <button class="ghost-btn" @click="navigateBack(router)">{{ $t('common.back') }}</button>
        </el-empty>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { navigateBack } from '@/utils/appBack'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { diaryApi } from '@/api'
import { useUserStore } from '@/stores/user'
import { useDevice } from '@/composables/useDevice'
import {
  LINES_PER_PAGE,
  PAGE_H,
  PAPER_W,
  measureDiaryLines,
  canEditDiary,
  canDeleteDiary,
  diaryPhotos,
  photoPageCount,
} from '@/utils/diary'
import { clipText } from '@/utils/chatMsg'
import { shareToChat } from '@/utils/chatShare'
import { shareText, absoluteUrl } from '@/native/shareOut'
import { parseDoodle, doodleExtentY } from '@/utils/doodle'
import Breadcrumb from '@/components/Breadcrumb.vue'
import DiaryPage from './DiaryPage.vue'
import { useDiaryWidth } from './useDiaryWidth'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const { isMobile } = useDevice()

const loading = ref(false)
const entries = ref([])
const pages = ref([])
const pos = ref(0)
const dir = ref('next')
const blankPage = { blank: true }

const bookTitle = computed(() => (authorName.value ? t('diary.bookOf', { name: authorName.value }) : t('diary.title')))
const authorName = computed(() => entries.value[0]?.authorName || '')

const maxPos = computed(() => Math.max(0, (singlePage.value ? pages.value.length : Math.ceil(pages.value.length / 2)) - 1))
const canPrev = computed(() => pos.value > 0)
const canNext = computed(() => pos.value < maxPos.value)

/* ---------- 信纸缩放:查看页与编辑页一致,可用宽度不足时整版等比缩放(涂鸦/分页坐标系不变,仅视觉缩放) ---------- */
const DESKTOP_SPREAD_W = PAPER_W * 2 + 10 // 双页信纸 + 10px 书缝
const mainRef = ref(null)
const availableWidth = useDiaryWidth(mainRef)
// 双页缩放后每行至少保留约 13px 的正文字号。
const singlePage = computed(() => isMobile.value || availableWidth.value < DESKTOP_SPREAD_W * 0.8)
const spreadRef = ref(null)
const scalerH = ref(0)
const spreadW = computed(() => (singlePage.value ? PAPER_W : DESKTOP_SPREAD_W))
const spreadScale = computed(() => Math.min(1, (availableWidth.value || spreadW.value) / spreadW.value))
const spreadStyle = computed(() =>
  spreadScale.value < 1 ? { transform: `scale(${spreadScale.value})`, transformOrigin: 'top left', width: spreadW.value + 'px' } : {},
)
const scalerStyle = computed(() => {
  const s = spreadScale.value
  const style = { width: Math.round(spreadW.value * s) + 'px' }
  if (scalerH.value) style.height = scalerH.value + 'px'
  return style
})
const syncScalerHeight = () => {
  if (spreadRef.value) scalerH.value = Math.ceil(spreadRef.value.offsetHeight * spreadScale.value)
}

const indicator = computed(() => {
  const n = pages.value.length
  if (!n) return ''
  if (singlePage.value) return t('diary.singlePageOf', { a: pos.value + 1, n })
  const a = pos.value * 2 + 1
  const b = Math.min(pos.value * 2 + 2, n)
  return b > a ? t('diary.pageOf', { a, b, n }) : t('diary.singlePageOf', { a, n })
})

const canEdit = (page) => canEditDiary(page?.e, userStore.userInfo?.id)
const canDelete = (page) => canDeleteDiary(page?.e, userStore.userInfo?.id, userStore.isOwner)
const shortDate = (s) => String(s || '').slice(0, 10)

const buildPages = () => {
  const arr = []
  for (const e of entries.value) {
    // 紧凑连续排页:上一篇写完下一篇紧接其后,不补空白页(仅总页数为奇数时最后一页右侧留白)
    e._firstPage = arr.length
    for (let p = 0; p < e._pages; p++) {
      const start = (p - e._paperPages) * 4
      arr.push({ e, p, first: p === 0, photos: start < 0 ? null : e._photos.slice(start, start + 4) })
    }
  }
  if (!arr.length) arr.push(blankPage)
  pages.value = arr
}

let loadSequence = 0
const load = async () => {
  const sequence = ++loadSequence
  const author = String(route.params.authorId)
  const entryId = /^\d+$/.test(route.query.entry || '') ? String(route.query.entry) : ''
  loading.value = true
  try {
    // ponytail: 拉全量后客户端按作者过滤;单作者超 200 篇再改服务端按作者查询
    const data = await diaryApi.list({ current: 1, size: 200 })
    const records = (data.records || []).filter((d) => String(d.authorId ?? 0) === author)
    if (entryId && !records.some((d) => String(d.id) === entryId)) {
      // Older search hits may fall outside the newest 200 entries. The detail endpoint checks visibility.
      const selected = await diaryApi.detail(entryId)
      if (String(selected.authorId) === author) records.push(selected)
    }
    if (sequence !== loadSequence) return
    entries.value = records
    entries.value.forEach((e) => {
      // 页数 = max(正文行数, 涂鸦高度) 折算的页数,防止涂鸦超出文本被裁掉
      const extent = doodleExtentY(parseDoodle(e.doodle))
      e._paperPages = Math.max(1, Math.ceil(measureDiaryLines(e.content) / LINES_PER_PAGE), Math.ceil(extent / PAGE_H))
      e._photos = diaryPhotos(e.images)
      e._pages = e._paperPages + photoPageCount(e._photos)
    })
    buildPages()
    pos.value = 0
    if (entryId) jumpToEntry(entries.value.findIndex((e) => String(e.id) === entryId))
  } catch (e) {
    if (sequence === loadSequence) {
      entries.value = []
      buildPages()
      pos.value = 0
      ElMessage.error(e.message)
    }
  } finally {
    if (sequence === loadSequence) loading.value = false
  }
}

const flip = (d) => {
  if ((d < 0 && !canPrev.value) || (d > 0 && !canNext.value)) return
  dir.value = d > 0 ? 'next' : 'prev'
  pos.value += d
}

const jumpToEntry = (i) => {
  const e = entries.value[i]
  if (!e) return
  const idx = e._firstPage ?? 0
  dir.value = idx > (singlePage.value ? pos.value : pos.value * 2) ? 'next' : 'prev'
  pos.value = singlePage.value ? idx : Math.floor(idx / 2)
}

// 分享当前日记页:正文 + 回作者日记本的链接(单篇无独立路由);游客/无读权限不显示入口
const shareDiary = (page) => {
  if (!page?.e) return
  const url = absoluteUrl(`/diary/book/${route.params.authorId}?entry=${page.e.id}`)
  const text = [page.e.createdAt ? String(page.e.createdAt).slice(0, 10) : '', page.e.content || '', url].filter(Boolean).join('\n')
  shareText(text, clipText(page.e.content, 40) || t('diary.title'))
}

// 分享当前日记页到聊天室:卡片段落快照,链接回作者日记本(单篇无独立路由)
const shareDiaryToChat = (page) => {
  if (!page?.e || page.e.visibility === 'PRIVATE') return
  shareToChat({
    objType: 'DIARY',
    objId: page.e.id,
    title: clipText(page.e.content, 40) || t('chat.share.diaryTitle'),
    sub: authorName.value,
    url: `/diary/book/${route.params.authorId}?entry=${page.e.id}`,
    cover: '',
  })
}

const onAction = async (action, page) => {
  if (!page || page.blank) return
  if (action === 'share') {
    shareDiary(page)
    return
  }
  if (action === 'chat-share') {
    shareDiaryToChat(page)
    return
  }
  if (action === 'edit' && canEdit(page)) {
    router.push({ name: 'DiaryEdit', params: { id: page.e.id }, query: { author: route.params.authorId } })
  } else if (action === 'delete' && canDelete(page)) {
    try {
      await ElMessageBox.confirm(t('diary.deleteConfirm'), {
        type: 'warning',
        confirmButtonText: t('common.delete'),
        cancelButtonText: t('common.cancel'),
        closeOnClickModal: true,
      })
      await diaryApi.remove(page.e.id)
      ElMessage.success(t('common.deleted'))
      if (String(route.query.entry) === String(page.e.id)) {
        const query = { ...route.query }
        delete query.entry
        await router.replace({ query })
      } else {
        await load()
      }
      pos.value = Math.min(pos.value, maxPos.value)
    } catch (e) {
      if (e !== 'cancel') ElMessage.error(e.message || 'Failed')
    }
  }
}

const onKeydown = (e) => {
  if (e.key === 'ArrowLeft') flip(-1)
  else if (e.key === 'ArrowRight') flip(1)
}

// 桌面<->移动切换时转换页码语义(双页spread <-> 单页),并按新布局重算缩放
watch(singlePage, (m) => {
  pos.value = m ? Math.min(maxPos.value, pos.value * 2) : Math.floor(pos.value / 2)
})
// 翻页重挂载后重测高度(首页/空白页页眉高度略有差异)
watch([spreadRef, spreadScale], syncScalerHeight, { flush: 'post' })
watch(() => [route.params.authorId, route.query.entry], load)

onMounted(() => {
  load()
  window.addEventListener('keydown', onKeydown)
})
onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
})
</script>

<style scoped>
.book-main {
  min-width: 0;
  margin-inline: min(2vw, 8px);
}

.book-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 18px;
  padding-bottom: 20px;
}

.book-spread {
  display: flex;
  justify-content: center;
  gap: 10px;
}

/* 缩放外壳:收窄时 overflow 裁掉内层未缩放的布局盒,防止多余滚动空间;缩放 transform 在内层 .book-spread */
.book-scaler {
  position: relative;
}
.book-scaler.scaled {
  overflow: hidden;
}

/* 翻页动画:方向性滑入(下次翻页重挂载触发),挂在外壳避免覆盖内层缩放 transform */
.book-scaler {
  will-change: transform, opacity;
}
.book-scaler.flip-next {
  animation: flipNext 0.28s ease both;
}
.book-scaler.flip-prev {
  animation: flipPrev 0.28s ease both;
}
@keyframes flipNext {
  from {
    opacity: 0;
    transform: translateX(28px);
  }
  to {
    opacity: 1;
    transform: translateX(0);
  }
}
@keyframes flipPrev {
  from {
    opacity: 0;
    transform: translateX(-28px);
  }
  to {
    opacity: 1;
    transform: translateX(0);
  }
}

.book-toolbar {
  display: flex;
  align-items: center;
  gap: 14px;
  max-width: 100%;
  justify-content: center;
  flex-wrap: wrap;
  background-color: var(--color-card);
  border: 1px solid var(--color-border);
  border-radius: 14px;
  padding: 8px 14px;
  box-shadow: var(--shadow);
}

.page-indicator {
  font-size: 13px;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
  min-width: 150px;
  text-align: center;
}

:deep(.toc-menu) {
  max-height: 320px;
  overflow-y: auto;
}
.toc-date {
  font-variant-numeric: tabular-nums;
}
.toc-pages {
  margin-left: 10px;
  font-size: 11px;
  color: var(--color-text-secondary);
  opacity: 0.7;
}

.empty-state {
  padding: 48px 0;
}

@media (max-width: 768px) {
  .book-spread {
    gap: 0;
  }
  .book-toolbar {
    gap: 6px;
    padding: 6px 10px;
  }
  .page-indicator {
    min-width: 0;
    font-size: 12px;
  }
}
</style>
