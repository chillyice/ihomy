<!-- 分享给我的:亲友圈接收侧聚合入口。
     只读浏览别人家分享给你家的内容,按类型分页;编辑与撤回都在内容所属家庭。 -->
<template>
  <div ref="root" class="page">
    <Breadcrumb :items="[{ label: t('shared.title') }]" />

    <PageToolbar>
      <div class="tb-left"></div>
      <div class="tb-right">
        <el-button :loading="loading" @click="reload">{{ t('common.refresh') }}</el-button>
      </div>
    </PageToolbar>

    <div class="card shared-page">
      <p class="shared-hint">{{ t('shared.hint') }}</p>

      <div v-if="summary.length" class="shared-chips">
        <button
          v-for="item in summary"
          :key="item.type"
          type="button"
          class="shared-chip"
          :class="{ active: item.type === activeType }"
          @click="selectType(item.type)"
        >
          {{ typeLabel(item.type) }}
          <span class="shared-chip-count">{{ item.count }}</span>
        </button>
      </div>

      <div v-loading="loading" class="shared-body">
        <div v-if="items.length" class="shared-grid">
          <article v-for="item in items" :key="item.type + '-' + item.contentId" class="shared-card" v-a11y-click @click="open(item)">
            <div v-if="item.coverUrl" class="shared-cover">
              <img :src="item.coverUrl" :alt="item.title || ''" loading="lazy" @error="onThumbError" />
            </div>
            <div v-else class="shared-cover shared-cover-empty">{{ typeLabel(item.type) }}</div>
            <div class="shared-info">
              <div class="shared-title">{{ item.title || t('shared.untitled') }}</div>
              <div v-if="item.summary" class="shared-summary">{{ item.summary }}</div>
              <div class="shared-meta">
                <span class="shared-from">{{ t('shared.from', { name: sourceName(item.sharedFrom) }) }}</span>
                <span class="shared-time">{{ formatRelativeTime(t, item.sharedAt || item.createdAt) }}</span>
              </div>
            </div>
          </article>
        </div>
        <el-empty v-else-if="!loading" :description="t('shared.empty')" />
      </div>

      <el-pagination
        v-if="total > size"
        class="shared-pager"
        small
        layout="prev, pager, next"
        :current-page="page"
        :page-size="size"
        :total="total"
        @current-change="changePage"
      />
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import { shareApi } from '@/api'
import { formatRelativeTime } from '@/utils/datetime'
import { onThumbError } from '@/utils/image'
import { usePullRefresh } from '@/composables/usePullRefresh'

const TYPE_LABEL = {
  photo: 'shared.typePhoto',
  album: 'shared.typeAlbum',
  blog: 'shared.typeBlog',
  diary: 'shared.typeDiary',
  video: 'shared.typeVideo',
  wish: 'shared.typeWish',
  book: 'shared.typeBook',
  anniversary: 'shared.typeAnniversary',
  reminder: 'shared.typeReminder',
  game: 'shared.typeGame',
  item: 'shared.typeItem',
}

const { t } = useI18n()
const router = useRouter()
const root = ref(null)
const loading = ref(false)
const summary = ref([])
const items = ref([])
const activeType = ref('')
const page = ref(1)
const size = 20
const total = ref(0)

const typeLabel = (type) => (TYPE_LABEL[type] ? t(TYPE_LABEL[type]) : t('shared.typeOther'))
const sourceName = (s) => s?.alias || s?.familyName || t('shared.unknownFamily')

// 按类型 chip 浏览:切类型回到第一页;类型由后端计数给出,没有可选项时展示空态
function selectType(type) {
  if (!type || type === activeType.value) return
  activeType.value = type
  page.value = 1
  loadList().catch(() => {})
}

function changePage(p) {
  page.value = p
  loadList().catch(() => {})
}

// 点开到原模块查看:沿用各模块现有权限(接收方只读)
function open(item) {
  const id = item.contentId
  switch (item.type) {
    case 'blog':
      router.push(`/blog/${id}`)
      break
    case 'diary':
      router.push('/diary')
      break
    case 'photo':
    case 'album':
      router.push('/album')
      break
    case 'video':
      router.push('/cinema')
      break
    case 'wish':
      router.push('/wish')
      break
    case 'book':
      router.push({ path: '/library', query: { book: id } })
      break
    case 'anniversary':
      router.push({ path: '/plan', query: { kind: 'ANNIVERSARY', id } })
      break
    case 'reminder':
      router.push({ path: '/plan', query: { kind: 'REMINDER', id } })
      break
    case 'game':
      router.push('/games')
      break
    case 'item':
      router.push('/kitchen/ingredients')
      break
    default:
      break
  }
}

async function loadSummary() {
  summary.value = (await shareApi.summary()) || []
}

async function loadList() {
  const data = await shareApi.received({ type: activeType.value || undefined, page: page.value, size })
  if (data?.type) activeType.value = data.type
  items.value = data?.items || []
  total.value = Number(data?.total) || 0
}

async function reload() {
  loading.value = true
  try {
    await loadSummary()
    if (!summary.value.some((s) => s.type === activeType.value)) {
      activeType.value = summary.value[0]?.type || ''
      page.value = 1
    }
    await loadList()
  } finally {
    loading.value = false
  }
}

usePullRefresh({ target: root, onRefresh: reload })

onMounted(() => reload().catch(() => {}))
</script>

<style scoped>
.shared-page {
  padding: 16px;
}
.shared-hint {
  margin: 0 0 12px;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.shared-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}
.shared-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  background: var(--color-card);
  color: var(--color-text);
  font-size: 13px;
  cursor: pointer;
  transition:
    background 0.15s ease,
    border-color 0.15s ease;
}
.shared-chip:hover {
  border-color: var(--color-primary);
}
.shared-chip.active {
  background: var(--color-primary);
  border-color: var(--color-primary);
  color: var(--color-card);
}
.shared-chip-count {
  font-size: 12px;
  opacity: 0.7;
}
.shared-body {
  min-height: 120px;
}
.shared-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 12px;
}
.shared-card {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-card);
  cursor: pointer;
  transition:
    transform 0.15s ease,
    box-shadow 0.15s ease;
}
.shared-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 8px 18px rgba(0, 0, 0, 0.08);
}
.shared-cover {
  height: 118px;
  background: var(--color-card-2);
  overflow: hidden;
}
.shared-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.shared-cover-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.shared-info {
  padding: 10px 12px 12px;
  min-width: 0;
}
.shared-title {
  font-weight: 600;
  font-size: 14px;
  color: var(--color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.shared-summary {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--color-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.shared-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 8px;
  font-size: 11px;
  color: var(--color-text-secondary);
}
.shared-from {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.shared-time {
  flex-shrink: 0;
}
.shared-pager {
  margin-top: 16px;
  justify-content: center;
}
@media (max-width: 640px) {
  .shared-grid {
    grid-template-columns: repeat(auto-fill, minmax(140px, 1fr));
  }
  .shared-cover {
    height: 96px;
  }
}
</style>
