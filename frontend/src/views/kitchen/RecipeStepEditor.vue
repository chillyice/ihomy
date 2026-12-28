<template>
  <article class="edit-step">
    <header>
      <strong>{{ t('kitchen.guide.step', { n: number }) }}</strong>
      <el-button text :disabled="busy" :aria-label="t('kitchen.guide.deleteStep', { n: number })" @click="emit('remove')"
        ><el-icon><Delete /></el-icon
      ></el-button>
    </header>
    <el-input
      v-model="step.content"
      type="textarea"
      :autosize="{ minRows: 2, maxRows: 9 }"
      :aria-label="t('kitchen.stepContent')"
      :placeholder="t('kitchen.guide.instructions')"
    />
    <div v-if="attachments.length" class="attachments">
      <div v-for="key in attachments" :key="step[key]">
        <img v-if="key === 'image_url'" :src="assetUrl(step[key])" :alt="t('kitchen.guide.stepImage', { n: number })" />
        <video v-else-if="key === 'video_url'" :src="assetUrl(step[key])" preload="metadata" playsinline controls />
        <audio v-else :src="assetUrl(step[key])" controls preload="metadata" />
        <el-button text :disabled="busy" @click="step[key] = ''">
          {{ t('kitchen.guide.remove', { item: t(titles[key]) }) }}
        </el-button>
      </div>
    </div>
    <div class="summary">
      <button type="button" class="add" :disabled="busy" @click="show('add')">
        <el-icon><Plus /></el-icon>{{ t('kitchen.guide.add') }}
      </button>
      <button v-if="step.heat" type="button" @click="show('heat')">{{ t('kitchen.guide.' + step.heat) }}</button>
      <button v-if="step.timer_seconds" type="button" @click="show('timer')">
        <el-icon><Timer /></el-icon>{{ clockText(step.timer_seconds) }}
      </button>
      <button v-if="step.ingredients.length" type="button" @click="show('use')">
        {{ step.ingredients.map((i) => i.name + ' ' + i.quantity + i.unit).join(' · ') }}
      </button>
    </div>
    <el-dialog
      :model-value="!!panel"
      :title="t('kitchen.guide.' + (panel || 'add'))"
      class="dialog-md"
      append-to-body
      destroy-on-close
      :close-on-click-modal="panel === 'add' && !busy"
      :close-on-press-escape="!busy"
      :show-close="!busy"
      @update:model-value="(v) => !v && close()"
    >
      <template v-if="panel === 'add'">
        <div class="choices add-choices">
          <button v-for="option in options" :key="option.key" type="button" :disabled="busy" @click="choose(option.key)">
            <el-icon><component :is="option.icon" /></el-icon>{{ t('kitchen.guide.' + option.key) }}
          </button>
        </div>
        <p class="hint">{{ t('kitchen.guide.savedHint') }}</p>
      </template>
      <div v-else-if="panel === 'heat'" class="choices">
        <button v-for="heat in heatOptions" :key="heat" type="button" :aria-pressed="step.heat === heat" @click="setHeat(heat)">
          {{ t('kitchen.guide.' + heat) }}
        </button>
        <button type="button" @click="setHeat('')">
          {{ t('kitchen.guide.clear') }}
        </button>
      </div>
      <template v-else-if="panel === 'timer'">
        <div class="presets">
          <button v-for="n in [30, 60, 180, 300, 600, 1800]" :key="n" type="button" :aria-pressed="n === total" @click="setTime(n)">
            {{ n < 60 ? t('kitchen.guide.seconds', { n }) : t('kitchen.guide.minutes', { n: n / 60 }) }}
          </button>
        </div>
        <div class="time-fields">
          <label
            ><input v-model.number="minutes" type="number" inputmode="numeric" min="0" max="1439" />{{ t('kitchen.guide.minute') }}</label
          >
          <label
            ><input v-model.number="seconds" type="number" inputmode="numeric" min="0" max="59" />{{ t('kitchen.guide.second') }}</label
          >
        </div>
      </template>
      <template v-else-if="panel === 'use'">
        <p class="desktop-hint hint">{{ t('kitchen.guide.useHint') }}</p>
        <div class="presets">
          <button v-for="(item, i) in available" :key="i" type="button" :aria-pressed="selected(item)" @click="toggle(item)">
            {{ item.name }} {{ item.quantity }}{{ item.unit }}
          </button>
        </div>
        <div v-for="(item, i) in draft" :key="i" class="food">
          <span>{{ item.name }}</span>
          <el-input
            v-model="item.quantity"
            :aria-label="item.name + t('kitchen.ingredientQty')"
            :placeholder="t('kitchen.ingredientQty')"
          />
          <el-input v-model="item.unit" :aria-label="item.name + t('kitchen.ingredientUnit')" :placeholder="t('kitchen.ingredientUnit')" />
          <el-button text :aria-label="t('kitchen.guide.remove', { item: item.name })" @click="draft.splice(i, 1)"
            ><el-icon><Close /></el-icon
          ></el-button>
        </div>
        <p v-if="!available.length && !draft.length">{{ t('kitchen.guide.noFood') }}</p>
      </template>
      <RecipeCapture
        v-else-if="kind"
        :kind="kind"
        :busy="busy"
        @accept="upload"
        @retake="failedFile = null"
        @fallback="pick(kind + '/*')"
      />
      <div v-if="busy" class="hint" role="status">{{ t('kitchen.guide.uploading') }}</div>
      <div v-if="failedFile" class="hint" role="alert">
        {{ t('kitchen.guide.uploadError') }}
        <el-button text @click="upload(failedFile)">{{ t('kitchen.guide.retry') }}</el-button>
      </div>
      <template v-if="panel === 'use' || panel === 'timer'" #footer>
        <el-button v-if="panel === 'timer'" @click="clearTimer">{{ t('kitchen.guide.clear') }}</el-button>
        <el-button v-else @click="close">{{ t('kitchen.cancel') }}</el-button>
        <el-button type="primary" :disabled="panel === 'timer' && !(total > 0)" @click="apply">{{ t('kitchen.guide.confirm') }}</el-button>
      </template>
    </el-dialog>
    <input ref="picker" hidden type="file" @change="onFile" />
  </article>
</template>

<script setup>
import { computed, defineAsyncComponent, ref, shallowRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { Camera, VideoCamera, Microphone, Picture, Plus, Bowl, Timer, Sunny, Close, Delete } from '@element-plus/icons-vue'
import { kitchenApi } from '@/api'
import { assetUrl, localFilePath } from '@/utils/assetUrl'
import { heatOptions, mediaKeys, clockText, asIngredient } from './recipeSteps'

const RecipeCapture = defineAsyncComponent(() => import('./RecipeCapture.vue'))
const props = defineProps({ number: { type: Number, required: true }, ingredients: { type: Array, required: true } })
const step = defineModel({ type: Object, required: true })
const emit = defineEmits(['remove', 'busy'])
const { t } = useI18n()
const options = [
  { key: 'capture', icon: Camera },
  { key: 'film', icon: VideoCamera },
  { key: 'speak', icon: Microphone },
  { key: 'album', icon: Picture },
  { key: 'use', icon: Bowl },
  { key: 'heat', icon: Sunny },
  { key: 'timer', icon: Timer },
]
const titles = { image_url: 'kitchen.stepImage', video_url: 'kitchen.stepVideo', audio_url: 'kitchen.guide.audio' }
const attachments = computed(() => mediaKeys.filter((key) => step.value[key]))
const available = computed(() => props.ingredients.map(asIngredient).filter((i) => i.name))
const panel = ref('')
const draft = ref([])
const kind = computed(() => ({ capture: 'image', film: 'video', speak: 'audio' })[panel.value])
const picker = ref(null)
const busy = ref(false)
const failedFile = shallowRef(null)
const minutes = ref(0)
const seconds = ref(0)
const total = computed(() => {
  const m = Number(minutes.value),
    s = Number(seconds.value)
  return Number.isInteger(m) && Number.isInteger(s) && m >= 0 && m < 1440 && s >= 0 && s < 60 ? m * 60 + s : 0
})

function setTime(n) {
  minutes.value = Math.floor(n / 60)
  seconds.value = n % 60
}
function show(key) {
  if (key === 'timer') setTime(step.value.timer_seconds || 60)
  if (key === 'use') draft.value = step.value.ingredients.map(asIngredient)
  failedFile.value = null
  panel.value = key
}
function close() {
  if (busy.value) return
  panel.value = ''
  failedFile.value = null
}
function setHeat(value) {
  step.value.heat = value
  close()
}
function clearTimer() {
  step.value.timer_seconds = 0
  close()
}
function apply() {
  if (panel.value === 'timer') step.value.timer_seconds = total.value
  else step.value.ingredients = draft.value
  close()
}
function selected(item) {
  return draft.value.some((i) => i.name === item.name)
}
function toggle(item) {
  if (selected(item)) draft.value = draft.value.filter((i) => i.name !== item.name)
  else draft.value.push({ ...item })
}
function choose(key) {
  if (key === 'album') return pick('image/*,video/*,audio/*')
  // 触屏优先使用系统相机，自带重拍、预览及压缩。
  if ((key === 'capture' || key === 'film') && 'capture' in picker.value && matchMedia('(pointer:coarse)').matches) {
    return pick(key === 'capture' ? 'image/*' : 'video/*', true)
  }
  show(key)
}
function pick(accept, capture = false) {
  const input = picker.value
  input.accept = accept
  input.value = ''
  if (capture) input.setAttribute('capture', 'environment')
  else input.removeAttribute('capture')
  input.click()
}
function onFile(event) {
  const file = event.target.files?.[0]
  if (file) upload(file)
}
async function upload(file) {
  if (busy.value) return
  busy.value = true
  emit('busy', true)
  failedFile.value = null
  try {
    const { url } = await kitchenApi.uploadMedia(file)
    const type = file.type.split('/')[0]
    const key =
      type === 'audio' || /\.(wav|m4a|aac|mp3|ogg)$/i.test(file.name)
        ? 'audio_url'
        : type === 'video' || /\.(mp4|mov|m4v|webm|3gp)$/i.test(file.name)
          ? 'video_url'
          : 'image_url'
    step.value[key] = localFilePath(url) || url
    panel.value = ''
  } catch {
    failedFile.value = file
  } finally {
    busy.value = false
    emit('busy', false)
  }
}
</script>

<style scoped>
.edit-step {
  display: grid;
  gap: 10px;
  min-width: 0;
  padding: 14px 0;
  border-top: 1px solid var(--color-border);
}
.edit-step header,
.summary,
.presets,
.time-fields,
.time-fields label {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.edit-step header {
  justify-content: space-between;
  color: var(--color-text);
  font-size: 17px;
}
.edit-step header .el-button,
.food .el-button {
  min-width: 44px;
  min-height: 44px;
}
.summary button,
.presets button,
.choices button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 44px;
  border-radius: 12px;
  padding: 8px 13px;
  font: inherit;
  font-weight: 550;
  color: var(--color-text);
  border: 1px solid var(--color-border);
  background: var(--color-card);
  cursor: pointer;
  overflow-wrap: anywhere;
  line-height: 1.45;
}
.summary .add,
.presets button[aria-pressed='true'],
.choices button[aria-pressed='true'] {
  color: var(--leaf-ink);
  background: var(--leaf-wash);
  border-color: var(--leaf-accent);
}
.choices {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}
.choices button {
  flex-direction: column;
  padding: 12px 4px;
  min-height: 78px;
}
.add-choices button:last-child {
  grid-column: 1 / -1;
  flex-direction: row;
  min-height: 52px;
}
.choices .el-icon {
  color: var(--leaf-ink);
  font-size: 23px;
}
.hint {
  color: var(--color-text-secondary);
  margin: 14px 0;
  font-size: 14px;
  line-height: 1.6;
}
.food {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(60px, 1fr) minmax(54px, 0.8fr) 44px;
  gap: 5px;
  align-items: center;
  margin-top: 12px;
  overflow-wrap: anywhere;
}
.time-fields {
  justify-content: space-evenly;
  margin: 18px 0;
}
.time-fields input {
  font: inherit;
  color: inherit;
  border: 1px solid var(--color-border);
  background: var(--color-card);
  width: 78px;
  height: 46px;
  border-radius: 10px;
  text-align: center;
  font-size: 20px;
}
.attachments {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}
.attachments > div {
  min-width: min(100%, 240px);
  flex: 1;
  display: grid;
  justify-items: start;
  align-content: start;
}
.attachments :is(img, video, audio) {
  display: block;
  min-width: 0;
  width: 100%;
  max-height: 240px;
  border-radius: 12px;
  object-fit: contain;
  background: var(--color-bg);
}
</style>
