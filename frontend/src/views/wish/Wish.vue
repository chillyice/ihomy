<!-- 愿望单页:家庭共享愿望,可标记实现/放弃,附分类标签与提出人 -->
<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('wish.title') }]" />

    <PageToolbar>
      <div class="tb-right">
        <el-button v-if="userStore.isLoggedIn" type="primary" @click="openEditor()">{{ $t('wish.add') }}</el-button>
      </div>
    </PageToolbar>

    <el-tabs v-model="filter">
      <el-tab-pane :label="$t('more.all')" name="all" />
      <el-tab-pane :label="$t('wish.pending')" name="open" />
      <el-tab-pane :label="$t('wish.achieved')" name="done" />
    </el-tabs>

    <div v-loading="loading">
      <div v-if="filtered.length" class="wish-grid">
        <div
          v-for="(w, i) in filtered"
          :key="w.id"
          class="wish-card card anim-rise paper-surface"
          :style="{ '--i': i }"
          :class="'st' + (w.status === 'ACHIEVED' ? 1 : w.status === 'ABANDONED' ? 2 : 0)"
        >
          <div class="wish-top">
            <span class="wish-title">{{ w.title }}</span>
            <el-tag :type="statusTag(w.status)" size="small">{{ statusText(w.status) }}</el-tag>
          </div>
          <!-- 亲友圈分享进来的愿望:标来源家庭,只能看不能改 -->
          <div v-if="w.sharedFrom" class="wish-shared">
            <el-icon><Share /></el-icon>
            <span>{{ sharedFromText(w.sharedFrom) }}</span>
          </div>
          <div v-if="w.sourceType" class="wish-source">
            <el-tag v-a11y-click size="small" effect="plain" class="wish-source-tag" @click="goSource(w)">
              {{ $t('wish.fromSource', { source: dictText(t, 'wishSource', w.sourceType) }) }}
            </el-tag>
            <span v-if="w.sourceTitle" class="wish-source-title">{{ w.sourceTitle }}</span>
          </div>
          <div v-if="w.reason" class="wish-reason">{{ w.reason }}</div>
          <div v-if="w.category" class="wish-cats">
            <el-tag v-for="c in w.category.split(',')" :key="c" size="small" effect="plain">{{ c }}</el-tag>
          </div>
          <div class="wish-meta">
            <span>{{ $t('wish.requested', { name: w.requesterName }) }}</span>
            <span v-if="w.status === 'ACHIEVED' && w.achievedAt">{{ $t('wish.achievedAt', { date: w.achievedAt.slice(0, 10) }) }}</span>
            <span v-else>{{ w.createdAt.slice(0, 10) }}</span>
          </div>
          <div v-if="userStore.isLoggedIn && !w.readOnly" class="wish-actions">
            <el-button v-if="w.status === 'PENDING'" size="small" type="success" plain @click="onSetStatus(w, 'ACHIEVED')">{{
              $t('wish.achieved')
            }}</el-button>
            <el-button v-if="w.status === 'PENDING'" size="small" type="info" plain @click="onSetStatus(w, 'ABANDONED')">{{
              $t('wish.abandon')
            }}</el-button>
            <el-button v-if="w.status !== 'PENDING'" size="small" @click="onSetStatus(w, 'PENDING')">{{ $t('wish.restore') }}</el-button>
            <el-tooltip v-if="w.visibility === 'CIRCLE'" :content="$t('audience.label')" placement="top" :show-after="300">
              <el-button size="small" text @click="openShare(w)"
                ><el-icon><Share /></el-icon
              ></el-button>
            </el-tooltip>
            <el-tooltip :content="$t('common.edit')" placement="top" :show-after="300">
              <el-button size="small" text @click="openEditor(w)"
                ><el-icon><Edit /></el-icon
              ></el-button>
            </el-tooltip>
            <el-tooltip :content="$t('common.delete')" placement="top" :show-after="300">
              <el-button size="small" text type="danger" @click="onDelete(w)"
                ><el-icon><Delete /></el-icon
              ></el-button>
            </el-tooltip>
          </div>
        </div>
      </div>
      <div v-else-if="loadError" style="padding: 20px 0; text-align: center; color: var(--color-text-secondary)">
        {{ $t('common.loadFailed') }} <el-button text size="small" @click="load">{{ $t('common.retry') }}</el-button>
      </div>
      <el-empty v-else :description="$t('wish.noData')" />
    </div>

    <el-dialog
      v-model="editor.visible"
      append-to-body
      :title="editor.form.id ? $t('wish.edit') : $t('wish.add')"
      width="440px"
      :close-on-click-modal="!saving"
      :close-on-press-escape="!saving"
      :show-close="!saving"
    >
      <el-form :model="editor.form" label-position="top" :disabled="saving">
        <el-form-item :label="$t('wish.name')">
          <el-input v-model="editor.form.title" :maxlength="100" :placeholder="$t('wish.titlePlaceholder')" />
        </el-form-item>
        <el-form-item :label="$t('wish.reason')">
          <el-input v-model="editor.form.reason" :maxlength="500" type="textarea" :rows="2" :placeholder="$t('wish.reasonPlaceholder')" />
        </el-form-item>
        <el-form-item
          :label="$t('wish.category')"
          @input.capture="editor.pending = $event.target.value"
          @keydown.esc.capture="editor.pending = ''"
        >
          <el-select
            :model-value="editor.cats"
            :reserve-keyword="false"
            @update:model-value="updateCategories"
            @blur="acceptCategory"
            multiple
            filterable
            allow-create
            default-first-option
            :placeholder="$t('wish.categoryPlaceholder')"
            style="width: 100%"
          >
            <el-option v-for="c in CATEGORIES" :key="c" :label="c" :value="c" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('visibility.label')">
          <VisibilityPicker v-model="editor.form.visibility" :options="visibilityOptions" />
        </el-form-item>
        <div v-if="needsAudience(editor.form.visibility)" v-loading="!editorAudience.loaded" class="editor-audience">
          <AudiencePicker
            v-if="editorAudience.canShare"
            v-model="editorAudience.selected"
            :families="editorAudience.families"
            :disabled="saving"
          />
          <p v-else class="audience-tip">{{ $t('audience.canShareFalse') }}</p>
        </div>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="editor.visible = false">{{ $t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" :disabled="awaitingAudience" @click="onSave">{{ $t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 分享范围:不选圈 = 只给自家人 -->
    <el-dialog v-model="share.visible" append-to-body :title="$t('audience.label')" width="420px">
      <div v-loading="share.loading">
        <AudiencePicker v-if="audience.canShare" v-model="audience.selected" :families="audience.families" />
        <p v-else class="audience-tip">{{ $t('audience.canShareFalse') }}</p>
      </div>
      <template #footer>
        <el-button @click="share.visible = false">{{ $t('common.cancel') }}</el-button>
        <el-button type="primary" :disabled="!audience.loaded || !audience.canShare" @click="onShareSave">{{
          $t('common.save')
        }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
// 愿望单:愿望卡片网格 + 状态 tab;标记实现/放弃走 PUT status
import { takeDraft } from '@/native/shortcutDraft'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Edit, Delete, Share } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { wishApi, audienceApi } from '@/api'
import { useUserStore } from '@/stores/user'
import { useAppStore } from '@/stores/app'
import { useAudience } from '@/composables/useAudience'
import { dictText } from '@/utils/dict'
import { WISH_CATEGORIES, wishCategories, wishSourceRoute } from '@/utils/wish'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import AudiencePicker from '@/components/common/AudiencePicker.vue'
import VisibilityPicker from '@/components/common/VisibilityPicker.vue'
import { visibilityOptions as buildVisibilityOptions, needsAudience } from '@/utils/visibility'

const { t } = useI18n()
const router = useRouter()
const userStore = useUserStore()
const appStore = useAppStore()

const CATEGORIES = WISH_CATEGORIES

const loading = ref(false)
const loadError = ref(false)
const saving = ref(false)
const list = ref([])
const filter = ref('all')
const editor = reactive({ visible: false, form: {}, cats: [], pending: '' })
function updateCategories(values) {
  editor.cats = wishCategories(values)
  editor.pending = ''
}
function acceptCategory() {
  if (editor.pending) updateCategories([...editor.cats, editor.pending])
}
// 可见范围四档(顺序:公开 > 亲友圈 > 家庭 > 私密)
const visibilityOptions = computed(() => buildVisibilityOptions(t))

const statusText = (s) => dictText(t, 'wishStatus', s)
const statusTag = (s) => ({ PENDING: '', ACHIEVED: 'success', ABANDONED: 'info' })[s] || 'info'

// 被分享进来的愿望:标题下标注来源家庭(圈内称呼优先)
const sharedFromText = (s) => t('audience.sharedFrom', { name: s.alias || s.familyName || '' })

// 分享范围:面板打开时才读该愿望已分享的圈,取消保存不改动
const share = reactive({ visible: false, id: null, loading: false })
const { state: audience, load: loadAudience } = useAudience('wish')
// 编辑弹窗里的「亲友圈」家庭选择(与分享弹窗分开,避免互相覆盖)
const { state: editorAudience, load: loadEditorAudience } = useAudience('wish')
const awaitingAudience = computed(() => needsAudience(editor.form.visibility) && !editorAudience.loaded)
const openShare = async (w) => {
  share.id = w.id
  share.visible = true
  share.loading = true
  try {
    await loadAudience(w.id)
  } finally {
    share.loading = !audience.loaded
  }
}
const onShareSave = async () => {
  if (!audience.loaded || !audience.canShare) return
  share.visible = false
  if (!share.id) return
  try {
    const res = await audienceApi.save('wish', share.id, [...audience.selected])
    if (audience.selected.length && res?.targetCount === 0) ElMessage.info(t('audience.noTarget'))
    else ElMessage.success(t('common.saved'))
  } catch {
    /* 请求层已提示 */
  }
}

// 来源标签回跳:放映厅回该作品详情,其余回来源页;来源被删也保留标签(标题是快照)
const goSource = (w) => {
  const to = wishSourceRoute(w.sourceType, w.sourceId)
  if (to) router.push(to)
}

const filtered = computed(() => {
  if (filter.value === 'all') return list.value
  return list.value.filter((w) => (filter.value === 'done' ? w.status === 'ACHIEVED' : w.status === 'PENDING'))
})

const load = async () => {
  loading.value = true
  loadError.value = false
  try {
    list.value = await wishApi.list()
  } catch (e) {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

const openEditor = (w) => {
  if (saving.value) return
  editor.visible = true
  editor.form = w
    ? { id: w.id, title: w.title, reason: w.reason || '', category: w.category || '', visibility: w.visibility || 'FAMILY' }
    : { id: null, title: '', reason: '', category: '', visibility: 'FAMILY' }
  updateCategories([editor.form.category])
  // 新建套家庭默认分享家庭;编辑读已有的分享家庭
  loadEditorAudience(w?.id ?? null, 'wish', { applyDefaults: !w })
}

const onSave = async () => {
  if (saving.value || awaitingAudience.value) return
  const title = editor.form.title?.trim()
  if (!title) return ElMessage.warning(t('wish.titleRequired'))
  acceptCategory()
  const { id, ...data } = editor.form
  data.title = title
  data.reason = data.reason.trim()
  data.category = editor.cats.join(',')
  if (title.length > 100 || data.reason.length > 500 || data.category.length > 50) return ElMessage.warning(t('device.wishLimits'))

  // 内容保存和分享范围是两次请求，按点击时的同一个账号、愿望和选择提交。
  const generation = appStore.generation
  const picked =
    editorAudience.loaded && editorAudience.canShare ? (needsAudience(data.visibility) ? [...editorAudience.selected] : []) : null
  saving.value = true
  try {
    let wishId = id
    if (id) await wishApi.update(id, data)
    else {
      const created = await wishApi.create(data)
      wishId = created?.id
    }
    if (generation !== appStore.generation) return
    let notice = null
    if (wishId && picked !== null) {
      try {
        const res = await audienceApi.save('wish', wishId, picked)
        if (picked.length && res?.targetCount === 0) notice = 'audience.noTarget'
      } catch {
        notice = 'audience.saveFailed'
      }
    }
    if (generation !== appStore.generation) return
    if (notice) ElMessage.warning(t(notice))
    else ElMessage.success(t('common.success'))
    editor.visible = false
    await load()
  } finally {
    saving.value = false
  }
}
const onSetStatus = async (w, status) => {
  await wishApi.update(w.id, { status })
  ElMessage.success(status === 'ACHIEVED' ? t('wish.achievedMsg') : status === 'ABANDONED' ? t('wish.abandonedMsg') : t('wish.restoredMsg'))
  await load()
}

const onDelete = async (w) => {
  await ElMessageBox.confirm(t('wish.deleteConfirm', { title: w.title }), t('common.deleteConfirm'), {
    type: 'warning',
    closeOnClickModal: true,
  })
  await wishApi.remove(w.id)
  ElMessage.success(t('common.deleted'))
  await load()
}

const route = useRoute()
watch(
  () => [route.query.shopping, userStore.isLoggedIn],
  ([shopping, logged]) => {
    if (shopping !== '1' || !logged) return
    const query = { ...route.query }
    delete query.shopping
    router.replace({ path: route.path, query })
    if (editor.visible) return
    openEditor()
    editor.form.title = takeDraft('/wish')
    editor.cats = [t('device.shopping')]
  },
  { immediate: true },
)
onMounted(load)
</script>

<style scoped>
/* 愿望卡片网格:状态/理由/分类/操作 */
.wish-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 14px;
}
.wish-card {
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.wish-card.st1 {
  opacity: 0.65;
}
.wish-card.st1 .wish-title {
  text-decoration: line-through;
}
.wish-card.st2 {
  opacity: 0.45;
}
.wish-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}
.wish-title {
  font-weight: 600;
}
.wish-reason {
  color: var(--color-text-secondary);
  font-size: 13px;
}
/* 亲友圈分享来的愿望:来源家庭标签 */
.wish-shared {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  color: var(--color-accent);
}
.audience-tip {
  margin: 0;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.editor-audience {
  margin: 0 0 16px;
  padding: 12px 14px;
  border: 1px solid var(--color-border);
  border-radius: 12px;
}
.wish-source {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.wish-source-tag {
  cursor: pointer;
}
.wish-source-title {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.wish-cats {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.wish-meta {
  color: var(--color-text-secondary);
  font-size: 12px;
  display: flex;
  justify-content: space-between;
}
.wish-actions {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.wish-actions :deep(.el-button.is-text) {
  padding: 5px 6px;
}
.wish-actions :deep(.el-button.is-text + .el-button.is-text) {
  margin-left: 4px;
}

@media (max-width: 768px) {
  .wish-actions .el-button {
    flex: 1;
    min-width: 60px;
  }
  .wish-meta {
    flex-direction: column;
    gap: 4px;
  }
}
</style>
