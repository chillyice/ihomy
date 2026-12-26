<!-- 博客编辑页:新增/编辑共用,含标题、封面上传、正文、状态与可见范围 -->
<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('blog.title'), to: '/blog' }, { label: isEdit ? $t('blog.editPost') : $t('blog.newPost') }]" />
    <div v-loading="fetching" class="card">
      <div v-if="loadError" class="editor-retry" role="alert">
        <span>{{ $t('common.loadFailed') }}</span>
        <el-button @click="loadEditor">{{ $t('common.retry') }}</el-button>
      </div>
      <el-form v-else :model="form" :disabled="loading || fetching" label-position="top">
        <el-form-item :label="$t('common.title')">
          <el-input v-model="form.title" :placeholder="$t('blog.titlePlaceholder')" />
        </el-form-item>
        <el-form-item :label="$t('blog.coverImage')">
          <div class="cover-uploader">
            <div
              class="cover-box"
              v-loading="coverBusy"
              :element-loading-text="aiCoverLoading ? $t('blog.aiCoverGenerating') : $t('common.loading')"
            >
              <el-upload :disabled="coverBusy || fetching || loading" :show-file-list="false" :before-upload="onUpload" accept="image/*">
                <img v-if="form.coverImage" :src="form.coverImage" class="cover-preview" :alt="$t('blog.coverImage')" />
                <div v-else class="cover-uploader-btn">{{ $t('blog.uploadCover') }}</div>
              </el-upload>
            </div>
            <!-- AI 生图:按标题+正文出横版封面,生成期间上传区显示加载态 -->
            <el-tooltip v-if="aiCover.available" :content="$t('blog.aiCover')" placement="top" :show-after="300">
              <el-button
                class="ai-cover-btn"
                :disabled="uploadingCover || fetching || loading"
                :loading="aiCoverLoading"
                :aria-label="$t('blog.aiCover')"
                circle
                @click="generateCover"
              >
                <el-icon v-if="!aiCoverLoading"><MagicStick /></el-icon>
              </el-button>
            </el-tooltip>
            <el-button
              v-if="form.coverImage"
              :disabled="coverBusy || fetching || loading"
              link
              type="danger"
              @click="form.coverImage = ''"
              >{{ $t('common.remove') }}</el-button
            >
          </div>
        </el-form-item>
        <el-form-item :label="$t('blog.contentMarkdown')">
          <el-input v-model="form.content" type="textarea" :rows="14" :placeholder="$t('blog.markdownHint')" />
        </el-form-item>
        <el-form-item :label="$t('blog.category')">
          <div class="category-row">
            <el-cascader
              v-model="form.category"
              :options="categoryChoices.articles"
              :props="{ expandTrigger: 'hover', checkStrictly: true, emitPath: false }"
              :placeholder="$t('blog.categoryPlaceholder')"
              clearable
              filterable
              style="flex: 1"
            />
            <el-button @click="openNewCatDialog">+ {{ $t('blog.newCategory') }}</el-button>
          </div>
        </el-form-item>
        <el-form-item :label="$t('blog.status')">
          <el-radio-group v-model="form.status">
            <el-radio value="DRAFT">{{ $t('blog.draft') }}</el-radio>
            <el-radio value="PUBLISHED">{{ $t('blog.publish') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="$t('blog.visibility')">
          <VisibilityPicker v-model="form.visibility" :options="visibilityOptions" />
        </el-form-item>
        <div v-if="form.status === 'PUBLISHED' && needsAudience(form.visibility)" class="editor-audience">
          <AudiencePicker v-if="audience.canShare" v-model="audience.selected" :families="audience.families" />
          <p v-else class="audience-tip">{{ $t('audience.canShareFalse') }}</p>
        </div>
        <div class="form-footer">
          <el-button
            type="primary"
            :disabled="coverBusy || fetching || savingCategory || !audience.loaded"
            :loading="loading"
            @click="onSave"
            >{{ $t('common.save') }}</el-button
          >
        </div>
      </el-form>
    </div>

    <!-- 新建分类对话框 -->
    <el-dialog v-model="showCategoryDialog" :title="$t('blog.newCategory')" width="380px" append-to-body>
      <el-form label-position="top">
        <el-form-item :label="$t('blog.parentCategory')">
          <el-cascader
            v-model="newCatParent"
            :options="categoryChoices.parents"
            :props="{ expandTrigger: 'hover', checkStrictly: true, emitPath: false }"
            :placeholder="$t('blog.rootCategory')"
            clearable
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item :label="$t('blog.categoryNamePlaceholder')">
          <el-input v-model="newCatName" @keyup.enter="addCategory" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCategoryDialog = false">{{ $t('common.cancel') }}</el-button>
        <el-button type="primary" :disabled="!newCatName.trim() || savingCategory" :loading="savingCategory" @click="addCategory">{{
          $t('common.confirm')
        }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { blogApi, audienceApi, fileApi } from '@/api'
import { useAudience } from '@/composables/useAudience'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { MagicStick } from '@element-plus/icons-vue'
import Breadcrumb from '@/components/Breadcrumb.vue'
import VisibilityPicker from '@/components/common/VisibilityPicker.vue'
import AudiencePicker from '@/components/common/AudiencePicker.vue'
import { visibilityOptions as buildVisibilityOptions, needsAudience } from '@/utils/visibility'
import { addBlogCategory, blogCategoryChoices } from '@/utils/blogCategories'
import { recordDoing } from '@/utils/lastDoing'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
// 路由带 id 即为编辑模式,否则是新增
const isEdit = computed(() => !!route.params.id)
const loading = ref(false)
const fetching = ref(isEdit.value)
const loadError = ref(false)
// 分享范围:仅已发布内容可分享(草稿在接收方列表里也不会出现)
const { state: audience, load: loadAudience } = useAudience('blog')

const form = reactive({ title: '', content: '', coverImage: '', category: '', status: 'PUBLISHED', visibility: 'FAMILY' })
// 可见范围四档(共用选择器与文案,顺序:公开 > 亲友圈 > 家庭 > 私密)
const visibilityOptions = computed(() => buildVisibilityOptions(t))
const categories = ref([])
const legacyCategory = ref(null)
const showCategoryDialog = ref(false)
const newCatName = ref('')
const newCatParent = ref(null)
const savingCategory = ref(false)
// AI 封面:家庭开关开启且图片模型可用时才显示生图入口
const aiCover = reactive({ enabled: false, available: false })
const aiCoverLoading = ref(false)
const uploadingCover = ref(false)
const coverBusy = computed(() => aiCoverLoading.value || uploadingCover.value)

const categoryChoices = computed(() => blogCategoryChoices(categories.value, legacyCategory.value))

const openNewCatDialog = () => {
  newCatName.value = ''
  newCatParent.value = null
  showCategoryDialog.value = true
}

// 拉取家庭已有分类
const loadCategories = async () => {
  try {
    categories.value = (await blogApi.categories()) || []
  } catch (e) {}
  // 编辑回填的分类不在分类表中(旧数据):记录为顶级选项,cascader 对不上的值显示空白
  if (form.category && !categories.value.some((c) => c.path === form.category)) legacyCategory.value = form.category
}

// 新建分类:加入下拉列表并选中
const addCategory = async () => {
  const name = newCatName.value.trim()
  if (!name || savingCategory.value) return
  savingCategory.value = true
  try {
    form.category = await addBlogCategory(blogApi, categories.value, name, newCatParent.value)
    showCategoryDialog.value = false
    await loadCategories()
  } catch (e) {
    ElMessage.error(e.message || 'Failed')
  } finally {
    savingCategory.value = false
  }
}

// 封面图片上传:回填 URL 到表单,返回 false 阻止 el-upload 默认提交
const onUpload = async (file) => {
  if (coverBusy.value || loading.value || fetching.value || loadError.value) return false
  uploadingCover.value = true
  try {
    const data = await fileApi.upload(file)
    if (data?.url) form.coverImage = data.url
  } catch {
    // 上传失败保留原封面，错误由请求拦截器提示。
  } finally {
    uploadingCover.value = false
  }
  return false
}

// AI 封面配置状态:失败时静默,不显示入口(不阻塞编辑)
const loadAiCover = async () => {
  try {
    Object.assign(aiCover, (await blogApi.aiCoverStatus()) || {})
  } catch {}
}

// 按标题与正文生成封面,成功回填;标题为空先提示(提示词主要靠标题定主题)
const generateCover = async () => {
  if (!aiCover.available || coverBusy.value || loading.value || fetching.value || loadError.value) return
  if (!form.title.trim()) return ElMessage.warning(t('blog.inputTitle'))
  aiCoverLoading.value = true
  try {
    const res = await blogApi.aiCover({ title: form.title, content: form.content })
    if (res?.url) {
      form.coverImage = res.url
      ElMessage.success(t('blog.aiCoverDone'))
    }
  } catch (e) {
    // 拦截器已提示
  } finally {
    aiCoverLoading.value = false
  }
}

// 保存:编辑走 update,新增走 create,成功后回列表页
// 分类归一:清空选择(undefined/null)转空串,后端把空分类落"未分类"
const onSave = async () => {
  if (loading.value || fetching.value || loadError.value || coverBusy.value || savingCategory.value || !audience.loaded) return
  if (!form.title.trim()) return ElMessage.warning(t('blog.inputTitle'))
  loading.value = true
  try {
    const payload = { ...form, title: form.title.trim(), coverImage: form.coverImage || '', category: form.category || '' }
    const picked =
      audience.loaded && audience.canShare && form.status === 'PUBLISHED'
        ? needsAudience(form.visibility)
          ? [...audience.selected]
          : []
        : null
    let blogId = isEdit.value ? route.params.id : null
    if (isEdit.value) await blogApi.update(route.params.id, payload)
    else {
      const created = await blogApi.create(payload)
      blogId = created?.id
    }
    if (blogId && picked !== null) {
      try {
        const res = await audienceApi.save('blog', blogId, picked)
        if (picked.length && res?.targetCount === 0) ElMessage.info(t('audience.noTarget'))
      } catch {
        ElMessage.warning(t('audience.saveFailed'))
      }
    }
    ElMessage.success(t('common.saveSuccess'))
    if (blogId) recordDoing({ kind: 'BLOG', id: blogId, title: form.title })
    router.push('/blog')
  } finally {
    loading.value = false
  }
}

const loadEditor = async () => {
  if (isEdit.value) {
    // 编辑时只有成功读取原文后才允许操作，避免用空白表单覆盖已有内容。
    fetching.value = true
    loadError.value = false
    try {
      const b = await blogApi.detail(route.params.id)
      if (!b?.id || String(b.id) !== String(route.params.id)) throw new Error('Invalid blog detail')
      Object.assign(form, {
        title: b.title || '',
        content: b.content || '',
        coverImage: b.coverImage || '',
        category: b.category || '',
        status: b.status === 'PUBLISHED' ? 'PUBLISHED' : 'DRAFT',
        visibility: b.visibility || 'FAMILY',
      })
    } catch {
      loadError.value = true
      return
    } finally {
      fetching.value = false
    }
  }
  await Promise.all([
    loadCategories(),
    loadAiCover(),
    loadAudience(isEdit.value ? route.params.id : null, 'blog', { applyDefaults: !isEdit.value }),
  ])
}

onMounted(loadEditor)
</script>

<style scoped>
.editor-retry {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 120px;
  color: var(--color-text-secondary);
}
.editor-audience {
  margin: 4px 0 16px;
  padding: 12px 14px;
  border: 1px solid var(--color-border);
  border-radius: 12px;
}
.audience-tip {
  margin: 0;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.category-row {
  display: flex;
  gap: 8px;
  width: 100%;
}
.form-footer {
  display: flex;
  justify-content: flex-end;
  margin-top: 4px;
}
.cover-uploader {
  display: flex;
  align-items: center;
  gap: 12px;
}
/* 上传框容器:AI 生图期间 v-loading 覆盖这一块,保持 180×100 尺寸不被加载层撑开 */
.cover-box {
  display: inline-flex;
  border-radius: 8px;
  overflow: hidden;
}
.ai-cover-btn {
  flex-shrink: 0;
}
.cover-preview {
  width: 180px;
  height: 100px;
  object-fit: cover;
  border-radius: 8px;
  border: 1px solid var(--color-border);
  cursor: pointer;
}
.cover-uploader-btn {
  width: 180px;
  height: 100px;
  border-radius: 8px;
  border: 1px dashed var(--color-border);
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--color-text-secondary);
  font-size: 12px;
  cursor: pointer;
  background: var(--color-bg);
}

@media (max-width: 768px) {
  .category-row {
    flex-direction: column;
  }
  .form-footer {
    flex-direction: column;
    gap: 8px;
  }
  .form-footer .el-button {
    width: 100%;
  }
}
</style>
