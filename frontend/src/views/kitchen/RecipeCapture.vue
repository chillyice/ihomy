<template>
  <div class="capture">
    <template v-if="preview">
      <img v-if="kind === 'image'" :src="preview" :alt="t('kitchen.guide.preview')" />
      <video v-else-if="kind === 'video'" :src="preview" controls playsinline />
      <audio v-else :src="preview" controls />
    </template>
    <video v-else-if="kind !== 'audio' && !failed" ref="finder" muted autoplay playsinline />
    <div v-else-if="!failed" class="voice">
      <el-icon :size="34" :class="{ active: recording }"><Microphone /></el-icon>
      <span>{{ t('kitchen.guide.recordHint') }}</span>
    </div>
    <strong v-if="recording || (preview && kind !== 'image')" role="timer">{{ clockText(elapsed) }}</strong>
    <span v-if="waiting" role="status">{{ t('kitchen.guide.requesting') }}</span>
    <span v-if="failed" role="alert">{{ t('kitchen.guide.' + failed) }}</span>
    <div class="buttons">
      <template v-if="preview">
        <el-button :disabled="busy" @click="again">{{ t(kind === 'image' ? 'kitchen.guide.photoAgain' : 'kitchen.guide.redo') }}</el-button>
        <el-button type="primary" :loading="busy" @click="emit('accept', file)">{{
          t(kind === 'image' ? 'kitchen.guide.usePhoto' : 'kitchen.guide.keep')
        }}</el-button>
      </template>
      <template v-else-if="recording">
        <el-button v-if="continuous" type="primary" :disabled="busy || elapsed < 1" @click="divide">{{
          t('kitchen.guide.divide')
        }}</el-button>
        <el-button type="danger" @click="stop">{{ t('kitchen.guide.stop') }}</el-button>
      </template>
      <el-button v-else-if="failed" @click="again">{{ t('kitchen.guide.retry') }}</el-button>
      <el-button v-else type="primary" :disabled="waiting" @click="begin">
        {{ t(kind === 'image' ? 'kitchen.guide.capture' : 'kitchen.guide.record') }}
      </el-button>
      <el-button v-if="!recording && !waiting && !preview" @click="emit('fallback')">{{ t('kitchen.guide.choose') }}</el-button>
    </div>
  </div>
</template>

<script setup>
import { ref, shallowRef, onBeforeUnmount, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { Microphone } from '@element-plus/icons-vue'
import { useVoiceRecorder } from '@/composables/useVoiceRecorder'
import { clockText } from './recipeSteps'

const props = defineProps({ kind: { type: String, required: true }, busy: Boolean, continuous: Boolean })
const emit = defineEmits(['accept', 'fallback', 'retake', 'segment'])
const { t } = useI18n()
const voice = useVoiceRecorder()
const waiting = ref(false)
const failed = ref('')
const recording = ref(false)
const elapsed = ref(0)
const finder = ref(null)
const preview = ref('')
const file = shallowRef(null)
let stream,
  recorder,
  ticker,
  disposed = false

function releaseCamera() {
  stream?.getTracks().forEach((track) => track.stop())
  stream = null
}

async function camera() {
  if (props.kind === 'audio') return
  waiting.value = true
  try {
    stream = await navigator.mediaDevices.getUserMedia({
      video: { facingMode: 'environment', width: { ideal: 1280 } },
      audio: props.kind === 'video',
    })
    if (disposed || document.hidden) {
      releaseCamera()
      failed.value = 'noInput'
      return
    }
    finder.value.srcObject = stream
    await finder.value.play()
  } catch {
    releaseCamera()
    failed.value = 'noInput'
  } finally {
    waiting.value = false
  }
}

let dividing = false
function divide() {
  if (!props.continuous || props.busy || !recording.value) return
  dividing = true
  stop()
}
function review(blob, ext) {
  clearInterval(ticker)
  const resume = dividing && !disposed && !document.hidden && blob?.size > 44
  dividing = false
  if (resume) {
    waiting.value = recording.value = false
    elapsed.value = 0
    emit('segment', new File([blob], 'step.' + ext, { type: blob.type }))
    begin()
    return
  }
  releaseCamera()
  waiting.value = recording.value = false
  if (disposed) return
  if (!blob || blob.size <= 44) {
    failed.value = 'failed'
    return
  }
  file.value = new File([blob], 'step.' + ext, { type: blob.type })
  preview.value = URL.createObjectURL(file.value)
}

async function begin() {
  if (waiting.value || recording.value) return
  waiting.value = true
  try {
    if (props.kind === 'image') {
      const canvas = document.createElement('canvas')
      canvas.width = finder.value.videoWidth
      canvas.height = finder.value.videoHeight
      canvas.getContext('2d').drawImage(finder.value, 0, 0)
      canvas.toBlob((blob) => review(blob, 'jpg'), 'image/jpeg', 0.9)
      return
    }
    if (props.kind === 'audio') {
      await voice.start()
      if (disposed || document.hidden) {
        await voice.stop()
        waiting.value = false
        failed.value = 'noInput'
        return
      }
    } else {
      const mimeType = ['video/mp4;codecs=avc1.42E01E,mp4a.40.2', 'video/mp4', 'video/webm;codecs=vp8,opus', 'video/webm'].find((type) =>
        MediaRecorder.isTypeSupported(type),
      )
      if (!mimeType) throw new Error('format')
      recorder = new MediaRecorder(stream, { mimeType, videoBitsPerSecond: 2500000 })
      const parts = []
      recorder.ondataavailable = ({ data }) => {
        if (data.size) parts.push(data)
      }
      recorder.onstop = () => review(new Blob(parts, { type: mimeType.split(';')[0] }), mimeType.startsWith('video/mp4') ? 'mp4' : 'webm')
      recorder.onerror = () => {
        recorder.onstop = null
        review(null)
      }
      recorder.start(1000)
    }
    waiting.value = false
    recording.value = true
    const started = Date.now()
    ticker = setInterval(() => {
      elapsed.value = Math.floor((Date.now() - started) / 1000)
      if (elapsed.value >= 120) stop()
    }, 250)
  } catch {
    releaseCamera()
    waiting.value = false
    failed.value = 'noInput'
  }
}

async function stop() {
  if (!recording.value) return
  clearInterval(ticker)
  recording.value = false
  waiting.value = true
  if (props.kind === 'audio') review(await voice.stop(), 'wav')
  else if (recorder?.state === 'recording') recorder.stop()
}

function again() {
  emit('retake')
  const recordAgain = props.kind === 'audio' && !!preview.value
  if (preview.value) URL.revokeObjectURL(preview.value)
  preview.value = failed.value = ''
  file.value = null
  elapsed.value = 0
  if (recordAgain) begin()
  else camera()
}

function onVisibility() {
  if (!document.hidden) return
  if (recording.value) stop()
  else if (stream) {
    releaseCamera()
    failed.value = 'noInput'
  }
}

onMounted(() => {
  document.addEventListener('visibilitychange', onVisibility)
  camera()
})
onBeforeUnmount(() => {
  disposed = true
  document.removeEventListener('visibilitychange', onVisibility)
  clearInterval(ticker)
  if (voice.recording.value) voice.stop()
  if (recorder?.state === 'recording') recorder.stop()
  releaseCamera()
  if (preview.value) URL.revokeObjectURL(preview.value)
})
</script>

<style scoped>
.capture,
.voice {
  display: grid;
  justify-items: center;
  text-align: center;
  gap: 16px;
  min-width: 0;
}
.capture > * {
  min-width: 0;
  max-width: 100%;
}
.capture :is(img, video) {
  width: 100%;
  max-height: 46dvh;
  object-fit: contain;
  border-radius: 14px;
  background: var(--color-bg);
}
.capture audio {
  width: 100%;
}
.voice {
  padding: 18px;
  color: var(--color-text-secondary);
}
.active {
  color: var(--color-danger);
}
.capture strong {
  font-variant-numeric: tabular-nums;
  font-size: 26px;
}
.buttons {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  justify-content: center;
}
.buttons .el-button {
  min-height: 46px;
  margin: 0;
}
</style>
