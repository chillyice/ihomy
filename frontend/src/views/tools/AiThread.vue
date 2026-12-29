<template>
  <section class="page ai-chat-page">
    <div ref="panel" class="workspace card">
      <header>
        <el-button text circle :icon="Menu" :aria-label="t('history')" @click="openHistory" />
        <strong :title="current?.title">{{ current?.title || t('name') }}</strong>
        <el-button text circle :icon="EditPen" :aria-label="t('newChat')" :disabled="sending || preparing" @click="select(null, true)" />
        <el-button
          text
          circle
          :icon="FolderOpened"
          :aria-label="t('files')"
          :disabled="sending || preparing || recording || voiceBusy || !!picked || draw"
          @click="openOffice"
        />
        <el-button v-if="pictures.length" text circle :icon="Picture" :aria-label="t('gallery')" @click="gallery = true" />
        <router-link to="#lab" class="lab" :aria-label="t('lab')"
          ><el-icon><Operation /></el-icon><span>{{ t('lab') }}</span></router-link
        >
      </header>
      <main ref="feed" @scroll="following = feed.scrollHeight - feed.scrollTop - feed.clientHeight < 80">
        <div v-if="loading && !rows.length" class="welcome" role="status">{{ t('loadingChat') }}</div>
        <div v-else-if="!rows.length" class="welcome">
          <div class="spark">
            <el-icon :size="30"><MagicStick /></el-icon>
          </div>
          <h2>{{ t('hello') }}</h2>
          <p>{{ t('private') }}</p>
          <div v-if="!draft.trim() && !picked && !draw" class="ideas">
            <button
              v-for="k in ['files', 'pickPhoto', 'paint', 'code']"
              :key="k"
              :disabled="sending || recording || voiceBusy || preparing"
              @click="chooseIdea(k)"
            >
              <el-icon><component :is="{ files: FolderOpened, pickPhoto: Picture, paint: MagicStick, code: Monitor }[k]" /></el-icon>
              <span>{{ t(k) }}</span>
              <el-icon><Right /></el-icon>
            </button>
          </div>
        </div>
        <article v-for="(row, i) in rows" :key="row.id">
          <AiPicture
            v-if="row.sourceImage"
            class="sent-image"
            :thread="row.threadId"
            :picture="row.sourceImage"
            :compact="i > 0 && [rows[i - 1].sourceImage, rows[i - 1].outputImage].includes(row.sourceImage)"
          />
          <div class="question">{{ row.prompt }}</div>
          <div v-if="row.status === 'RUNNING'" class="stream" aria-busy="true">{{ row.reply || t('working') }}</div>
          <div v-else class="markdown-body answer" v-html="html(row.reply)"></div>
          <AiPicture v-if="row.status === 'DONE' && row.outputImage" :thread="row.threadId" :picture="row.outputImage" />
          <small v-if="['FAILED', 'STOPPED'].includes(row.status)">{{ t(row.status) }}</small>
          <div v-if="row.status !== 'RUNNING'" class="actions">
            <template v-if="row.status === 'DONE' && (row.outputImage || row.sourceImage)">
              <el-button text :disabled="sending || running || preparing" @click="attach(row.outputImage || row.sourceImage, false)">{{
                t('ask')
              }}</el-button>
              <el-button text :disabled="sending || running || preparing" @click="attach(row.outputImage || row.sourceImage, true)">{{
                t('modify')
              }}</el-button></template
            >
            <el-button
              v-if="!row.outputImage && !draft && !picked"
              text
              size="small"
              :disabled="sending || running || recording || preparing"
              @click="reuse(row)"
              >{{ t('editMessage') }}</el-button
            >
            <el-button v-if="row.reply" text size="small" @click="copy(row.reply)">{{ t('copy') }}</el-button>
            <el-button
              v-if="!draw && !picked && !row.outputImage && i === rows.length - 1"
              text
              size="small"
              :disabled="sending || !remaining"
              @click="send(row)"
              >{{ t('again') }}</el-button
            >
          </div>
        </article>
      </main>
      <button v-if="!following && rows.length" class="jump" :aria-label="t('latest')" @click="jump">
        <el-icon><ArrowDown /></el-icon>
      </button>
      <footer>
        <div v-if="error" role="alert">
          {{ error }} <el-button link @click="recover">{{ t('reload') }}</el-button>
        </div>
        <small v-if="recording && draft" role="status">{{ t('recording') }}</small>
        <el-dialog v-model="viewLocal" append-to-body width="min(94vw,760px)" :title="t('preview')" destroy-on-close
          ><img v-if="localUrl" class="full-preview" :src="localUrl" :alt="t('preview')"
        /></el-dialog>
        <input hidden ref="csvInput" type="file" accept=".csv,text/csv" @change="chooseCsv" />
        <el-dialog
          v-model="csvOpen"
          append-to-body
          width="min(92vw,420px)"
          :title="t('csv')"
          :close-on-click-modal="false"
          :show-close="!preparing"
          :close-on-press-escape="!preparing"
          @closed="csvFile = null"
        >
          <div class="csv-options">
            <strong>{{ csvFile?.name }}</strong>
            <span>{{ t('csvHelp') }}</span>
            <label><input type="checkbox" v-model="refunds" :disabled="preparing" /> {{ t('refund') }}</label>
            <label><input type="checkbox" v-model="lineChart" :disabled="preparing" /> {{ t('line') }}</label>
            <div v-if="csvError" role="alert">{{ csvError }}</div>
          </div>
          <template #footer
            ><el-button :disabled="preparing" @click="csvOpen = false">{{ t('removePic') }}</el-button>
            <el-button type="primary" :loading="preparing" @click="analyze">{{ t('toDraft') }}</el-button></template
          >
        </el-dialog>
        <input hidden ref="library" type="file" accept="image/*" @change="pick" />
        <input hidden ref="camera" type="file" capture="environment" accept="image/*" @change="pick" />
        <el-drawer v-model="menu" append-to-body direction="btt" size="min(72dvh,350px)" :title="t('add')">
          <div class="add-options">
            <el-button text :disabled="!!picked || draw || recording || voiceBusy" @click="openOffice"
              ><el-icon><FolderOpened /></el-icon>{{ t('office') }}</el-button
            >
            <el-button text :disabled="!!picked || draw" @click="csvInput.click()"
              ><el-icon><Document /></el-icon>{{ t('csv') }}</el-button
            >
            <el-button text @click="library.click()"
              ><el-icon><Picture /></el-icon>{{ t('library') }}</el-button
            >
            <el-button text @click="camera.click()"
              ><el-icon><Camera /></el-icon>{{ t('camera') }}</el-button
            >
            <el-button text @click="toggleDraw"
              ><el-icon><MagicStick /></el-icon>{{ draw ? t('chat') : t('paint') }}</el-button
            >
          </div></el-drawer
        >
        <div class="picbar" v-if="preparing || picked || reference || draw">
          <button v-if="localUrl" type="button" class="view-local" @click="viewLocal = true">
            <img :src="localUrl" :alt="t('preview')" />
          </button>
          <AiPicture v-else-if="reference" :key="reference" :thread="id" :picture="reference" compact />
          <a v-if="picked?.name === 'chart.png'" :href="localUrl" download="chart.png">{{ t('saveChart') }}</a>
          <span>{{ preparing ? t('working') : draw ? (picked || reference ? t('modify') : t('paint')) : t('ask') }}</span>
          <el-button text :disabled="sending || preparing" @click="attach(null, false)">{{ t('removePic') }}</el-button>
        </div>
        <div class="compose" :class="{ expanded: draft.length > 32 || draft.includes('\n') }">
          <el-button
            circle
            :icon="Plus"
            :aria-label="t('add')"
            :aria-expanded="menu"
            :disabled="sending || preparing || running || loading"
            @click="menu = !menu"
          />
          <el-button
            circle
            :type="recording ? 'danger' : 'default'"
            :disabled="voiceBusy || sending"
            :aria-label="t('voice')"
            :aria-pressed="recording"
            @click="voice"
            ><el-icon><Microphone /></el-icon
          ></el-button>
          <textarea
            ref="input"
            v-model="draft"
            maxlength="8000"
            rows="1"
            :placeholder="recording ? t('recording') : draw ? t('drawHint') : reference || picked ? t('imageHint') : t('hint')"
            @keydown="keydown"
          />
          <el-button v-if="running" type="danger" round @click="stop">{{ t('stop') }}</el-button>
          <el-button
            v-else
            type="primary"
            circle
            :icon="Top"
            :loading="sending"
            :aria-label="t('send')"
            :disabled="
              !draft.trim() || !remaining || voiceBusy || recording || loading || preparing || !target || (draw && !imageRemaining)
            "
            @click="send()"
          />
        </div>
        <small>{{
          draw
            ? imageProvider
              ? t('quota', { provider: imageProvider, n: imageRemaining })
              : t('noImage')
            : provider
              ? t('notice', { provider, remaining })
              : t('unavailable')
        }}</small>
      </footer>
    </div>
    <el-dialog
      v-model="office"
      fullscreen
      append-to-body
      :show-close="false"
      :aria-label="t('office')"
      :style="{ padding: 0 }"
      destroy-on-close
      class="ai-office-dialog"
    >
      <AiOffice v-if="office" :room="8000 - draft.length - (draft ? 2 : 0)" @draft="quoteOffice" @close="office = false" />
    </el-dialog>
    <el-drawer v-model="gallery" append-to-body direction="btt" size="74dvh" :title="t('gallery')">
      <div class="media-grid">
        <div v-for="pic in pictures" :key="pic">
          <AiPicture :thread="id" :picture="pic" />
          <div class="controls">
            <el-button text :disabled="sending || running || !!picked" @click="usePhoto(pic, false)">{{ t('ask') }}</el-button
            ><el-button text :disabled="sending || running || !!picked" @click="usePhoto(pic, true)">{{ t('modify') }}</el-button>
          </div>
        </div>
      </div></el-drawer
    >
    <el-drawer v-model="drawer" append-to-body direction="ltr" size="min(88vw, 360px)" :title="t('history')">
      <input class="find-thread" type="search" v-model="search" :aria-label="t('find')" :placeholder="t('find')" />
      <p v-if="!filtered.length">{{ t('empty') }}</p>
      <div v-for="thread in filtered" :key="thread.threadId" class="history">
        <button :disabled="sending" @click="select(thread.threadId)">{{ thread.title }}</button>
        <el-button text :icon="Edit" :aria-label="t('rename')" @click="edit(thread)" />
        <el-button text :icon="Delete" :aria-label="t('remove')" @click="remove(thread)" />
      </div>
    </el-drawer>
  </section>
</template>
<script setup>
import { defineAsyncComponent, watch, ref, computed, nextTick, onMounted, onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  Menu,
  Picture,
  FolderOpened,
  Camera,
  Document,
  Plus,
  Top,
  Delete,
  Edit,
  MagicStick,
  Microphone,
  Operation,
  ArrowDown,
  EditPen,
  Monitor,
  Right,
} from '@element-plus/icons-vue'
import { ElMessageBox, ElMessage, ElDialog } from 'element-plus'
import { workspaceApi as api, aiApi } from '@/api'
import { pollReply, watchReply } from '@/api/aiEvents'
import { useVoiceRecorder } from '@/composables/useVoiceRecorder'
import { renderMarkdown, highlightMarkdown } from '@/utils/markdown'
import AiPicture from './AiPicture.vue'
const zh = {
  files: '文件与成果',
  pickPhoto: '选择图片提问',
  gallery: '对话图片',
  find: '搜索对话标题',
  drawHint: '描述想要的图片…',
  imageHint: '想问这张图什么？',
  editMessage: '编辑',
  office: '文件与报告 · Word / Excel / PDF',
  csv: 'CSV 快速分析',
  csvHelp: '请用单一币种的 UTF-8 表格，包含日期、金额列，最多 2 MB。空金额排除，负数视为退款。只把汇总和图表放入草稿。',
  refund: '计入退款',
  line: '使用折线图（默认柱形图）',
  toDraft: '加入草稿',
  saveChart: '保存 PNG',
  shorten: '请缩短草稿后重试',
  csvSize: '请选择不超过 2 MB 的 CSV',
  add: '添加附件或生成图片',
  preview: '预览附件',
  library: '相册',
  camera: '拍照',
  chat: '切回聊天',
  paint: '生成图片',
  modify: '修改图片',
  ask: '看图追问',
  removePic: '取消',
  noImage: '请先配置家庭绘图模型',
  quota: '发送至 {provider} · 今日剩余 {n} 张',
  bill: '将向 {provider} 发送描述和所选图片，生成 1 张图片，可能产生费用。今日剩余 {n} 张。',
  badPic: '无法读取图片，请选择较小的 JPG 或 PNG。',
  name: 'AI 聊天',
  latest: '回到最新消息',
  history: '历史',
  newChat: '新对话',
  lab: '测试台',
  hello: '今天想一起做点什么？',
  private: '对话仅自己可见。请勿输入密码或敏感资料。',
  write: '帮我梳理工作周报',
  plan: '安排周末家庭活动',
  code: '帮我检查代码',
  loadingChat: '正在加载对话…',
  reconnecting: '网络不稳定，正在重新连接…',
  working: '正在生成…',
  FAILED: '回复中断，可重新生成',
  STOPPED: '已停止',
  copy: '复制',
  copied: '已复制',
  again: '重新生成',
  reload: '重新同步',
  voice: '语音输入',
  recording: '正在录音，再点一次结束',
  hint: '输入消息…',
  stop: '停止',
  send: '发送',
  notice: '发送至 {provider} · 今日剩余 {remaining} 轮',
  unavailable: '聊天模型未就绪，请检查家庭 AI 设置',
  empty: '还没有对话',
  rename: '修改标题',
  remove: '删除对话',
  confirm: '确定删除整段对话？删除后无法恢复。',
  fail: '暂时无法同步，请重试',
  mic: '无法转录，请检查麦克风和语音配置',
  copyCode: '复制代码',
  manual: '请长按选择文字复制',
}
const en = {
  files: 'Files & results',
  pickPhoto: 'Ask about a photo',
  gallery: 'Chat images',
  find: 'Search chat titles',
  drawHint: 'Describe an image…',
  imageHint: 'Ask about this image…',
  editMessage: 'Edit',
  office: 'Files & reports · Word / Excel / PDF',
  csv: 'Quick CSV',
  csvHelp:
    'UTF-8 CSV, up to 2 MB. Include date and amount columns in one currency. Blank amounts are skipped and negatives count as refunds. Only totals and the chart go into the draft.',
  refund: 'Include refunds',
  line: 'Line chart instead of bars',
  toDraft: 'Add to draft',
  saveChart: 'Save PNG',
  shorten: 'Shorten the draft and retry',
  csvSize: 'Choose a CSV up to 2 MB',
  add: 'Attach a file or generate an image',
  preview: 'Preview attachment',
  library: 'Photos',
  camera: 'Camera',
  chat: 'Chat',
  paint: 'Create image',
  modify: 'Edit image',
  ask: 'Ask about image',
  removePic: 'Cancel',
  noImage: 'Configure an image model first',
  quota: 'Send to {provider} · {n} images left',
  bill: 'Send your prompt and any selected image to {provider} to create one image? Charges may apply. {n} left today.',
  badPic: 'Cannot read image. Try a smaller JPEG or PNG.',
  name: 'AI Chat',
  latest: 'Latest message',
  history: 'History',
  newChat: 'New',
  lab: 'Lab',
  hello: 'What can we work on?',
  private: 'Only you can see these chats. Avoid sharing sensitive details.',
  write: 'Draft a weekly report',
  plan: 'Plan a family weekend',
  code: 'Review my code',
  loadingChat: 'Loading conversation…',
  reconnecting: 'Connection interrupted. Reconnecting…',
  working: 'Generating…',
  FAILED: 'Interrupted. Try again.',
  STOPPED: 'Stopped',
  copy: 'Copy',
  copied: 'Copied',
  again: 'Regenerate',
  reload: 'Sync',
  voice: 'Voice input',
  recording: 'Recording. Tap again to finish.',
  hint: 'Message AI…',
  stop: 'Stop',
  send: 'Send',
  notice: 'Sent to {provider} · {remaining} turns left today',
  unavailable: 'Check your family AI settings',
  empty: 'No conversations yet',
  rename: 'Rename',
  remove: 'Delete',
  confirm: 'Delete this conversation permanently?',
  fail: 'Could not sync. Try again.',
  mic: 'Check microphone and speech settings',
  copyCode: 'Copy code',
  manual: 'Select text to copy manually',
}
const { t } = useI18n({ useScope: 'local', messages: { 'zh-CN': zh, zh, en } })
const AiOffice = defineAsyncComponent(() => import('./AiOffice.vue'))
const office = ref(false)
function openOffice() {
  menu.value = false
  office.value = true
}
function quoteOffice(text) {
  resetPhoto()
  draft.value = [draft.value, text].filter(Boolean).join('\n\n')
  office.value = false
  nextTick(() => input.value?.focus())
}
const menu = ref(false),
  library = ref(),
  camera = ref(),
  picked = ref(),
  localUrl = ref(''),
  reference = ref(null),
  draw = ref(false),
  preparing = ref(false),
  imageProvider = ref(''),
  imageRemaining = ref(0)
const target = computed(() => (draw.value ? imageProvider.value : provider.value))
const viewLocal = ref(false)
const csvInput = ref(),
  csvFile = ref(null),
  csvOpen = ref(false),
  csvError = ref(''),
  refunds = ref(true),
  lineChart = ref(false)
function chooseCsv(e) {
  const file = e.target.files[0]
  e.target.value = ''
  menu.value = false
  if (!file) return
  if (file.size > 2097152 || !file.name.toLowerCase().endsWith('.csv')) {
    error.value = t('csvSize')
    return
  }
  csvError.value = ''
  csvFile.value = file
  csvOpen.value = true
}
async function analyze() {
  if (preparing.value || !csvFile.value) return
  const n = epoch
  preparing.value = true
  csvError.value = ''
  try {
    const { summary, png } = await api.analyzeCsv(csvFile.value, refunds.value, lineChart.value)
    if (!alive || epoch !== n) return
    const next = [draft.value, summary].filter(Boolean).join('\n\n')
    if (next.length > 8000) throw new Error(t('shorten'))
    const chart = new File([Uint8Array.from(atob(png), (c) => c.charCodeAt(0))], 'chart.png', { type: 'image/png' })
    resetPhoto()
    picked.value = chart
    localUrl.value = URL.createObjectURL(chart)
    draft.value = next
    csvOpen.value = false
    error.value = ''
  } catch (e) {
    csvError.value = e?.message || t('fail')
  } finally {
    preparing.value = false
  }
}
function toggleDraw() {
  draw.value = !draw.value
  menu.value = false
  input.value?.focus()
}
function resetPhoto() {
  viewLocal.value = false
  if (localUrl.value) URL.revokeObjectURL(localUrl.value)
  localUrl.value = ''
  picked.value = null
  reference.value = null
  draw.value = false
  menu.value = false
}
onBeforeUnmount(resetPhoto)
function attach(pic, paint) {
  resetPhoto()
  reference.value = pic
  draw.value = paint
  input.value?.focus()
}
async function pick(e) {
  const file = e.target.files[0]
  e.target.value = ''
  menu.value = false
  if (!file || preparing.value || sending.value || running.value) return
  const n = epoch
  preparing.value = true
  const url = URL.createObjectURL(file)
  try {
    if (file.size > 32 * 1024 * 1024 || file.type.includes('svg')) throw new Error()
    const img = new Image()
    img.src = url
    await img.decode()
    const scale = Math.min(1, 1600 / Math.max(img.naturalWidth, img.naturalHeight))
    const canvas = document.createElement('canvas')
    canvas.width = Math.max(1, Math.round(img.naturalWidth * scale))
    canvas.height = Math.max(1, Math.round(img.naturalHeight * scale))
    const ctx = canvas.getContext('2d')
    ctx.fillStyle = 'white'
    ctx.fillRect(0, 0, canvas.width, canvas.height)
    ctx.drawImage(img, 0, 0, canvas.width, canvas.height)
    const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.9))
    if (!blob) throw new Error()
    if (!alive || epoch !== n) return
    const mode = draw.value
    resetPhoto()
    draw.value = mode
    picked.value = new File([blob], 'picture.jpg', { type: 'image/jpeg' })
    localUrl.value = URL.createObjectURL(blob)
    error.value = ''
  } catch {
    if (n === epoch) error.value = t('badPic')
  } finally {
    URL.revokeObjectURL(url)
    preparing.value = false
  }
}
function continueWith(row) {
  if (!picked.value && row?.status === 'DONE') reference.value = row.outputImage || row.sourceImage || null
}
const threads = ref([]),
  rows = ref([]),
  id = ref(null),
  provider = ref(''),
  remaining = ref(0),
  draft = ref(''),
  error = ref(''),
  drawer = ref(false),
  sending = ref(false),
  loading = ref(false),
  recording = ref(false),
  voiceBusy = ref(false),
  feed = ref(),
  input = ref()
const current = computed(() => threads.value.find((x) => x.threadId === id.value))
const running = computed(() => rows.value.at(-1)?.status === 'RUNNING')
watch(draft, async () => {
  await nextTick()
  const el = input.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = Math.min(el.scrollHeight, 120) + 'px'
})
const panel = ref()
function resizePanel() {
  const view = window.visualViewport
  if (!view || !panel.value) return
  const gap = Math.max(0, window.innerHeight - view.height - view.offsetTop)
  panel.value.style.setProperty('--ai-keyboard', gap + 'px')
}
const recorder = useVoiceRecorder()
const following = ref(true)
const drafts = new Map()
function jump() {
  following.value = true
  if (feed.value) feed.value.scrollTop = feed.value.scrollHeight
}
let epoch = 0,
  controller,
  alive = true,
  timer,
  uncertain
const html = (s) => renderMarkdown(s, { FORBID_TAGS: ['img', 'video', 'audio', 'iframe', 'style'] })
async function copy(s) {
  try {
    await navigator.clipboard.writeText(s)
    ElMessage.success(t('copied'))
  } catch {
    ElMessage.warning(t('manual'))
  }
}
async function render() {
  await nextTick()
  const root = feed.value
  if (!root) return
  if (following.value) root.scrollTop = root.scrollHeight
  if (running.value) return
  await highlightMarkdown(root)
  for (const pre of root.querySelectorAll('pre')) {
    if (pre.querySelector('button')) continue
    const code = pre.querySelector('code')
    if (!code) continue
    const button = document.createElement('button')
    button.textContent = t('copyCode')
    button.onclick = () => copy(code.textContent)
    pre.prepend(button)
  }
}
function fail(e) {
  error.value = e?.message || t('fail')
}
const search = ref(''),
  gallery = ref(false)
const filtered = computed(() => threads.value.filter((row) => row.title.toLowerCase().includes(search.value.trim().toLowerCase())))
const pictures = computed(() =>
  [...new Set(rows.value.flatMap((r) => [r.sourceImage, r.status === 'DONE' ? r.outputImage : null]).filter(Boolean))].reverse(),
)
function usePhoto(pic, paint) {
  gallery.value = false
  attach(pic, paint)
}
function reuse(row) {
  attach(row.sourceImage, false)
  draft.value = row.prompt
}
function openHistory() {
  search.value = ''
  drawer.value = true
  refresh()
}
function chooseIdea(k) {
  if (k === 'files') return openOffice()
  if (k === 'pickPhoto') return library.value.click()
  if (k === 'paint') return toggleDraw()
  draft.value = t(k)
  input.value?.focus()
}
async function refresh() {
  try {
    const data = await api.threads()
    threads.value = data.threads
    remaining.value = data.remaining
    provider.value = data.provider
    imageProvider.value = data.imageProvider
    imageRemaining.value = data.imageRemaining || 0
  } catch (e) {
    fail(e)
  }
}
async function select(key, fresh = false) {
  if (sending.value || !alive || recording.value || voiceBusy.value) return
  controller?.abort()
  const n = ++epoch
  drawer.value = false
  gallery.value = false
  const changed = key !== id.value
  if (changed || fresh) resetPhoto()
  drafts.set(id.value, draft.value)
  id.value = key
  if (changed || fresh || !key) rows.value = []
  draft.value = fresh ? '' : drafts.get(key) || ''
  error.value = ''
  following.value = true
  loading.value = !!key
  if (!key) {
    if (n > 1) input.value?.focus()
    return
  }
  try {
    const data = await api.history(key)
    if (n !== epoch) return
    rows.value = data
    if (changed) continueWith(data.at(-1))
    render()
    if (running.value) follow(n)
  } catch (e) {
    if (n === epoch) fail(e)
  } finally {
    if (n === epoch) loading.value = false
  }
}
function update(row) {
  if (rows.value.at(-1)?.id !== row.id || !running.value) return
  rows.value[rows.value.length - 1] = row
  render()
  if (!running.value) {
    continueWith(row)
    refresh()
  }
}
async function follow(n) {
  const run = rows.value.at(-1).id
  controller = new AbortController()
  const signal = controller.signal
  try {
    await watchReply(run, signal, update)
  } catch {
    /* authenticated snapshot fallback */
  }
  const active = () => alive && n === epoch && running.value && !signal.aborted
  const notice = t('reconnecting')
  try {
    await pollReply(
      () => api.get(run),
      active,
      (row) => {
        if (error.value === notice) error.value = ''
        update(row)
      },
      () => {
        error.value = notice
      },
    )
  } catch (e) {
    if (active()) fail(e)
  }
}
function keydown(e) {
  if (e.key === 'Enter' && !e.isComposing && !e.shiftKey && matchMedia('(pointer:fine)').matches) {
    e.preventDefault()
    send()
  }
}
async function send(retry) {
  const prompt = retry?.prompt || draft.value.trim()
  if (
    !prompt ||
    running.value ||
    sending.value ||
    loading.value ||
    recording.value ||
    voiceBusy.value ||
    !remaining.value ||
    preparing.value ||
    !(retry ? provider.value : target.value)
  )
    return
  sending.value = true
  error.value = ''
  try {
    const paint = !retry && draw.value
    if (paint) {
      if (!imageRemaining.value) return
      try {
        await ElMessageBox.confirm(t('bill', { provider: imageProvider.value, n: imageRemaining.value }), t('paint'))
      } catch {
        return
      }
      if (!alive) return
    }
    const sourceImage = retry ? retry.sourceImage : reference.value
    const key = JSON.stringify([id.value, prompt, retry?.id, paint, sourceImage, !retry && localUrl.value])
    if (uncertain?.key !== key) uncertain = { key, id: crypto.randomUUID() }
    const body = { id: uncertain.id, threadId: id.value, prompt, retryOf: retry?.id, sourceImage, draw: paint }
    const row = !retry && picked.value ? await api.sendPicture(body, picked.value) : await api.send(body)
    if (!retry) resetPhoto()
    continueWith(row)
    if (!alive) return
    uncertain = null
    drafts.delete(id.value)
    id.value = row.threadId
    rows.value.push(row)
    following.value = true
    if (!retry && draft.value.trim() === prompt) draft.value = ''
    refresh()
    render()
    if (running.value) follow(epoch)
  } catch (e) {
    fail(e)
  } finally {
    sending.value = false
  }
}
async function stop() {
  try {
    const r = await api.stop(rows.value.at(-1).id)
    update(r)
  } catch (e) {
    fail(e)
  }
}
async function recover() {
  const n = epoch
  await refresh()
  if (!alive || n !== epoch || sending.value || recording.value || voiceBusy.value || (error.value && !provider.value)) return
  const saved = draft.value
  const key = id.value || (n || saved || picked.value || preparing.value || draw.value ? null : threads.value[0]?.threadId)
  if (key && !threads.value.some((item) => item.threadId === key)) {
    await select(null)
    return
  }
  await select(key)
  if (alive && epoch === n + 1 && !draft.value) draft.value = saved
}
async function edit(row) {
  try {
    const result = await ElMessageBox.prompt(t('rename'), { inputValue: row.title, inputValidator: (x) => !!x?.trim() && x.length <= 80 })
    if (!alive) return
    await api.rename(row.threadId, result.value.trim())
    refresh()
  } catch (e) {
    if (e instanceof Error) fail(e)
  }
}
async function remove(row) {
  try {
    await ElMessageBox.confirm(t('confirm'))
    if (!alive) return
    await api.remove(row.threadId)
    if (row.threadId === id.value) await select(null)
    drafts.delete(row.threadId)
    refresh()
  } catch (e) {
    if (e instanceof Error) fail(e)
  }
}
async function voice() {
  if (voiceBusy.value) return
  voiceBusy.value = true
  const n = epoch
  try {
    if (!recording.value) {
      if (error.value === t('mic')) error.value = ''
      await recorder.start()
      if (!alive || n !== epoch) {
        await recorder.stop()
        return
      }
      recording.value = true
      timer = setTimeout(voice, 55000)
      return
    }
    clearTimeout(timer)
    recording.value = false
    const blob = await recorder.stop()
    if (!alive || n !== epoch || blob.size <= 44) throw new Error()
    const r = await aiApi.transcribe(new File([blob], 'voice.wav', { type: blob.type }))
    if (!r?.text?.trim()) throw new Error()
    if (alive && n === epoch) draft.value = (draft.value + r.text).slice(0, 8000)
  } catch (reason) {
    if (!alive || n !== epoch || reason === 'cancel' || reason === 'close' || reason?.name === 'AbortError') return
    error.value = t('mic')
  } finally {
    voiceBusy.value = false
  }
}
function resume() {
  if (office.value) return
  if (!document.hidden && !csvOpen.value && !preparing.value && !sending.value && !loading.value && !recording.value && !voiceBusy.value)
    recover()
}
onMounted(() => {
  window.visualViewport?.addEventListener('resize', resizePanel)
  resizePanel()
  recover()
  document.addEventListener('visibilitychange', resume)
  window.addEventListener('online', resume)
})
onBeforeUnmount(() => {
  window.visualViewport?.removeEventListener('resize', resizePanel)
  alive = false
  epoch++
  controller?.abort()
  clearTimeout(timer)
  if (recording.value) recorder.stop()
  document.removeEventListener('visibilitychange', resume)
  window.removeEventListener('online', resume)
})
</script>
<style scoped>
.workspace {
  display: flex;
  flex-direction: column;
  position: relative;
  height: calc(100dvh - 154px);
  min-height: 220px;
  padding: 0;
  overflow: hidden;
  color: var(--el-text-color-primary);
}
header,
.compose,
.history,
.actions,
.ideas {
  display: flex;
  align-items: center;
  gap: 8px;
}
header {
  padding: 10px 14px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
header strong,
.history button:first-child {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  min-width: 0;
}
header a,
small,
.welcome p {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
main {
  flex: 1;
  overflow: auto;
  overscroll-behavior: contain;
  padding: 0 16px;
}
article,
footer,
.welcome {
  max-width: 780px;
  margin: auto;
  width: 100%;
  box-sizing: border-box;
}
article {
  padding: 20px 0;
  overflow-wrap: anywhere;
  line-height: 1.75;
}
.welcome {
  text-align: center;
  padding: clamp(28px, 12vh, 130px) 0 20px;
}
.welcome .el-icon {
  color: var(--el-color-primary);
}
.ideas {
  justify-content: center;
  flex-wrap: wrap;
  margin-top: 24px;
}
.ideas button,
.history button:first-child,
.answer :deep(pre button) {
  font: inherit;
  color: inherit;
  background: transparent;
  border: 1px solid var(--el-border-color);
  border-radius: 16px;
  padding: 10px 14px;
  cursor: pointer;
  font-size: 14px;
}
.history button:first-child {
  text-align: left;
  border: none;
}
.ideas button:hover,
.history button:hover {
  background: var(--el-fill-color-light);
}
.question,
.stream {
  white-space: pre-wrap;
}
.question {
  width: fit-content;
  max-width: 88%;
  margin: 0 0 20px auto;
  background: var(--el-color-primary-light-9);
  border-radius: 18px 18px 4px 18px;
  padding: 10px 16px;
}
.answer :deep(pre) {
  overflow: auto;
}
.answer :deep(pre button) {
  display: block;
  font-size: 12px;
  padding: 4px 10px;
  margin-bottom: 8px;
}
footer {
  padding: 8px 14px max(10px, env(safe-area-inset-bottom));
  text-align: center;
}
.compose {
  padding: 10px;
  border: 1px solid var(--el-border-color);
  border-radius: 22px;
  margin-bottom: 6px;
}
.compose:focus-within {
  border-color: var(--el-color-primary);
}
textarea {
  flex: 1;
  min-width: 0;
  resize: none;
  border: none;
  background: transparent;
  color: inherit;
  font: inherit;
  font-size: 16px;
  outline: none;
}
[role='alert'] {
  color: var(--el-color-danger);
}
@media (max-width: 600px) {
  header {
    padding: 6px;
    gap: 3px;
  }
  header strong {
    font-size: 14px;
  }
  header .el-button {
    margin: 0;
    padding: 7px;
  }
  .workspace {
    --ai-keyboard: 0px;
    height: calc(100dvh - 124px - var(--ai-keyboard));
  }
  .compose .el-button {
    min-width: 42px;
    height: 42px;
  }
  .welcome h2 {
    font-size: 20px;
  }
}

.workspace {
  position: relative;
  min-height: 210px;
}
.lab,
.jump,
.spark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
}
.lab {
  gap: 6px;
  min-width: 42px;
  min-height: 42px;
  text-decoration: none;
}
.lab .el-icon {
  font-size: 19px;
}
.spark {
  width: 54px;
  height: 54px;
  background: var(--el-color-primary-light-9);
  border-radius: 18px;
}
.welcome h2 {
  margin: 14px 0 8px;
  letter-spacing: -0.02em;
}
.welcome p {
  margin: 0;
  line-height: 1.55;
}
.welcome .ideas {
  max-width: 326px;
  margin: 26px auto 0;
  display: grid;
  gap: 10px;
}
.ideas button {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  min-height: 49px;
  text-align: left;
  background: var(--el-bg-color);
  border-radius: 16px;
  border-color: var(--el-border-color-lighter);
}
.ideas .el-icon {
  font-size: 18px;
}
.ideas span {
  flex: 1;
}
.ideas .el-icon:last-child {
  color: var(--el-text-color-secondary);
}
.question {
  margin-bottom: 14px;
}
article {
  padding: 14px 0;
}
.actions {
  flex-wrap: wrap;
  margin-top: 8px;
  gap: 4px;
}
.actions .el-button {
  margin: 0;
  color: var(--el-text-color-regular);
  min-height: 42px;
  padding: 0 7px;
  font-size: 13px;
}
.answer :deep(pre button) {
  position: sticky;
  left: 0;
}
.compose {
  background: var(--el-fill-color-light);
  padding: 6px 8px;
  border-color: transparent;
  align-items: flex-end;
  border-radius: 26px;
}
.compose textarea {
  line-height: 22px;
  padding: 9px 0;
  min-height: 22px;
}
.compose :deep(.el-button) {
  margin: 0;
  width: 40px;
  height: 40px;
  font-size: 17px;
}
.compose :deep(.el-button.is-round) {
  width: auto;
  font-size: 14px;
}
footer small {
  display: block;
  line-height: 1.4;
  overflow-wrap: anywhere;
  font-size: 12px;
}
.jump {
  position: absolute;
  bottom: 108px;
  right: 20px;
  z-index: var(--z-content);
  width: 42px;
  height: 42px;
  border-radius: 50%;
  background: var(--el-bg-color);
  color: var(--el-text-color-primary);
  box-shadow: var(--el-box-shadow-light);
  border: 1px solid var(--el-border-color-lighter);
  cursor: pointer;
}
.history {
  min-height: 52px;
}
.history .el-button {
  margin: 0;
  min-width: 40px;
  min-height: 42px;
}
@media (max-width: 600px) {
  header strong {
    text-align: center;
  }
  header .lab span {
    display: none;
  }
  header :deep(.el-button) {
    min-height: 42px;
  }
  footer {
    padding: 6px 8px 8px;
  }
  .welcome {
    padding: clamp(16px, 7vh, 72px) 2px 20px;
  }
  .workspace {
    box-shadow: none;
  }
  main {
    padding: 0 12px;
  }
}
@media (max-height: 500px) {
  .welcome {
    padding: 12px 0;
  }
  .welcome .spark,
  .welcome p {
    display: none;
  }
  .welcome h2 {
    margin: 0;
    font-size: 17px;
  }
  .welcome .ideas {
    margin-top: 12px;
  }
  header {
    padding-block: 0;
  }
  footer small {
    font-size: 11px;
  }
}
.workspace {
  container-type: size;
}
.ideas button {
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
}
.compose textarea {
  box-sizing: border-box;
}
.stream::after {
  content: '';
  display: inline-block;
  width: 7px;
  height: 7px;
  margin-left: 5px;
  border-radius: 50%;
  background: var(--el-color-primary);
}
@container (height < 350px) {
  .welcome .spark,
  .welcome p {
    display: none;
  }
  .welcome {
    padding: 10px 0;
  }
  .welcome h2 {
    font-size: 16px;
    margin: 6px auto;
  }
  .welcome .ideas {
    display: none;
  }
  footer {
    padding: 4px 8px;
  }
  .compose textarea {
    max-height: 68px;
  }
}
@media (max-width: 600px) {
  .compose.expanded {
    flex-wrap: wrap;
    row-gap: 0;
    border-radius: 18px;
  }
  .compose.expanded textarea {
    flex: 0 0 100%;
    order: -1;
    padding-inline: 6px;
  }
  .compose.expanded :deep(.el-button:last-child) {
    margin-left: auto;
  }
}
article :deep(.photo.sent-image) {
  margin-left: auto;
  margin-bottom: 6px;
}
.csv-options {
  display: grid;
  gap: 12px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
.csv-options label {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 44px;
}
.csv-options input {
  width: 20px;
  height: 20px;
}
.picbar a {
  color: var(--el-color-primary);
}
.picbar {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  font-size: 14px;
  padding-block: 4px;
}
.view-local {
  padding: 0;
  display: flex;
  background: transparent;
  border: 0;
  cursor: zoom-in;
}
.full-preview {
  width: 100%;
  max-height: 65dvh;
  object-fit: contain;
}
.picbar img {
  width: 52px;
  height: 52px;
  object-fit: cover;
  border-radius: 10px;
}
.picbar .el-button,
.compose .el-button + .el-button {
  margin: 0;
}
.picbar .el-button {
  min-height: 42px;
}
:global(.ai-office-dialog .el-dialog__header) {
  display: none;
}
:global(.el-overlay-dialog .el-dialog.ai-office-dialog.is-fullscreen) {
  width: 100% !important;
  max-width: 100% !important;
  margin: 0 !important;
  height: 100dvh !important;
  max-height: 100dvh !important;
  border-radius: 0 !important;
}
:global(.el-overlay-dialog .el-dialog.ai-office-dialog.is-fullscreen > .el-dialog__body) {
  padding: 0 !important;
  height: 100dvh !important;
  max-height: 100dvh !important;
  overflow: hidden !important;
}
.find-thread {
  display: block;
  width: 100%;
  border: 1px solid var(--el-border-color);
  border-radius: 14px;
  padding: 12px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-primary);
  font: inherit;
  font-size: 16px;
  box-sizing: border-box;
  margin-bottom: 12px;
}
.add-options {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  max-width: 620px;
  margin-inline: auto;
}
.add-options .el-button {
  margin: 0;
  justify-content: flex-start;
  min-height: 54px;
  background: var(--el-fill-color-light);
  border-radius: 16px;
}
.add-options .el-button:first-child {
  grid-column: 1/-1;
}
.add-options .el-icon {
  margin-right: 8px;
  font-size: 20px;
}
.media-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(150px, 100%), 1fr));
  gap: 14px;
}
.media-grid :deep(.photo) {
  width: 100%;
  height: 160px;
}
.media-grid .controls {
  display: flex;
  flex-wrap: wrap;
}
.media-grid .el-button {
  margin: 0;
  min-height: 42px;
  padding: 6px;
}
header .el-button {
  margin: 0;
  width: 42px;
  min-width: 42px;
  height: 42px;
  font-size: 19px;
}
header {
  gap: 2px;
}
.question {
  border-radius: 22px 22px 5px 22px;
}
@media (max-width: 600px) {
  header {
    padding: 4px 6px;
  }
  header strong {
    text-align: left;
    padding-left: 4px;
  }
  .welcome .ideas {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 8px;
    width: 100%;
    max-width: 380px;
  }
  .ideas button {
    height: auto;
    min-height: 76px;
    display: flex;
    flex-direction: column;
    justify-content: center;
    align-items: flex-start;
    gap: 6px;
    padding: 10px 12px;
    border-radius: 16px;
  }
  .ideas .el-icon:last-child {
    display: none;
  }
  .ideas span {
    text-align: left;
    white-space: normal;
    overflow-wrap: anywhere;
  }
  .compose {
    flex-wrap: wrap;
    row-gap: 0;
    border-radius: 24px;
    padding: 6px;
  }
  .compose textarea {
    flex: 0 0 100%;
    order: -1;
    padding-inline: 9px;
    min-height: 42px;
    font-size: 16px;
  }
  .compose :deep(.el-button:nth-child(2)) {
    margin-left: auto;
  }
  .compose.expanded :deep(.el-button:last-child) {
    margin-left: 0;
  }
  .compose :deep(.el-button) {
    height: 44px;
    width: 44px;
  }
}
</style>
