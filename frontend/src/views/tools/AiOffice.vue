<template>
  <section class="office">
    <header>
      <button v-if="project" :disabled="saving || syncing" @click="home">‹ {{ t('files') }}</button>
      <strong>{{ project?.name || t('title') }}</strong>
      <button v-if="!host" @click="$emit('close')">{{ t('close') }}</button>
    </header>
    <main ref="main">
      <div class="sync-banner" v-if="syncing || status" role="status">
        {{ syncing ? t('transfer') : status }} <span v-if="syncing && transfer >= 0">{{ transfer }}%</span>
      </div>
      <div v-if="error" role="alert">{{ error }}</div>
      <div v-if="reading" class="controls">
        <span role="status">{{ progress }}</span
        ><button @click="home">{{ t('stop') }}</button>
      </div>
      <template v-else-if="!project">
        <div class="upload">
          <h2>{{ t('start') }}</h2>
          <p>{{ t('intro') }}</p>
          <input ref="input" type="file" hidden accept=".csv,.docx,.xlsx,.pdf,.txt,.md" @change="pick" />
          <button class="primary" @click="input.click()">{{ t('pick') }}</button>
          <small>{{ t('local') }}</small>
        </div>
        <nav class="tabs">
          <button v-for="name in ['recent', 'results', 'online']" :key="name" :class="{ active: tab === name }" @click="tab = name">
            {{ t(name) }}
          </button>
        </nav>
        <input type="search" v-model="query" :placeholder="t('searchFiles')" :aria-label="t('searchFiles')" />
        <div class="controls">
          <small class="grow">{{ cloud ? t('onlineCount', { n: cloud.size }) : t('offline') }}</small
          ><button :disabled="syncing" @click="refresh">{{ t('refresh') }}</button>
        </div>
        <p v-if="listing" role="status">{{ t('reading') }}</p>
        <p v-else-if="!localRows.length && !otherRows.length">{{ t('emptyList') }}</p>
        <div v-for="item in otherRows" :key="item.id" class="entry">
          <button class="grow" :disabled="syncing" @click="pull(item)">
            <strong>{{ item.name }}</strong
            ><small>☁ {{ size(item.size) }} · {{ item.versions }} {{ t('versions') }} · {{ t('get') }}</small>
          </button>
          <button :disabled="syncing" @click="disconnect(item)">{{ t('delete') }}</button>
        </div>
        <div v-for="row in localRows" :key="row.id" class="entry">
          <button class="grow" :disabled="syncing" @click="enter(row)">
            <strong>{{ row.name }}</strong
            ><small
              >{{ t(mode(row) === 'local' ? 'device' : mode(row)) }} · {{ size(row.size) }} · {{ row.versions.length }}
              {{ t('versions') }} · {{ t('until') }} {{ day(row.expires) }}</small
            >
            <small v-if="row.versions.length" class="output-types"
              >V{{ row.versions.length }} · {{ Object.keys(row.versions.at(-1).info).join(' · ').toUpperCase() }}</small
            >
          </button>
          <button :disabled="syncing" @click="remove(row)">{{ t('delete') }}</button>
        </div>
      </template>
      <template v-else>
        <small>{{ base ? 'V' + base : t('original') }} · {{ size(bytes.length) }} · {{ t('until') }} {{ day(project.expires) }}</small>
        <div class="controls">
          <button @click="open(project)" :disabled="!base || saving">{{ t('original') }}</button>
          <button @click="showVersions = !showVersions">{{ t('versions') }} ({{ project.versions.length }})</button>
          <button @click="download(0, 'source')">{{ t('source') }}</button>
        </div>
        <div class="sync-row">
          <small>{{ t(mode(project) === 'local' ? 'device' : mode(project)) }}</small>
          <button v-if="['local', 'pending', 'offline'].includes(mode(project))" :disabled="saving || syncing" @click="publish(project)">
            {{ t(project.synced ? 'retryUpload' : 'enable') }}
          </button>
          <button
            v-if="['newer', 'collision'].includes(mode(project))"
            :disabled="saving || syncing"
            @click="pull(remote(project), project)"
          >
            {{ t(mode(project) === 'collision' ? 'both' : 'get') }}
          </button>
          <button v-if="['removed', 'synced'].includes(mode(project))" :disabled="saving || syncing" @click="disconnect(project)">
            {{ t('disconnect') }}
          </button>
        </div>
        <el-dialog
          v-model="preview"
          append-to-body
          width="min(94vw,680px)"
          :title="'V' + previewNumber + ' · ' + previewKey.toUpperCase()"
          @closed="releasePreview"
        >
          <img class="report-preview" v-if="previewUrl" :src="previewUrl" :alt="t('results')" />
          <div v-else class="outline">
            <small>{{ t('outline') }}</small>
            <p v-for="r in outline" :key="r.id">
              <strong>{{ r.tag }}</strong> {{ r.text }}
            </p>
          </div>
          <template #footer
            ><el-button type="primary" @click="download(previewNumber, previewKey)">{{ t('download') }}</el-button></template
          >
        </el-dialog>
        <section v-if="showVersions" class="versions">
          <p v-if="!project.versions.length">{{ t('noVersion') }}</p>
          <div v-for="v in project.versions.slice().reverse()" :key="v.number" class="version">
            <strong>V{{ v.number }} · {{ day(v.at) }} · {{ t('from') }} {{ v.base ? 'V' + v.base : t('original') }}</strong>
            <p>{{ v.caption }}</p>
            <div class="controls">
              <button v-for="(_, k) in v.info" :key="'view-' + k" @click="inspectOutput(v.number, k)">
                {{ t('preview') }} {{ k.toUpperCase() }}
              </button>
              <button v-for="(n, k) in v.info" :key="k" @click="download(v.number, k)">↓ {{ k.toUpperCase() }} {{ size(n) }}</button>
              <button v-if="v.options.report || v.info[ext]" :disabled="saving" @click="resume(v)">{{ t('resume') }}</button>
            </div>
          </div>
        </section>
        <nav v-if="doc.items.length && doc.tables.length">
          <button :class="{ active: !monthly }" @click="monthly = false">{{ t('review') }}</button
          ><button :class="{ active: monthly }" @click="monthly = true">{{ t('analyze') }}</button>
        </nav>
        <template v-if="monthly && doc.tables.length">
          <label v-if="doc.tables.length > 1"
            >{{ t('sheet')
            }}<select v-model="sheet" @change="options = {}">
              <option v-for="(tbl, i) in doc.tables" :key="i" :value="i">{{ tbl.name }}</option>
            </select></label
          >
          <small v-if="ext === 'xlsx'">{{ t('cache') }}</small>
          <AiMonthly
            :key="sheet + '-' + revision"
            :table="doc.tables[sheet]"
            :options="options"
            :busy="saving || syncing"
            :save="report"
            :ask="ask"
          />
        </template>
        <AiReview
          v-else-if="doc.items.length"
          :key="revision"
          :doc="doc"
          :ext="ext"
          :bytes="bytes"
          :busy="saving || syncing"
          :save="save"
          :ask="ask"
        />
      </template>
    </main>
  </section>
</template>
<script setup>
import { computed, ref, shallowRef, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import { useOfficeSync } from '@/utils/aiOffice/useOfficeSync'
import { ElDialog, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { hostSession } from '@/native/hostSession'
import { library, exportFile } from '@/utils/aiOffice/library'
import { inspect } from '@/utils/aiOffice/office'
import AiMonthly from './AiMonthly.vue'
import AiReview from './AiReview.vue'
const props = defineProps({ host: Boolean, room: { type: Number, default: 8000 } })
const emit = defineEmits(['close', 'draft'])
const zh = {
  results: '成果',
  online: '云端',
  onlineCount: '已同步 {n} 份文件',
  searchFiles: '搜索文件名',
  refresh: '刷新',
  offline: '未连接同步服务',
  get: '取回并打开',
  enable: '开启同步',
  retryUpload: '重试同步',
  disconnect: '停止同步',
  synced: '已同步',
  collision: '两端均有修改',
  both: '保留两份',
  bothHint: '本机修改将保留为独立副本，并另行取回云端版本。',
  removed: '云端已移除，本机副本保留',
  pending: '本机有未同步版本',
  newer: '云端有新版',
  transfer: '正在同步…',
  syncLimit: '单份文件及全部成果合计最多 24 MB，最多 100 个版本。',
  invalidPack: '同步包不完整或不兼容，请保留本机版本。',
  syncFail: '同步未完成，已保存的本机文件不受影响。请刷新后重试。',
  uploadNotice: '将此原件和全部成果保存到 ihomy，仅同账号同家庭可取回。此后新增版本会自动同步，不发给 AI 服务商。到期日不变。',
  disconnectHint: '从 ihomy 移除此文件和全部成果？其他设备已经取回的本机副本会保留。',
  detached: '已移除云端副本',
  deleteCopy: '仅删除本机副本？已同步的文件仍可取回。',
  preview: '预览',
  outline: '前 100 个片段，排版以下载文件为准。',
  download: '下载',
  device: '仅本机',
  title: '文件工作台',
  files: '文件',
  close: '关闭',
  start: '从一份文件开始',
  intro: 'CSV / XLSX 生成月报，Word 和 Excel 可逐项修改，PDF、TXT 和 Markdown 可选段追问。',
  pick: '选择文件',
  local: '默认仅本机，可单独开启同步。30 天后到期，请及时下载。CSV 限 2 MB，其他文件限 8 MB。',
  recent: '最近文件',
  emptyList: '导入后可以从这里继续。',
  versions: '成果版本',
  until: '到期',
  delete: '删除',
  confirm: '删除这份文件及全部本地版本？已发到聊天的内容仍会保留。',
  original: '原件',
  source: '下载原件',
  noVersion: '尚未生成成果。',
  from: '来源',
  resume: '基于此版继续',
  review: '查看与修改',
  analyze: '按月分析',
  sheet: '工作表',
  cache: '只使用公式缓存，可能过期。无缓存时请重新计算并保存原件。',
  stop: '取消',
  reading: '正在读取',
  limit: '文件过大或超出处理上限，请拆分后重试。',
  unsafe: '文件包含不支持的压缩结构、外部引用、宏、嵌入对象或加密内容，请使用简化副本。',
  format: '文件格式或编码不符合要求，请使用未加密的标准文件。',
  empty: '没有可读取的内容。',
  storage: '本机存储不可用或空间不足，请检查浏览器设置。',
  conflict: '文件已变化或过期，请重新打开核对。',
  exportError: '未能打开保存面板，请重试。',
  full: '草稿空间不足，请先缩短原草稿或减少选中内容。',
  leave: '分享或保存后，文件将离开 ihomy 的私有空间。继续吗？',
  arrived: '已生成新版本',
}
const en = {
  results: 'Results',
  online: 'Cloud',
  onlineCount: '{n} files in cloud',
  searchFiles: 'Search files',
  refresh: 'Refresh',
  offline: 'Sync unavailable',
  get: 'Download and open',
  enable: 'Enable sync',
  retryUpload: 'Retry sync',
  disconnect: 'Stop sync',
  synced: 'Synced',
  collision: 'Both copies changed',
  both: 'Keep both',
  bothHint: 'Keep this device’s changes as a separate copy and retrieve the cloud version.',
  removed: 'Cloud copy removed. Local copy kept.',
  pending: 'Unsynced changes',
  newer: 'Cloud update',
  transfer: 'Syncing…',
  syncLimit: 'Up to 24 MB and 100 versions per project.',
  invalidPack: 'Invalid or incompatible package. Keep your local copy.',
  syncFail: 'Sync failed. Local files are safe. Refresh and retry.',
  uploadNotice:
    'Store this original and all outputs on ihomy for this account and family. Future versions sync automatically. Files are not sent to an AI provider. Expiry stays the same.',
  disconnectHint: 'Remove the cloud file and all outputs? Downloaded local copies remain.',
  detached: 'Cloud copy removed',
  deleteCopy: 'Delete only this local copy? You can retrieve synced files again.',
  preview: 'Preview',
  outline: 'First 100 excerpts. Download to verify formatting.',
  download: 'Download',
  device: 'On device',
  title: 'File workspace',
  files: 'Files',
  close: 'Close',
  start: 'Start with a file',
  intro: 'Create monthly reports, edit Word and Excel copies, or ask about selected PDF, TXT and Markdown passages.',
  pick: 'Choose a file',
  local: 'On this device until you enable sync. Download before expiry in 30 days. CSV up to 2 MB, other files up to 8 MB.',
  recent: 'Recent files',
  emptyList: 'Your files will appear here.',
  versions: 'Versions',
  until: 'Expires',
  delete: 'Delete',
  confirm: 'Delete the local file and all versions? Sent messages remain in chat.',
  original: 'Original',
  source: 'Download original',
  noVersion: 'No versions yet.',
  from: 'From',
  resume: 'Continue from here',
  review: 'Read & edit',
  analyze: 'Monthly analysis',
  sheet: 'Sheet',
  cache: 'Cached formulas can be stale. Recalculate and save first if missing.',
  stop: 'Cancel',
  reading: 'Reading',
  limit: 'File exceeds a processing limit. Split it and retry.',
  unsafe: 'Unsupported archive, link, macro, embedded object or encryption. Try a simplified copy.',
  format: 'Check encoding and format. Use a standard unencrypted file.',
  empty: 'No readable content.',
  storage: 'Device storage unavailable or full.',
  conflict: 'This file changed or expired. Reopen it to check.',
  exportError: 'Unable to open the save dialog.',
  full: 'Shorten the draft or select less text.',
  leave: 'Saving or sharing takes the file outside ihomy. Continue?',
  arrived: 'New version saved',
}
const { t, te } = useI18n({ useScope: 'local', messages: { zh, 'zh-CN': zh, en } })
const u = useUserStore().userInfo
const scope = u?.id && u?.familyId ? [u.id, u.familyId].join('/') : ''
const store = library(scope)
const projects = shallowRef([]),
  project = shallowRef(null),
  doc = shallowRef(null),
  bytes = shallowRef(null)
const input = ref(),
  main = ref(),
  base = ref(0),
  revision = ref(0),
  options = ref({}),
  sheet = ref(0),
  monthly = ref(false)
const listing = ref(true)
const reading = ref(false),
  saving = ref(false),
  progress = ref(''),
  error = ref(''),
  showVersions = ref(false)
const { cloud, status, external, syncing, transfer, refresh, mode, publish, receive, disconnect, remote } = useOfficeSync(
  scope,
  store,
  projects,
  project,
  t,
)
const query = ref(''),
  tab = ref('recent'),
  preview = ref(false),
  previewUrl = ref(''),
  outline = shallowRef([]),
  previewKey = ref(''),
  previewNumber = ref(0)
const matches = (row) => row.name.toLowerCase().includes(query.value.trim().toLowerCase())
const localRows = computed(() =>
  projects.value.filter((r) => matches(r) && (tab.value === 'recent' || (tab.value === 'results' ? r.versions.length > 0 : !!remote(r)))),
)
const otherRows = computed(() => external.value.filter((r) => matches(r) && (tab.value !== 'results' || r.versions > 0)))
function releasePreview() {
  if (previewUrl.value) URL.revokeObjectURL(previewUrl.value)
  previewUrl.value = ''
  outline.value = []
}
async function inspectOutput(n, ext) {
  const row = project.value
  try {
    releasePreview()
    const data = await store.read(row.id, n, ext)
    if (!alive || project.value !== row) return
    if (ext === 'png') {
      if (data[0] !== 137 || data[1] !== 80) throw Error('format')
      previewUrl.value = URL.createObjectURL(new Blob([data], { type: 'image/png' }))
    } else {
      const result = await inspect(data, ext)
      if (!alive || project.value !== row) return
      outline.value = result.items.slice(0, 100)
    }
    previewNumber.value = n
    previewKey.value = ext
    preview.value = true
  } catch (e) {
    fail(e)
  }
}
async function pull(cloudItem, row) {
  const restored = await receive(cloudItem, row)
  if (restored && alive) await open(restored)
}
async function enter(row) {
  if (syncing.value) return
  if (mode(row) === 'newer') return pull(remote(row), row)
  await open(row)
}
let seq = 0,
  alive = true
onBeforeUnmount(() => {
  alive = false
  releasePreview()
  seq++
})
const ext = computed(() => suffix(project.value.name))
const suffix = (name) => name.split('.').pop().toLowerCase()
const size = (n) => (n >= 1048576 ? (n / 1048576).toFixed(1) + ' MB' : Math.ceil(n / 1024) + ' KB')
const day = (ms) => new Date(ms).toLocaleDateString()
function fail(e) {
  error.value = t(te(e?.message) ? e.message : e?.name === 'QuotaExceededError' ? 'storage' : 'format')
  main.value?.scrollTo(0, 0)
}
async function home() {
  seq++
  status.value = ''
  refresh()
  project.value = null
  doc.value = null
  bytes.value = null
  reading.value = false
  error.value = ''
  try {
    listing.value = true
    projects.value = await store.list()
  } catch {
    fail(Error('storage'))
  } finally {
    listing.value = false
  }
}
onMounted(home)
async function remove(row) {
  try {
    await ElMessageBox.confirm(t(row.synced ? 'deleteCopy' : 'confirm'))
    await store.remove(row.id)
    await home()
  } catch (e) {
    if (e instanceof Error) fail(e)
  }
}
function pick(e) {
  const file = e.target.files[0]
  e.target.value = ''
  if (file) open(null, 0, file)
}
async function open(row, n = 0, file = null, config = null) {
  const id = ++seq
  error.value = ''
  reading.value = true
  progress.value = t('reading')
  try {
    const name = file?.name || row.name,
      k = suffix(name)
    if (!['csv', 'xlsx', 'docx', 'pdf', 'txt', 'md'].includes(k)) throw Error('format')
    if (file?.size > (k === 'csv' ? 2097152 : 8388608)) throw Error('limit')
    const data = file ? new Uint8Array(await file.arrayBuffer()) : await store.read(row.id, n, n ? k : 'source')
    if (seq !== id) return
    const content = await inspect(data, k, (i, total) => {
      progress.value = t('reading') + ' ' + i + ' / ' + total
      return id === seq
    })
    if (seq !== id) return
    const item = row || (await store.create(name, data))
    if (seq !== id) return
    project.value = item
    doc.value = content
    bytes.value = data
    base.value = n
    revision.value++
    options.value = config || {}
    sheet.value = content.tables[config?.sheet] ? config.sheet : 0
    monthly.value = k === 'csv' || !!config?.report
    showVersions.value = !config && !n && tab.value === 'results' && item.versions.length > 0
    main.value?.scrollTo(0, 0)
  } catch (e) {
    if (seq === id) fail(e)
  } finally {
    if (seq === id) reading.value = false
  }
}
function resume(v) {
  return v.options.report ? open(project.value, v.base, null, v.options) : open(project.value, v.number)
}
function report(title, artifacts, opt) {
  return save(title, artifacts, { ...opt, report: true, sheet: sheet.value })
}
async function save(title, artifacts, opt = {}) {
  if (saving.value) return false
  saving.value = true
  error.value = ''
  try {
    project.value = await store.save(project.value, base.value, title, artifacts, opt)
    if (project.value.synced && !['collision', 'removed', 'newer'].includes(mode(project.value))) await publish(project.value, true)
    showVersions.value = true
    await nextTick()
    main.value?.scrollTo(0, 0)
    return true
  } catch (e) {
    fail(e)
    return false
  } finally {
    saving.value = false
  }
}
async function download(n, k) {
  try {
    if (props.host) await ElMessageBox.confirm(t('leave'))
    const data = await store.read(project.value.id, n, k)
    if (!alive) return
    await exportFile(
      data,
      'ihomy-' +
        project.value.name
          .replace(/\.[^.]*$/, '')
          .replace(/[^\p{L}\p{N}_-]/gu, '_')
          .slice(0, 65) +
        '-v' +
        n,
      k === 'source' ? ext.value : k,
    )
  } catch (e) {
    if (e instanceof Error) fail(e)
  }
}
async function ask(text) {
  if (text.length > props.room) return fail(Error('full'))
  if (props.host) {
    try {
      if (!(await hostSession('officeDraft', '', { text }))) fail(Error('full'))
    } catch {
      fail(Error('exportError'))
    }
  } else emit('draft', text)
}
</script>
<style scoped>
.sync-row,
.tabs {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.sync-row {
  justify-content: space-between;
  margin-bottom: 12px;
}
.tabs button {
  flex: 1;
}
.sync-banner {
  position: sticky;
  top: 0;
  padding: 10px 12px;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color);
  border-radius: 12px;
  z-index: var(--z-content);
}
.report-preview {
  width: 100%;
  max-height: 65dvh;
  object-fit: contain;
}
.outline {
  max-height: 55dvh;
  overflow: auto;
  overflow-wrap: anywhere;
}
.office :deep(.output-types) {
  color: var(--el-color-primary);
}

.office {
  display: flex;
  flex-direction: column;
  height: 100dvh;
  max-height: 100%;
  width: 100%;
  min-height: 0;
  background: var(--el-bg-color);
  color: var(--el-text-color-primary);
  font-size: 15px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
header,
main {
  box-sizing: border-box;
  width: min(100%, 760px);
  margin: 0 auto;
}
header,
.controls,
.entry,
nav,
.office :deep(.controls) {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
header {
  flex-wrap: nowrap;
  padding: 10px 14px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
header strong,
.grow {
  flex: 1;
  min-width: 0;
  text-align: left;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
main {
  padding: 16px 16px calc(32px + env(safe-area-inset-bottom));
  overflow-y: auto;
  overscroll-behavior: contain;
}
.upload,
.version {
  background: var(--el-fill-color-light);
  padding: 16px;
  border-radius: 18px;
  margin-bottom: 12px;
}
h2 {
  font-size: 21px;
  margin: 0;
}
h3 {
  font-size: 16px;
  margin-top: 24px;
}
.entry {
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.entry strong {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
}
.office :deep(small) {
  display: block;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  white-space: normal;
  margin: 6px 0;
}
.office :deep(button),
.office :deep(select),
.office :deep(input:not([type='checkbox'], [type='file'])),
.office :deep(textarea) {
  font: inherit;
  font-size: 14px;
  min-height: 44px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  color: inherit;
  padding: 8px 11px;
  box-sizing: border-box;
  max-width: 100%;
}
.office :deep(button) {
  cursor: pointer;
  font-weight: 500;
}
.office :deep(button:disabled) {
  opacity: 0.46;
  cursor: default;
}
.office :deep(button.primary),
.office :deep(button.active) {
  color: var(--el-bg-color);
  background: var(--el-text-color-primary);
}
.office :deep(select),
.office :deep(textarea),
.office :deep(input:not([type='checkbox'], [type='file'])) {
  display: block;
  width: 100%;
  font-size: 16px;
  margin: 4px 0;
}
.office :deep(input[type='checkbox']) {
  width: 20px;
  height: 20px;
  flex: none;
  accent-color: var(--el-color-primary);
}
.office :deep(.pair) {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  margin: 8px 0;
}
.office :deep(.controls),
nav {
  margin: 12px 0;
}
.office :deep([role='alert']) {
  color: var(--el-color-danger);
  padding: 10px 0;
}
.office .entry button {
  border: 0;
  background: transparent;
}
.office .version button {
  background: var(--el-bg-color);
}
</style>
