<template>
  <button ref="anchor" type="button" class="photo" :class="{ compact }" :aria-label="label" @click="show">
    <img v-if="thumb" :src="thumb" :alt="label" />
    <span v-else>{{ failed ? retry : '…' }}</span>
  </button>
  <el-dialog v-model="open" append-to-body width="min(94vw, 760px)" :title="label" destroy-on-close @closed="large = ''">
    <img v-if="large || thumb" class="full" :src="large || thumb" :alt="label" />
    <template #footer>
      <el-button v-if="failed" @click="show">{{ retry }}</el-button>
      <slot :close="close" />
      <a v-if="large" :href="large" :download="large.startsWith('data:image/png') ? 'ihomy.png' : 'ihomy.jpg'">{{ save }}</a>
    </template>
  </el-dialog>
</template>
<script setup>
import { onMounted, onBeforeUnmount, ref } from 'vue'
import { workspaceApi } from '@/api'
import { ElDialog } from 'element-plus'
import { useI18n } from 'vue-i18n'
const props = defineProps({ thread: String, picture: String, compact: Boolean })
const { locale } = useI18n()
const en = locale.value.startsWith('en')
const label = en ? 'Chat image' : '对话图片'
const retry = en ? 'Retry' : '重试'
const save = en ? 'Save image' : '保存图片'
const anchor = ref(null),
  thumb = ref(''),
  large = ref(''),
  failed = ref(false),
  open = ref(false)
let observer
async function load(preview) {
  try {
    failed.value = false
    const { dataUrl } = await workspaceApi.picture(props.thread, props.picture, preview)
    if (!/^data:image\/(?:jpeg|png);base64,/.test(dataUrl)) throw new Error()
    if (preview) thumb.value = dataUrl
    else if (open.value) large.value = dataUrl
  } catch {
    failed.value = true
  }
}
function show() {
  open.value = true
  load(false)
}
function close() {
  open.value = false
}
onMounted(() => {
  if (!window.IntersectionObserver) {
    load(true)
    return
  }
  observer = new IntersectionObserver(
    ([entry]) => {
      if (entry.isIntersecting) {
        observer.disconnect()
        load(true)
      }
    },
    { rootMargin: '100px' },
  )
  observer.observe(anchor.value)
})
onBeforeUnmount(() => observer?.disconnect())
</script>
<style scoped>
.photo {
  display: block;
  width: min(78%, 320px);
  height: clamp(124px, 28vh, 245px);
  padding: 0;
  border: 0;
  border-radius: 16px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-secondary);
  overflow: hidden;
  cursor: zoom-in;
  margin: 8px 0;
}
.photo.compact {
  width: 44px;
  height: 44px;
  border-radius: 10px;
  margin: 0;
  flex-shrink: 0;
}
.photo img {
  width: 100%;
  height: 100%;
  object-fit: contain;
  display: block;
}
.compact img {
  object-fit: cover;
}
.full {
  width: 100%;
  max-height: 65dvh;
  object-fit: contain;
}
a {
  display: inline-block;
  padding: 10px;
  color: var(--el-color-primary);
  text-decoration: none;
}
</style>
