<template>
  <div class="page" v-loading="loading">
    <Breadcrumb
      :items="[{ label: $t('kitchen.title'), to: '/kitchen' }, { label: isEdit ? $t('kitchen.editRecipe') : $t('kitchen.addRecipe') }]"
    />

    <el-empty v-if="loadError" :description="$t('kitchen.guide.loadFailed')"
      ><el-button @click="load">{{ $t('kitchen.guide.retry') }}</el-button></el-empty
    >
    <div v-else class="form-wrap">
      <!-- 基础信息 -->
      <div class="form-section">
        <el-form label-position="top">
          <el-form-item :label="$t('kitchen.name')" required>
            <el-input v-model="form.name" maxlength="100" show-word-limit />
          </el-form-item>

          <details class="basic-options">
            <summary>{{ $t('kitchen.guide.extras') }}</summary>
            <div class="form-row">
              <el-form-item :label="$t('kitchen.coverImage')">
                <el-upload :show-file-list="false" :before-upload="(f) => uploadFile(f, 'coverImage')" accept="image/*">
                  <img v-if="form.coverImage" :src="form.coverImage" class="cover-preview" :alt="form.name || ''" />
                  <el-button v-else size="small"
                    ><el-icon><Plus /></el-icon> {{ $t('kitchen.coverImage') }}</el-button
                  >
                </el-upload>
              </el-form-item>
            </div>

            <div class="form-row-3">
              <el-form-item :label="$t('kitchen.cuisine')">
                <el-select v-model="form.cuisine" placeholder="—" clearable>
                  <el-option v-for="c in cuisines" :key="c" :label="dictText($t, 'recipe_cuisine', c)" :value="c" />
                </el-select>
              </el-form-item>
              <el-form-item :label="$t('kitchen.category')">
                <el-select v-model="form.category" placeholder="—">
                  <el-option v-for="c in categories" :key="c" :label="dictText($t, 'recipe_category', c)" :value="c" />
                </el-select>
              </el-form-item>
              <el-form-item :label="$t('kitchen.flavor')">
                <el-select v-model="form.flavor" placeholder="—" clearable>
                  <el-option v-for="f in flavors" :key="f" :label="dictText($t, 'recipe_flavor', f)" :value="f" />
                </el-select>
              </el-form-item>
            </div>

            <el-form-item :label="$t('kitchen.description')">
              <el-input v-model="form.description" type="textarea" :rows="2" maxlength="500" show-word-limit />
            </el-form-item>
          </details>
        </el-form>
      </div>

      <!-- 用料 -->
      <div class="form-section">
        <div class="section-header paper-heading">
          <h2>{{ $t('kitchen.ingredients') }}</h2>
          <el-button size="small" @click="addIngredient">
            <el-icon><Plus /></el-icon> {{ $t('kitchen.addIngredient') }}
          </el-button>
        </div>
        <div v-for="(ing, i) in form.ingredients" :key="i" class="row-item food-row">
          <el-input v-model="ing.name" :placeholder="$t('kitchen.ingredientName')" />
          <el-input v-model="ing.quantity" :placeholder="$t('kitchen.ingredientQty')" style="max-width: 120px" />
          <el-input v-model="ing.unit" :placeholder="$t('kitchen.ingredientUnit')" style="max-width: 80px" />
          <el-button
            type="danger"
            circle
            size="small"
            :aria-label="$t('kitchen.guide.removeIngredient', { n: i + 1 })"
            @click="form.ingredients.splice(i, 1)"
          >
            <el-icon><Close /></el-icon>
          </el-button>
        </div>
      </div>

      <!-- 厨具 -->
      <div class="form-section">
        <div class="section-header paper-heading">
          <h2>{{ $t('kitchen.equipment') }}</h2>
          <el-button size="small" @click="addEquipment">
            <el-icon><Plus /></el-icon> {{ $t('kitchen.addEquipment') }}
          </el-button>
        </div>
        <div v-for="(eq, i) in form.equipment" :key="i" class="row-item">
          <el-input v-model="eq.name" :placeholder="$t('kitchen.equipmentName')" />
          <el-button
            type="danger"
            circle
            size="small"
            :aria-label="$t('kitchen.guide.removeEquipment', { n: i + 1 })"
            @click="form.equipment.splice(i, 1)"
          >
            <el-icon><Close /></el-icon>
          </el-button>
        </div>
      </div>

      <section class="form-section recording">
        <h2 class="section-label">{{ $t('kitchen.steps') }}</h2>
        <div class="series" :class="{ active: series || failedClips.length }">
          <template v-if="!series">
            <el-button :icon="VideoCamera" @click="startSeries('video')">{{ $t('kitchen.guide.seriesVideo') }}</el-button>
            <el-button :icon="Microphone" @click="startSeries('audio')">{{ $t('kitchen.guide.seriesAudio') }}</el-button>
          </template>
          <template v-else>
            <p>{{ $t('kitchen.guide.seriesHint') }}</p>
            <RecipeCapture :kind="series" continuous :busy="sendingClip" @segment="saveClip" @accept="finishSeries" @fallback="pickClip" />
            <input ref="pickSeries" type="file" hidden :accept="series + '/*'" @change="pickedClip" />
            <el-button :disabled="sendingClip" @click="discardSeries">{{ $t('kitchen.guide.endSeries') }}</el-button>
          </template>
          <div v-for="(clip, i) in failedClips" :key="i">
            <el-button :disabled="sendingClip" @click="retryClip(clip)">{{
              $t('kitchen.guide.retryClip', { n: form.steps.indexOf(clip.step) + 1 })
            }}</el-button>
            <el-button :disabled="sendingClip" @click="discardClip(clip)">{{ $t('kitchen.guide.skipClip') }}</el-button>
          </div>
        </div>
        <p v-if="draftStatus" role="status">{{ $t('kitchen.guide.' + draftStatus) }}</p>
        <details>
          <summary>{{ $t('kitchen.guide.batch') }}</summary>
          <el-input type="textarea" :rows="4" v-model="transcript" maxlength="8000" :placeholder="$t('kitchen.guide.lines')" />
          <label
            >{{ $t('kitchen.guide.dictate') }}
            <input type="file" accept="audio/*" capture :disabled="transcribing" @change="dictate" />
          </label>
          <el-button :loading="transcribing" :disabled="!transcript.trim()" @click="appendLines">{{
            $t('kitchen.guide.append')
          }}</el-button>
        </details>
        <div class="steps">
          <RecipeStepEditor
            v-for="(step, i) in form.steps"
            :key="stepId(step)"
            v-model="form.steps[i]"
            :number="i + 1"
            :ingredients="form.ingredients"
            @remove="removeStep(step)"
            @busy="(yes) => trackUpload(step, yes)"
          />
          <el-button ref="addButton" class="add-step" plain :disabled="saving" @click="addStep">
            <el-icon><Plus /></el-icon>{{ $t('kitchen.addStep') }}
          </el-button>
        </div>
      </section>

      <!-- 提交 -->
      <div class="form-actions">
        <el-button @click="navigateBack(router)">{{ $t('kitchen.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" :disabled="pending.size > 0 || loading" @click="onSave">{{
          pending.size ? $t('kitchen.guide.uploading') : $t('kitchen.save')
        }}</el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, computed, watch, onMounted, onScopeDispose, inject, nextTick } from 'vue'
import RecipeCapture from './RecipeCapture.vue'
import RecipeStepEditor from './RecipeStepEditor.vue'
import { recipeRows, recipeStep, asIngredient, hasStep, savedSteps } from './recipeSteps'
import { localFilePath } from '@/utils/assetUrl'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { navigateBack } from '@/utils/appBack'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Close, VideoCamera, Microphone } from '@element-plus/icons-vue'
import Breadcrumb from '@/components/Breadcrumb.vue'
import { useUserStore } from '@/stores/user'
import { kitchenApi, fileApi, aiApi } from '@/api'
import { dictText } from '@/utils/dict'

const { t: $t } = useI18n()
const releaseShell = inject('holdRecipeShell', null)?.()
if (releaseShell) onScopeDispose(releaseShell)

const route = useRoute()
const router = useRouter()
const isEdit = computed(() => !!route.params.id)
const loading = ref(false)
const saving = ref(false)

const cuisines = ['CHUAN', 'YUE', 'LU', 'SU', 'ZHE', 'MIN', 'XIANG', 'HUI', 'OTHER']
const categories = ['HOT', 'HARD', 'COLD', 'STAPLE', 'PORRIDGE', 'DESSERT']
const flavors = ['SAVORY', 'SPICY', 'SWEET_SOUR', 'LIGHT', 'OTHER']

const form = reactive({
  name: '',
  coverImage: '',
  cuisine: 'OTHER',
  category: 'HOT',
  flavor: '',
  description: '',
  ingredients: [],
  equipment: [],
  steps: [recipeStep()],
})
const loadError = ref(false)
const pending = reactive(new Set())
const addButton = ref(null)
const stepIds = new WeakMap()
let seq = 0
let baseline = JSON.stringify(form)
let saved = false
function stepId(step) {
  if (!stepIds.has(step)) stepIds.set(step, ++seq)
  return stepIds.get(step)
}
function trackUpload(step, yes) {
  if (yes) pending.add(step)
  else pending.delete(step)
}
const addIngredient = () => form.ingredients.push({ name: '', quantity: '', unit: '' })
const addEquipment = () => form.equipment.push({ name: '' })
async function addStep() {
  form.steps.push(recipeStep())
  await nextTick()
  addButton.value?.$el?.previousElementSibling?.scrollIntoView?.({ block: 'nearest' })
}
async function removeStep(step) {
  const i = form.steps.indexOf(step)
  if (i === -1 || pending.has(step)) return
  if (hasStep(step)) {
    try {
      await ElMessageBox.confirm($t('kitchen.guide.deleteStep', { n: i + 1 }), { type: 'warning' })
    } catch {
      return
    }
  }
  form.steps.splice(i, 1)
}
const uploadFile = async (file, field) => {
  trackUpload(field, true)
  try {
    const data = await fileApi.upload(file)
    form[field] = data.url
  } finally {
    trackUpload(field, false)
  }
  return false
}
const load = async () => {
  if (!isEdit.value) return
  loading.value = true
  loadError.value = false
  try {
    const r = await kitchenApi.detail(route.params.id)
    form.name = r.name || ''
    form.coverImage = r.coverImage || ''
    form.cuisine = r.cuisine || 'OTHER'
    form.category = r.category || 'HOT'
    form.flavor = r.flavor || ''
    form.description = r.description || ''
    form.ingredients = recipeRows(r.ingredients).map(asIngredient)
    form.equipment = recipeRows(r.equipment)
    form.steps = recipeRows(r.steps).map(recipeStep)
    if (!form.steps.length) form.steps.push(recipeStep())
    baseline = JSON.stringify(form)
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}
onBeforeRouteLeave(async () => {
  if (saved || (!pending.size && JSON.stringify(form) === baseline)) return
  try {
    await ElMessageBox.confirm($t('kitchen.guide.discard'), { type: 'warning' })
  } catch {
    return false
  }
})

const onSave = async () => {
  if (saving.value || pending.size || loading.value || loadError.value) return
  if (!form.name.trim()) {
    ElMessage.warning($t('kitchen.nameRequired'))
    return
  }
  saving.value = true
  try {
    const payload = {
      name: form.name,
      coverImage: localFilePath(form.coverImage) || form.coverImage,
      cuisine: form.cuisine,
      category: form.category,
      flavor: form.flavor,
      description: form.description,
      ingredients: JSON.stringify(form.ingredients.filter((i) => i.name)),
      equipment: JSON.stringify(form.equipment.filter((e) => e.name)),
      stepVersion: 2,
      steps: savedSteps(form.steps),
    }
    const result = isEdit.value ? await kitchenApi.update(route.params.id, payload) : await kitchenApi.create(payload)
    const id = isEdit.value ? route.params.id : result?.id
    saved = true
    try {
      localStorage.removeItem(draftKey)
    } catch {
      /* 隐私浏览 */
    }
    ElMessage.success($t('common.saved'))
    router.replace(id ? '/kitchen/recipe/' + id : '/kitchen')
  } catch (e) {}
  saving.value = false
}

const user = useUserStore()
const identity = () => user.userInfo?.familyId + ':' + user.userInfo?.id
const owner = identity()
const draftKey = 'ihomy:recipe:draft:' + owner + ':' + (route.params.id || 'new')
const transcript = ref('')
const draftStatus = ref('')
const transcribing = ref(false)
let ready = false
onScopeDispose(() => {
  ready = false
})
function cacheDraft() {
  if (!ready || saved || owner !== identity() || !user.isLoggedIn) return
  try {
    if (!transcript.value && JSON.stringify(form) === baseline) {
      localStorage.removeItem(draftKey)
      draftStatus.value = ''
      return
    }
    localStorage.setItem(draftKey, JSON.stringify({ form, transcript: transcript.value, time: Date.now() }))
    draftStatus.value = 'draftSaved'
  } catch {
    draftStatus.value = 'draftError'
  }
}
watch([form, transcript], cacheDraft, { deep: true, flush: 'post' })
onMounted(async () => {
  await load()
  if (loadError.value || owner !== identity() || !user.isLoggedIn) return
  try {
    const draft = JSON.parse(localStorage.getItem(draftKey))
    if (draft && Date.now() - draft.time < 7 * 86400000) {
      const restore = await ElMessageBox.confirm($t('kitchen.guide.restoreDraft'), { distinguishCancelAndClose: true })
        .then(() => true)
        .catch(() => false)
      if (restore && owner === identity()) {
        Object.assign(form, draft.form)
        transcript.value = draft.transcript || ''
      }
    } else if (draft) localStorage.removeItem(draftKey)
  } catch {
    draftStatus.value = 'draftError'
  }
  ready = true
})
async function dictate(e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (
    !file ||
    !(await ElMessageBox.confirm($t('kitchen.guide.sendAudio'))
      .then(() => true)
      .catch(() => false))
  )
    return
  transcribing.value = true
  try {
    const reply = await aiApi.transcribe(file, 'zh')
    const line = typeof reply === 'string' ? reply : reply.text
    if (!line) throw Error()
    if (ready && owner === identity()) transcript.value = [transcript.value, line].filter(Boolean).join('\n')
  } catch {
    ElMessage.warning($t('kitchen.guide.audioFail'))
  } finally {
    transcribing.value = false
  }
}
const series = ref('')
const pickSeries = ref()
const sendingClip = ref(false)
const failedClips = ref([])
function startSeries(kind) {
  series.value = kind
  trackUpload('series', true)
}
function endSeries() {
  series.value = ''
  trackUpload('series', false)
}
function pickClip() {
  pickSeries.value?.click()
}
function pickedClip(e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (file) finishSeries(file)
}
async function discardSeries() {
  if (
    await ElMessageBox.confirm($t('kitchen.guide.discardClip'))
      .then(() => true)
      .catch(() => false)
  )
    endSeries()
}
async function finishSeries(file) {
  if (sendingClip.value) return
  await saveClip(file)
  endSeries()
}
async function saveClip(file) {
  if (!ready || owner !== identity() || !file) return
  if (form.steps.length === 1 && !hasStep(form.steps[0]) && !pending.has(form.steps[0])) form.steps.splice(0, 1)
  form.steps.push(recipeStep())
  const step = form.steps.at(-1)
  const clip = { step, file, key: series.value + '_url' }
  trackUpload(step, true)
  await retryClip(clip)
}
function removeClip(clip) {
  const i = failedClips.value.indexOf(clip)
  if (i >= 0) failedClips.value.splice(i, 1)
  trackUpload(clip.step, false)
}
async function discardClip(clip) {
  if (
    await ElMessageBox.confirm($t('kitchen.guide.discardClip'))
      .then(() => true)
      .catch(() => false)
  ) {
    removeClip(clip)
    const i = form.steps.indexOf(clip.step)
    if (i >= 0 && !hasStep(clip.step)) form.steps.splice(i, 1)
    if (!form.steps.length) form.steps.push(recipeStep())
  }
}
async function retryClip(clip) {
  if (sendingClip.value || owner !== identity()) return
  sendingClip.value = true
  try {
    const { url } = await kitchenApi.uploadMedia(clip.file)
    if (!ready || owner !== identity()) return
    clip.step[clip.key] = localFilePath(url) || url
    removeClip(clip)
  } catch {
    if (!failedClips.value.includes(clip)) failedClips.value.push(clip)
  } finally {
    sendingClip.value = false
  }
}
function appendLines() {
  const rows = transcript.value
    .split(/[\n。；]+/)
    .map((s) => s.trim())
    .filter(Boolean)
  if (!rows.length) return
  if (form.steps.length === 1 && !hasStep(form.steps[0]) && !pending.size) form.steps.splice(0, 1)
  form.steps.push(...rows.map((content) => recipeStep({ content })))
  transcript.value = ''
}
</script>

<style scoped>
.series {
  margin: 12px 0;
  display: grid;
  gap: 8px;
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.series.active {
  grid-template-columns: minmax(0, 1fr);
}
.form-wrap summary {
  padding: 10px 0;
  min-height: 44px;
  cursor: pointer;
  font-weight: 550;
  color: var(--el-color-primary);
}
.basic-options {
  border-top: 1px solid var(--color-border);
}
.recording .section-label {
  margin: 0 0 10px;
}
.recording details input[type='file'] {
  max-width: 100%;
}
.form-wrap .series :deep(.el-button),
.form-wrap .form-actions :deep(.el-button),
.form-wrap .add-step.el-button {
  min-height: 46px;
  height: auto;
  line-height: 1.35;
  padding: 9px 8px;
  white-space: normal;
}
.form-wrap :deep(.el-button > span) {
  gap: 4px;
}
.section-header:only-child {
  margin-bottom: 0;
}
.form-wrap .section-header .el-button {
  min-height: 42px;
}
.form-wrap .row-item :deep(.el-input__wrapper),
.form-wrap :deep(.el-form .el-input__wrapper) {
  min-height: 42px;
}
.series :deep(.capture),
.series p {
  grid-column: 1/-1;
}
.series :deep(.el-button) {
  margin: 0;
  min-height: 44px;
}

.form-section {
  margin-bottom: 16px;
  padding: 20px;
  border-radius: 16px;
  background: var(--color-card);
  border: 1px solid var(--color-border);
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 14px;
}
.section-header h2 {
  font-size: 18px;
  font-weight: 600;
  margin: 0;
  color: var(--color-text);
}

.form-row-3 {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 12px;
}

.row-item {
  display: flex;
  gap: 8px;
  margin-bottom: 8px;
  align-items: center;
}

.add-step {
  width: 100%;
  min-height: 48px;
}
.form-wrap {
  padding-bottom: calc(68px + env(safe-area-inset-bottom));
}
.food-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(56px, 22%) minmax(52px, 18%) 44px;
}
.food-row :deep(.el-input) {
  max-width: none !important;
}
.row-item :deep(.el-button.is-circle) {
  width: 44px;
  height: 44px;
}
.form-wrap :deep(.el-textarea__inner) {
  font-size: 16px;
  line-height: 1.55;
}
.form-actions .el-button {
  min-width: 100px;
  min-height: 48px;
}
.row-item :deep(.el-input) {
  min-width: 0;
}
.form-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 20px;
}

.cover-preview {
  width: 200px;
  height: 140px;
  object-fit: cover;
  border-radius: 8px;
}

@media (max-width: 700px) {
  .form-section {
    padding: 14px;
    margin-bottom: 16px;
  }
  .form-row-3 {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 0 10px;
  }
  .form-row-3 > :last-child {
    grid-column: span 2;
  }
  .form-wrap {
    padding-bottom: 10px;
  }
  .form-actions {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1.6fr);
    margin: 8px 0;
  }
  .form-actions .el-button {
    margin: 0;
    min-width: 0;
  }
  .row-item {
    gap: 6px;
  }
}
@media (max-width: 360px) {
  .food-row {
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) 44px;
  }
  .food-row :deep(.el-input:first-child) {
    grid-column: 1/3;
  }
  .food-row :deep(.el-button) {
    grid-column: 3;
    grid-row: 1/3;
    align-self: center;
  }
  .form-wrap .series :deep(.el-button) {
    padding-inline: 4px;
  }
}
</style>
