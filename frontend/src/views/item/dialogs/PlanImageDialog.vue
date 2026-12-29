<template>
  <el-dialog
    v-model="visible"
    :title="$t('windowTools.bgPreview')"
    width="min(580px,94vw)"
    append-to-body
    :close-on-click-modal="false"
    :close-on-press-escape="!uploading"
    :show-close="!uploading"
    @closed="clean"
  >
    <div class="bg-info">
      <strong>{{ name }} · {{ floor }}F</strong><span>{{ fileName }}</span>
    </div>
    <div v-loading="rendering" class="bg-stage">
      <CropPage v-if="url && !rendering" :url="url" v-model="crop" :enabled="cropping && !uploading" />
      <p role="alert" v-if="failed">{{ $t('windowTools.bgInvalid') }}</p>
    </div>
    <div class="bg-tools">
      <label v-if="pages > 1"
        >{{ $t('windowTools.bgPage') }}
        <el-input-number v-model="page" :disabled="uploading" :min="1" :max="pages" :precision="0" @change="changePage" /> /
        {{ pages }}</label
      >
      <el-button :disabled="rendering || uploading || failed" :aria-pressed="cropping" @click="toggleCrop">{{
        $t(cropping ? 'planStudio.restoreCrop' : 'planStudio.crop')
      }}</el-button>
      <el-button :disabled="rendering || uploading || failed" @click="rotate">{{ $t('windowTools.bgRotate') }}</el-button>
    </div>
    <p v-if="cropping">{{ $t('planStudio.cropHint') }}</p>
    <p v-else>{{ $t('windowTools.bgResult') }}</p>
    <template #footer>
      <el-button :disabled="uploading" @click="visible = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :disabled="!url || failed || rendering" :loading="uploading" @click="save">{{
        $t('windowTools.bgApply')
      }}</el-button>
    </template>
  </el-dialog>
</template>
<script setup>
import { ref, onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { itemApi } from '@/api'
import CropPage from '../CropPage.vue'
import { clipPage, fullPage, turnCrop } from '../planCrop'
const cropping = ref(false),
  crop = ref(fullPage())
function toggleCrop() {
  cropping.value = !cropping.value
  crop.value = cropping.value ? { x: 0.08, y: 0.08, w: 0.84, h: 0.84 } : fullPage()
}
function changePage() {
  cropping.value = false
  crop.value = fullPage()
  void paint()
}
const props = defineProps({ name: String, floor: Number })
const emit = defineEmits(['uploaded'])
const { t } = useI18n()
const visible = ref(false),
  rendering = ref(false),
  uploading = ref(false),
  failed = ref(false),
  url = ref(''),
  fileName = ref('')
const pages = ref(1),
  page = ref(1)
let original,
  documentTask,
  pdf,
  bitmap,
  angle = 0,
  paintId = 0,
  renderTask,
  blob,
  level
function clearPreview() {
  if (url.value) URL.revokeObjectURL(url.value)
  url.value = ''
  blob = null
  renderTask?.cancel()
  renderTask = null
}
function clean() {
  paintId++
  clearPreview()
  documentTask?.destroy()?.catch(() => {})
  bitmap?.close()
  bitmap = null
  documentTask = null
  pdf = null
  original = null
  pages.value = 1
  page.value = 1
  angle = 0
  cropping.value = false
  crop.value = fullPage()
  failed.value = false
  rendering.value = false
  uploading.value = false
}
async function open(file) {
  if (!file.size || file.size > 30 * 1024 * 1024 || !['image/png', 'image/jpeg', 'image/webp', 'application/pdf'].includes(file.type)) {
    ElMessage.warning(t('windowTools.bgTypes'))
    return
  }
  clean()
  level = props.floor
  original = file
  fileName.value = file.name
  visible.value = true
  rendering.value = true
  const id = ++paintId
  try {
    if (file.type === 'application/pdf') {
      const [pdfjs, worker, data] = await Promise.all([
        import('pdfjs-dist'),
        import('pdfjs-dist/build/pdf.worker.min.mjs?url'),
        file.arrayBuffer(),
      ])
      if (id !== paintId) return
      pdfjs.GlobalWorkerOptions.workerSrc = worker.default
      documentTask = pdfjs.getDocument({ data, maxImageSize: 24000000, isEvalSupported: false })
      const loaded = await documentTask.promise
      if (id !== paintId) return
      pdf = loaded
      pages.value = pdf.numPages
    } else {
      const img = await createImageBitmap(original)
      if (id !== paintId) {
        img.close()
        return
      }
      bitmap = img
      if (!img.width || !img.height || img.width * img.height > 48000000) throw Error('size')
    }
    await paint()
  } catch {
    if (id === paintId) {
      failed.value = true
      rendering.value = false
    }
  }
}
function rotate() {
  crop.value = turnCrop(crop.value)
  angle = (angle + 90) % 360
  paint()
}
async function paint() {
  const id = ++paintId
  clearPreview()
  failed.value = false
  rendering.value = true
  try {
    const c = document.createElement('canvas'),
      ctx = c.getContext('2d')
    if (pdf) {
      const sheet = await pdf.getPage(page.value)
      if (id !== paintId) return
      const rotation = (sheet.rotate + angle) % 360
      const bounds = sheet.getViewport({ scale: 1, rotation })
      const scale = Math.min(2, 4096 / Math.max(bounds.width, bounds.height))
      const viewport = sheet.getViewport({ scale, rotation })
      if (!(viewport.width > 0 && viewport.height > 0)) throw Error('size')
      c.width = Math.ceil(viewport.width)
      c.height = Math.ceil(viewport.height)
      renderTask = sheet.render({ canvasContext: ctx, viewport })
      await renderTask.promise
      sheet.cleanup()
    } else {
      const k = Math.min(1, 4096 / Math.max(bitmap.width, bitmap.height))
      const w = Math.round(bitmap.width * k),
        h = Math.round(bitmap.height * k)
      c.width = angle % 180 ? h : w
      c.height = angle % 180 ? w : h
      ctx.translate(c.width / 2, c.height / 2)
      ctx.rotate((angle * Math.PI) / 180)
      ctx.drawImage(bitmap, -w / 2, -h / 2, w, h)
    }
    const b = await new Promise((resolve) => c.toBlob(resolve, 'image/png'))
    c.width = 0
    c.height = 0
    if (id !== paintId) return
    if (!b || b.size > 30 * 1024 * 1024) throw Error('decode')
    blob = b
    url.value = URL.createObjectURL(b)
  } catch {
    if (id === paintId) failed.value = true
  } finally {
    if (id === paintId) rendering.value = false
  }
}
async function save() {
  if (uploading.value || !blob || level !== props.floor) return
  const id = paintId
  uploading.value = true
  try {
    const output = await clipPage(blob, crop.value)
    if (id !== paintId || level !== props.floor) return
    const data = await itemApi.uploadImage(new File([output], 'floor-plan.png', { type: 'image/png' }))
    if (id !== paintId || level !== props.floor) return
    if (!data?.url) throw Error('upload')
    emit('uploaded', data.url, (ok) => {
      uploading.value = false
      if (ok) visible.value = false
    })
  } catch {
    uploading.value = false
    ElMessage.error(t('windowTools.bgInvalid'))
  }
}
defineExpose({ open })
onBeforeUnmount(clean)
</script>
<style scoped>
.bg-stage {
  display: grid;
  place-items: center;
  min-height: 130px;
  background: var(--color-card-2);
  border: 1px solid var(--color-border);
  border-radius: 12px;
  overflow: hidden;
  padding: 8px;
}
.bg-tools,
.bg-info {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  justify-content: space-between;
  margin-block: 10px;
}
.bg-info span {
  font-size: 12px;
  max-width: 60%;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.bg-tools :deep(.el-input-number) {
  width: 126px;
}
p {
  font-size: 13px;
  color: var(--color-text-secondary);
  line-height: 1.55;
}
p[role='alert'] {
  color: var(--el-color-danger);
}
</style>
