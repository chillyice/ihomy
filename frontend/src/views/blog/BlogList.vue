<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('blog.title') }]" />

    <!-- 顶部工具栏(暖居滚动后胞吐进顶栏) -->
    <PageToolbar>
      <div class="tb-left blog-filters">
        <el-input
          v-model="searchKeyword"
          :placeholder="$t(isMobile ? 'common.search' : 'blog.searchKeyword')"
          :aria-label="$t('blog.searchKeyword')"
          clearable
          size="small"
          style="width: 220px"
          data-search-input
          @keyup.enter="load"
          @clear="load"
        >
          <template #prefix>
            <svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
              <circle cx="11" cy="11" r="8" />
              <path d="M21 21l-4.35-4.35" />
            </svg>
          </template>
        </el-input>

        <!-- 小屏分类级联 -->
        <el-cascader
          v-if="!showSidePanel && (catCountRaw.length || userStore.isLoggedIn)"
          v-model="activeCategory"
          :options="categoryCascaderOptions"
          :props="{ expandTrigger: 'hover', checkStrictly: true, emitPath: false }"
          :placeholder="$t('blog.allCategories')"
          clearable
          filterable
          size="small"
          style="width: 160px"
          @change="load"
        />

        <!-- 标签筛选(可输入搜索) -->
        <el-select
          v-if="allTags.length"
          v-model="activeTag"
          :placeholder="$t('blog.tags')"
          clearable
          filterable
          size="small"
          style="width: 140px"
        >
          <el-option v-for="t in allTags" :key="t" :label="'#' + t" :value="t" />
        </el-select>

        <!-- 排序图标 -->
        <el-tooltip :content="sortBy === 'recent' ? $t('blog.sortRecent') : $t('blog.sortViews')" placement="top">
          <button class="sort-icon-btn" @click="toggleSort">
            <svg
              viewBox="0 0 24 24"
              width="10"
              height="10"
              fill="none"
              stroke="currentColor"
              stroke-width="3"
              stroke-linecap="round"
              stroke-linejoin="round"
            >
              <path d="M5 9l7 7 7-7" />
            </svg>
            <span class="sort-label">{{ sortBy === 'recent' ? 'NEW' : 'MOST' }}</span>
          </button>
        </el-tooltip>

        <!-- 筛选后计数 -->
        <span class="blog-stats desktop-hint">{{ filteredList.length }} {{ $t('blog.articlesUnit') }}</span>
      </div>

      <div class="tb-right">
        <button
          v-if="!showSidePanel && userStore.isLoggedIn"
          class="cat-mgr-btn"
          :title="$t('blog.manageCategory')"
          @click="openCategoryDialog('add')"
        >
          <svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
            <path d="M12 5v14M5 12h14" />
          </svg>
        </button>
        <button
          v-if="userStore.isLoggedIn"
          class="write-btn"
          :aria-label="$t('blog.newPost')"
          :title="$t('blog.newPost')"
          @click="router.push('/blog/edit')"
        >
          <svg
            viewBox="0 0 24 24"
            width="16"
            height="16"
            fill="none"
            stroke="currentColor"
            stroke-width="1.8"
            stroke-linecap="round"
            stroke-linejoin="round"
          >
            <path d="M12 20h9" />
            <path d="M16.5 3.5a2.121 2.121 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z" />
          </svg>
          <span class="desktop-hint">{{ $t('blog.newPost') }}</span>
        </button>
      </div>
    </PageToolbar>

    <div class="blog-layout" :class="{ 'no-side': !hasSidePanel }">
      <!-- 大屏左侧分类面板 -->
      <aside v-if="hasSidePanel" class="category-side paper-surface">
        <div class="side-head">
          <span class="side-title">{{ $t('blog.category') }}</span>
          <button v-if="userStore.isLoggedIn" class="side-add-btn" :title="$t('blog.newCategory')" @click="openCategoryDialog('add')">
            <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
              <path d="M12 5v14M5 12h14" />
            </svg>
          </button>
        </div>
        <div class="cat-list">
          <div v-a11y-click class="cat-item" :class="{ active: !activeCategory }" @click="setCategory('')">
            <span class="cat-name">{{ $t('blog.allCategories') }}</span>
            <span class="cat-count">{{ totalCatCount }}</span>
          </div>
          <div
            v-a11y-click
            v-for="node in flatTree"
            :key="node.path"
            class="cat-item"
            :class="{ active: activeCategory === node.path }"
            :style="{ paddingLeft: 10 + node.depth * 16 + 'px' }"
            @click="setCategory(node.path)"
          >
            <span v-a11y-click v-if="node.childCount > 0" class="cat-toggle" @click.stop="toggleExpand(node.path)">
              <svg
                viewBox="0 0 24 24"
                width="10"
                height="10"
                fill="none"
                stroke="currentColor"
                stroke-width="2.5"
                :style="{ transform: expanded[node.path] ? 'rotate(90deg)' : '' }"
              >
                <path d="M9 18l6-6-6-6" />
              </svg>
            </span>
            <span v-else class="cat-toggle-placeholder"></span>
            <span class="cat-name">{{ node.name }}</span>
            <span class="cat-count">{{ countWithChildren(node) }}</span>
            <span v-if="userStore.isLoggedIn && node.id != null" class="cat-ops" @click.stop>
              <el-tooltip :content="$t('blog.editCategory')" placement="top" :show-after="300">
                <el-button size="small" text @click="openCategoryDialog('edit', node)"
                  ><el-icon><Edit /></el-icon
                ></el-button>
              </el-tooltip>
              <el-tooltip :content="$t('blog.deleteCategory')" placement="top" :show-after="300">
                <el-button size="small" text type="danger" @click="openDeleteCategory(node)"
                  ><el-icon><Delete /></el-icon
                ></el-button>
              </el-tooltip>
            </span>
          </div>
        </div>
      </aside>

      <!-- 博客列表 -->
      <div v-loading="loading" class="blog-main">
        <div v-a11y-click v-for="b in filteredList" :key="b.id" class="blog-item card" @click="router.push(`/blog/${b.id}`)">
          <img v-if="b.coverImage" :src="thumbUrl(b.coverImage)" class="blog-cover" :alt="b.title || ''" />
          <div class="blog-info">
            <!-- 第一行:标题+草稿/来源标记 -->
            <div class="blog-title-row" :data-ornament="ornaments?.get(b)">
              <span class="blog-title">{{ b.title }}</span>
              <span v-if="b.status === 'DRAFT'" class="draft-badge">{{ $t('blog.draft') }}</span>
              <span v-if="b.sharedFrom" class="shared-badge">{{ sharedFromText(b.sharedFrom) }}</span>
            </div>
            <!-- 第二行:内容摘要 -->
            <p class="blog-summary">{{ getSummary(b) }}</p>
            <!-- 第三行:分类+标签+元数据合并 -->
            <div class="blog-footer">
              <div class="blog-sub">
                <span v-if="b.category" class="blog-cat">{{ b.category }}</span>
                <span v-if="b.tags" class="blog-tags">
                  <span
                    v-a11y-click
                    v-for="tg in String(b.tags).split(',').filter(Boolean)"
                    :key="tg"
                    class="tag"
                    @click.stop="filterByTag(tg)"
                    >#{{ tg }}</span
                  >
                </span>
              </div>
              <span class="blog-meta">{{ b.viewCount }} {{ $t('blog.views') }} · {{ formatDate(b.createdAt) }}</span>
            </div>
          </div>
          <div v-if="userStore.isLoggedIn && canEdit(b)" class="blog-actions" @click.stop>
            <el-tooltip :content="$t('blog.editPost')" placement="top" :show-after="300">
              <el-button size="small" text @click="router.push(`/blog/edit/${b.id}`)"
                ><el-icon><Edit /></el-icon
              ></el-button>
            </el-tooltip>
            <el-tooltip :content="$t('common.delete')" placement="top" :show-after="300">
              <el-button size="small" text type="danger" @click="onBlogDelete(b)"
                ><el-icon><Delete /></el-icon
              ></el-button>
            </el-tooltip>
          </div>
        </div>
        <div v-if="!loading && !filteredList.length" class="empty-state">
          <el-empty
            :description="
              activeCategory
                ? $t('blog.noPostsInCategory', { cat: activeCategory })
                : userStore.isGuest
                  ? $t('blog.noPublicBlog')
                  : $t('blog.firstHint')
            "
          >
            <button
              v-if="userStore.isLoggedIn"
              class="write-btn"
              :aria-label="$t('blog.newPost')"
              :title="$t('blog.newPost')"
              @click="router.push('/blog/edit')"
            >
              {{ $t('blog.emptyWriteBtn') }}
            </button>
          </el-empty>
        </div>
      </div>
    </div>

    <!-- 分类弹窗 -->
    <el-dialog
      v-model="catDialog.visible"
      :title="catDialog.mode === 'add' ? $t('blog.newCategory') : $t('blog.editCategory')"
      width="360px"
      append-to-body
    >
      <el-form label-position="top">
        <el-form-item :label="$t('blog.parentCategory')">
          <el-cascader
            v-model="catDialog.parentId"
            :options="parentCategoryTree"
            :props="{ expandTrigger: 'hover', checkStrictly: true, emitPath: false }"
            :placeholder="$t('blog.rootCategory')"
            clearable
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item :label="$t('blog.categoryNamePlaceholder')">
          <el-input v-model="catDialog.name" @keyup.enter="saveCategory" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="catDialog.visible = false">{{ $t('common.cancel') }}</el-button>
        <el-button
          type="primary"
          :disabled="!catDialog.name.trim() || catDialog.saving"
          :loading="catDialog.saving"
          @click="saveCategory"
          >{{ $t('common.confirm') }}</el-button
        >
      </template>
    </el-dialog>

    <!-- 删除分类弹窗 -->
    <el-dialog v-model="delCatDialog.visible" :title="$t('blog.deleteCategory')" width="380px" append-to-body>
      <p class="del-cat-name">{{ delCatDialog.name }}</p>
      <p v-if="delCatDialog.blogCount > 0" class="del-cat-hint">{{ $t('blog.deleteCategoryHint') }}</p>
      <el-radio-group v-if="delCatDialog.blogCount > 0" v-model="delCatDialog.mode" class="del-cat-radios">
        <el-radio value="move">{{ $t('blog.moveToAll') }} ({{ delCatDialog.blogCount }})</el-radio>
        <el-radio value="delete">{{ $t('blog.deleteBlogs') }} ({{ delCatDialog.blogCount }})</el-radio>
      </el-radio-group>
      <p v-else class="del-cat-hint">{{ $t('common.confirm') }}{{ $t('blog.deleteCategory') }}?</p>
      <template #footer>
        <el-button @click="delCatDialog.visible = false">{{ $t('common.cancel') }}</el-button>
        <el-button type="danger" :loading="delCatDialog.saving" @click="confirmDeleteCategory">{{ $t('common.confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { useDevice } from '@/composables/useDevice'

import { ref, reactive, computed, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Edit, Delete } from '@element-plus/icons-vue'
import { blogApi } from '@/api'
import { useUserStore } from '@/stores/user'
import { ElMessage, ElMessageBox } from 'element-plus'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import { thumbUrl } from '@/utils/image'
import { formatDate } from '@/utils/datetime'
import { useWarmOrnaments } from '@/composables/useWarmOrnaments'

const { t } = useI18n()
const router = useRouter()
const { isMobile } = useDevice()
const userStore = useUserStore()
const list = ref([])
const ornaments = useWarmOrnaments(list, 'blog', true)
const catCountRaw = ref([])
const activeCategory = ref('')
const activeTag = ref('')
const searchKeyword = ref('')
const sortBy = ref('recent')
const loading = ref(false)
const expanded = ref({})

const canEdit = (b) => !b.readOnly && (userStore.isOwner || b.authorId === userStore.userInfo?.id)

// 亲友圈分享进来的博客:标题旁标来源家庭(圈内称呼优先)
const sharedFromText = (s) => t('audience.sharedFrom', { name: s.alias || s.familyName || '' })

const showSidePanel = ref(window.innerWidth >= 1400)
const onResize = () => {
  showSidePanel.value = window.innerWidth >= 1400
}
window.addEventListener('resize', onResize)
onUnmounted(() => window.removeEventListener('resize', onResize))

// 侧栏实际是否渲染:大屏 + (有分类数据 或 已登录)。无分类且未登录时不渲染侧栏,
// 布局须同步收成单列,否则 blog-main 会落进 grid 空的 220px 首列、博客挤在左侧。
const hasSidePanel = computed(() => showSidePanel.value && (catCountRaw.value.length > 0 || userStore.isLoggedIn))

const getSummary = (b) => {
  if (b.summary) return b.summary
  if (!b.content) return ''
  const text = b.content
    .replace(/[#*`>\-_()![\]]/g, '')
    .replace(/\n+/g, ' ')
    .trim()
  return text.slice(0, 80) + (text.length > 80 ? '...' : '')
}

const allTags = computed(() => {
  const set = new Set()
  for (const b of list.value) {
    if (b.tags)
      String(b.tags)
        .split(',')
        .filter(Boolean)
        .forEach((tg) => set.add(tg))
  }
  return [...set]
})

const filteredList = computed(() => {
  let arr = list.value
  if (activeTag.value) {
    arr = arr.filter((b) => b.tags && String(b.tags).split(',').filter(Boolean).includes(activeTag.value))
  }
  if (sortBy.value === 'views') {
    arr = [...arr].sort((a, b) => (b.viewCount || 0) - (a.viewCount || 0))
  }
  return arr
})

// 后端返回扁平分类树(含 id/name/parentId/path/depth/childCount),前端直接用
const totalCatCount = computed(() => catCountRaw.value.reduce((sum, item) => sum + Number(item.cnt || 0), 0))

// 工具栏分类级联(value=path,checkStrictly 单选任意层级)
const categoryCascaderOptions = computed(() => {
  const byParent = {}
  for (const item of catCountRaw.value) {
    const pid = item.parentId || 0
    if (!byParent[pid]) byParent[pid] = []
    byParent[pid].push(item)
  }
  const build = (parentId) =>
    (byParent[parentId] || []).map((item) => ({
      value: item.path,
      label: item.name,
      children: item.childCount > 0 ? build(item.id) : undefined,
    }))
  return build(0)
})

const toggleSort = () => {
  sortBy.value = sortBy.value === 'recent' ? 'views' : 'recent'
  load()
}

// 父分类级联树(el-cascader options 格式);编辑时排除当前分类及其后代(防环)
const parentCategoryTree = computed(() => {
  const excludeIds = new Set()
  if (catDialog.mode === 'edit' && catDialog.id) {
    excludeIds.add(catDialog.id)
    const collectDescendants = (pid) => {
      for (const item of catCountRaw.value) {
        if (item.parentId === pid) {
          excludeIds.add(item.id)
          collectDescendants(item.id)
        }
      }
    }
    collectDescendants(catDialog.id)
  }
  const byParent = {}
  for (const item of catCountRaw.value) {
    if (item.id == null || excludeIds.has(item.id)) continue
    const pid = item.parentId || 0
    if (!byParent[pid]) byParent[pid] = []
    byParent[pid].push(item)
  }
  const build = (parentId) =>
    (byParent[parentId] || []).map((item) => ({
      value: item.id,
      label: item.name,
      children: item.childCount > 0 ? build(item.id) : undefined,
    }))
  return build(0)
})

// 扁平化分类(含depth),用于侧边栏渲染;折叠的节点隐藏子级
const flatTree = computed(() => {
  const arr = []
  const byParent = {}
  for (const item of catCountRaw.value) {
    const pid = item.parentId || 0
    if (!byParent[pid]) byParent[pid] = []
    byParent[pid].push(item)
  }
  const walk = (parentId, depth) => {
    for (const item of byParent[parentId] || []) {
      arr.push({ ...item, depth })
      if (item.childCount > 0 && expanded.value[item.path]) walk(item.id, depth + 1)
    }
  }
  walk(0, 0)
  return arr
})

// 累加子分类 count
const countWithChildren = (item) => {
  let sum = Number(item.cnt || 0)
  if (item.id == null) return sum
  for (const child of catCountRaw.value) {
    if (child.parentId === item.id) sum += countWithChildren(child)
  }
  return sum
}

const load = async () => {
  loading.value = true
  try {
    const params = { current: 1, size: 50 }
    if (activeCategory.value) params.category = activeCategory.value
    if (searchKeyword.value) params.keyword = searchKeyword.value
    const data = await blogApi.list(params)
    list.value = data.records || []
  } finally {
    loading.value = false
  }
}

const loadCategoryCounts = async () => {
  try {
    catCountRaw.value = (await blogApi.categoryCounts()) || []
  } catch (e) {}
}

const setCategory = (c) => {
  activeCategory.value = c
  load()
}

const filterByTag = (tg) => {
  activeTag.value = activeTag.value === tg ? '' : tg
}

const toggleExpand = (path) => {
  expanded.value[path] = !expanded.value[path]
}

const catDialog = reactive({ visible: false, mode: 'add', id: null, name: '', parentId: null, oldPath: '', saving: false })
const openCategoryDialog = (mode, node = null) => {
  catDialog.mode = mode
  if (mode === 'edit' && node) {
    catDialog.id = node.id
    catDialog.name = node.name
    catDialog.parentId = node.parentId
    catDialog.oldPath = node.path
  } else {
    catDialog.id = null
    catDialog.name = ''
    catDialog.parentId = null
    catDialog.oldPath = ''
  }
  catDialog.visible = true
}
const saveCategory = async () => {
  const partName = catDialog.name.trim()
  if (!partName || catDialog.saving) return
  catDialog.saving = true
  try {
    if (catDialog.mode === 'add') {
      await blogApi.addCategory(partName, catDialog.parentId)
    } else {
      await blogApi.renameCategory(catDialog.id, partName, catDialog.parentId)
    }
    ElMessage.success(t('common.saveSuccess'))
    catDialog.visible = false
    await loadCategoryCounts()
    if (catDialog.mode === 'edit' && activeCategory.value === catDialog.oldPath) {
      // 选中态保持,路径可能变了,loadCategoryCounts 后路径已更新
      load()
    }
  } catch (e) {
    ElMessage.error(e.message || 'Failed')
  } finally {
    catDialog.saving = false
  }
}

const delCatDialog = reactive({ visible: false, id: null, name: '', path: '', blogCount: 0, mode: 'move', saving: false })
const openDeleteCategory = async (node) => {
  delCatDialog.id = node.id
  delCatDialog.name = node.name
  delCatDialog.path = node.path
  delCatDialog.blogCount = countWithChildren(node)
  delCatDialog.mode = 'move'
  delCatDialog.visible = true
}
const confirmDeleteCategory = async () => {
  if (delCatDialog.saving) return
  delCatDialog.saving = true
  try {
    await blogApi.deleteCategory(delCatDialog.id, delCatDialog.mode)
    ElMessage.success(t('common.deleted'))
    delCatDialog.visible = false
    if (activeCategory.value === delCatDialog.path) activeCategory.value = ''
    await loadCategoryCounts()
    await load()
  } catch (e) {
    ElMessage.error(e.message || 'Failed')
  } finally {
    delCatDialog.saving = false
  }
}

const onBlogDelete = async (b) => {
  try {
    await ElMessageBox.confirm(t('blog.deleteConfirm'), {
      type: 'warning',
      confirmButtonText: t('common.delete'),
      cancelButtonText: t('common.cancel'),
      closeOnClickModal: true,
    })
    await blogApi.delete(b.id)
    ElMessage.success(t('common.deleted'))
    await load()
    await loadCategoryCounts()
  } catch (e) {
    if (e !== 'cancel') ElMessage.error(e.message || 'Failed')
  }
}

onMounted(() => {
  loadCategoryCounts()
  load()
})
</script>

<style scoped>
/* ========== 工具栏(全局 .page-toolbar 补充) ========== */
.blog-stats {
  font-size: 12px;
  color: var(--color-text-secondary);
  opacity: 0.7;
  white-space: nowrap;
}

.sort-icon-btn {
  height: 24px;
  width: 56px;
  border: none;
  background: transparent;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 2px;
  font-size: 11px;
  font-weight: 700;
  color: var(--color-text-secondary);
  transition: color 0.2s;
}
.sort-icon-btn:hover {
  color: var(--color-accent, var(--color-brand));
}
html.dark .sort-icon-btn:hover {
  color: var(--color-brand);
}
.sort-label {
  letter-spacing: 0.5px;
}

.cat-mgr-btn {
  width: 32px;
  height: 32px;
  border: none;
  background: rgba(var(--color-brand-rgb), 0.06);
  border-radius: 10px;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--color-text-secondary);
  transition:
    background 0.2s,
    color 0.2s;
}
.cat-mgr-btn:hover {
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--color-accent, var(--color-brand));
}
html.dark .cat-mgr-btn {
  background: rgba(var(--color-brand-rgb), 0.08);
}
html.dark .cat-mgr-btn:hover {
  background: rgba(var(--color-brand-rgb), 0.15);
  color: var(--color-brand);
}

/* ========== 布局 ========== */
.blog-layout {
  display: grid;
  grid-template-columns: 220px 1fr;
  gap: 20px;
}
.blog-layout.no-side {
  grid-template-columns: 1fr;
}

/* ========== 左侧分类面板 ========== */
.category-side {
  background-color: rgba(255, 255, 255, 0.45);
  backdrop-filter: blur(24px) saturate(1.2);
  -webkit-backdrop-filter: blur(24px) saturate(1.2);
  border-radius: 14px;
  box-shadow: 0 2px 12px rgba(58, 46, 34, 0.06);
  padding: 12px 10px;
  height: fit-content;
  position: sticky;
  top: 42px;
  border: 1px solid rgba(255, 255, 255, 0.4);
  max-height: calc(100vh - 120px);
  display: flex;
  flex-direction: column;
}
html.dark .category-side {
  background-color: rgba(var(--color-card-rgb), 0.45);
  border-color: rgba(255, 255, 255, 0.08);
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.15);
}
.side-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
  padding: 0 6px;
  flex-shrink: 0;
}
.side-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.side-add-btn {
  width: 32px;
  height: 32px;
  border: none;
  background: rgba(var(--color-brand-rgb), 0.08);
  border-radius: 8px;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--color-text-secondary);
  transition:
    background 0.2s,
    color 0.2s,
    transform 0.2s;
}
.side-add-btn:hover {
  background: rgba(var(--color-brand-rgb), 0.15);
  color: var(--color-accent, var(--color-brand));
  transform: scale(1.1);
}
html.dark .side-add-btn {
  background: rgba(var(--color-brand-rgb), 0.1);
}
html.dark .side-add-btn:hover {
  background: rgba(var(--color-brand-rgb), 0.18);
  color: var(--color-brand);
}

.cat-list {
  flex: 1;
  overflow-y: auto;
  min-height: 0;
}

.cat-item {
  padding: 8px 10px;
  border-radius: 8px;
  cursor: pointer;
  font-size: 14px;
  color: var(--color-text);
  transition:
    background 0.2s ease,
    color 0.2s ease;
  display: flex;
  align-items: center;
  gap: 4px;
  position: relative;
  margin-bottom: 2px;
}
.cat-item:hover {
  background: rgba(var(--color-brand-rgb), 0.06);
}
html.dark .cat-item:hover {
  background: rgba(var(--color-brand-rgb), 0.08);
}

.cat-item.active {
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--color-accent, var(--color-brand));
  font-weight: 600;
}
.cat-item.active::before {
  content: '';
  position: absolute;
  left: 0;
  top: 6px;
  bottom: 6px;
  width: 3px;
  border-radius: 2px;
  background: var(--color-accent, var(--color-brand));
}
html.dark .cat-item.active {
  background: rgba(var(--color-brand-rgb), 0.15);
  color: var(--color-brand);
}
html.dark .cat-item.active::before {
  background: var(--color-brand);
}

.cat-toggle {
  width: 16px;
  height: 16px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  color: var(--color-text-secondary);
  cursor: pointer;
}
.cat-toggle svg {
  transition: transform 0.2s;
}
.cat-toggle-placeholder {
  width: 16px;
  flex-shrink: 0;
}

.cat-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
}
.cat-count {
  font-size: 11px;
  color: var(--color-text-secondary);
  opacity: 0.6;
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
}
.cat-ops {
  display: none;
  gap: 2px;
  flex-shrink: 0;
}
.cat-ops :deep(.el-button) {
  padding: 5px 6px;
}
.cat-ops :deep(.el-button + .el-button) {
  margin-left: 4px;
}
.cat-item:hover .cat-ops {
  display: flex;
}
.cat-item:hover .cat-count {
  display: none;
}

/* ========== 博客卡片 ========== */
.blog-main {
  min-width: 0;
}
.blog-item {
  display: flex;
  gap: 16px;
  margin-bottom: 14px;
  cursor: pointer;
  padding: 18px 20px;
  border-radius: 14px;
  position: relative;
  min-height: 90px;
  transition:
    transform 0.25s ease,
    box-shadow 0.25s ease;
}
.blog-item:hover {
  transform: translateY(-3px);
  box-shadow: 0 8px 28px rgba(58, 46, 34, 0.12);
}
html.dark .blog-item:hover {
  box-shadow: 0 8px 28px rgba(0, 0, 0, 0.3);
}

.blog-cover {
  width: 120px;
  height: 80px;
  object-fit: cover;
  object-position: center;
  border-radius: 10px;
  flex-shrink: 0;
}

.blog-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

/* 第一行:标题 */
.blog-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.blog-title {
  font-size: 16px;
  font-weight: 600;
  line-height: 1.5;
  color: var(--color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.draft-badge {
  flex-shrink: 0;
  font-size: 11px;
  padding: 1px 8px;
  border-radius: 6px;
  background: rgba(138, 109, 59, 0.12);
  color: #8a6d3b;
  font-weight: 500;
}
html.dark .draft-badge {
  background: rgba(var(--color-brand-rgb), 0.15);
  color: #d4b86a;
}
/* 亲友圈分享来的博客:来源家庭角标(与草稿徽标同尺寸,主色系区分) */
.shared-badge {
  flex-shrink: 0;
  font-size: 11px;
  padding: 1px 8px;
  border-radius: 6px;
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--color-accent);
  font-weight: 500;
}

/* 第二行:摘要 */
.blog-summary {
  font-size: 13px;
  color: var(--color-text-secondary);
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 70%;
}

/* 第三行:分类+标签+元数据合并一行 */
.blog-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 2px;
}
.blog-sub {
  display: flex;
  gap: 6px;
  flex-wrap: nowrap;
  align-items: center;
  overflow: hidden;
}
.blog-cat {
  background: rgba(var(--color-brand-rgb), 0.1);
  border: 1px solid rgba(var(--color-brand-rgb), 0.15);
  color: var(--color-accent, var(--color-brand));
  padding: 2px 8px;
  border-radius: 8px;
  font-size: 12px;
  line-height: 1.4;
  backdrop-filter: blur(8px);
  flex-shrink: 0;
}
html.dark .blog-cat {
  background: rgba(var(--color-brand-rgb), 0.15);
  border-color: rgba(var(--color-brand-rgb), 0.2);
  color: var(--color-brand);
}

.blog-tags {
  display: flex;
  gap: 4px;
  flex-wrap: nowrap;
  overflow: hidden;
}
.blog-tags .tag {
  background: rgba(var(--color-brand-rgb), 0.06);
  border: 1px solid rgba(var(--color-brand-rgb), 0.1);
  color: var(--color-text-secondary);
  padding: 2px 7px;
  border-radius: 8px;
  font-size: 12px;
  line-height: 1.4;
  backdrop-filter: blur(8px);
  cursor: pointer;
  transition:
    background 0.15s,
    color 0.15s;
  white-space: nowrap;
  flex-shrink: 0;
}
.blog-tags .tag:hover {
  background: rgba(var(--color-brand-rgb), 0.15);
  color: var(--color-accent, var(--color-brand));
}
html.dark .blog-tags .tag {
  background: rgba(var(--color-brand-rgb), 0.1);
  border-color: rgba(var(--color-brand-rgb), 0.12);
  color: rgba(232, 220, 200, 0.6);
}
html.dark .blog-tags .tag:hover {
  background: rgba(var(--color-brand-rgb), 0.18);
  color: var(--color-brand);
}

.blog-meta {
  font-size: 11px;
  color: var(--color-text-secondary);
  opacity: 0.6;
  line-height: 1.4;
  white-space: nowrap;
  flex-shrink: 0;
}

/* hover 快捷操作按钮 */
.blog-actions {
  position: absolute;
  top: 12px;
  right: 14px;
  display: flex;
  gap: 2px;
  opacity: 0;
  transition: opacity 0.2s;
}
.blog-actions :deep(.el-button) {
  padding: 5px 6px;
}
.blog-actions :deep(.el-button + .el-button) {
  margin-left: 4px;
}
.blog-item:hover .blog-actions {
  opacity: 1;
}

/* 空状态 */
.empty-state {
  padding: 48px 0;
}

/* 暖居主题:杂志式瀑布流(竖版卡片,封面置顶,多列 masonry) */
html.theme-warm .blog-main {
  column-count: 2;
  column-gap: 16px;
}
html.theme-warm .blog-item {
  display: flex;
  flex-direction: column;
  gap: 0;
  padding: 0;
  margin-bottom: 16px;
  break-inside: avoid;
  page-break-inside: avoid;
  overflow: hidden;
  border-radius: 16px;
}
html.theme-warm .blog-cover {
  width: 100%;
  height: auto;
  aspect-ratio: 16 / 9;
  object-fit: cover;
  border-radius: 0;
  margin: 0;
}
html.theme-warm .blog-info {
  padding: 14px 18px 16px;
  gap: 6px;
}
html.theme-warm .blog-title {
  white-space: normal;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
html.theme-warm .blog-summary {
  white-space: normal;
  max-width: 100%;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
html.theme-warm .blog-item:hover {
  transform: translateY(-3px);
}

/* 删除分类弹窗 */
.del-cat-name {
  font-weight: 600;
  font-size: 15px;
  color: var(--color-primary);
  margin-bottom: 8px;
}
.del-cat-hint {
  font-size: 13px;
  color: var(--color-text-secondary);
  line-height: 1.5;
}
.del-cat-radios {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 12px;
}

@media (max-width: 768px) {
  html.theme-warm .blog-main {
    column-count: 1;
  }
  .empty-state {
    padding: 0;
  }
  .tb-right .write-btn {
    width: 34px;
    height: 34px;
    padding: 0;
    justify-content: center;
  }
  .blog-filters :deep(.el-cascader) {
    width: 80px !important;
  }
  .blog-cover {
    width: 90px;
    height: 64px;
  }
  .blog-actions {
    opacity: 1;
  }
  .blog-item {
    padding: 12px;
  }
  .blog-title {
    font-size: 15px;
  }
  .blog-meta {
    font-size: 12px;
  }
  .blog-footer {
    flex-direction: column;
    align-items: flex-start;
    gap: 4px;
  }
}
</style>
