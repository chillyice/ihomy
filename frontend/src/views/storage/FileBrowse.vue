<!-- 文件浏览页:家庭文件(通用文件列表,成员都能存/看) + 存储设备(浏览/预览/下载;管理操作仅 OWNER) -->
<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('storage.browseTitle') }]" />

    <el-radio-group v-model="browseTab" size="small" class="browse-tabs">
      <el-radio-button value="family">{{ $t('storage.tabFamily') }}</el-radio-button>
      <el-radio-button value="device">{{ $t('storage.tabDevice') }}</el-radio-button>
    </el-radio-group>

    <!-- 家庭文件:全家共享的通用文件,删除限上传者本人或家长 -->
    <template v-if="browseTab === 'family'">
      <PageToolbar>
        <div class="tb-left">
          <el-input
            v-model="familyKeyword"
            size="small"
            clearable
            class="family-search"
            :placeholder="$t('storage.familySearchPh')"
            @keyup.enter="loadFamilyFiles"
            @clear="loadFamilyFiles"
          />
          <el-button size="small" @click="loadFamilyFiles">{{ $t('common.search') }}</el-button>
        </div>
        <div class="tb-right">
          <el-button size="small" type="primary" :loading="familyUploading" @click="pickFamilyFile">
            {{ $t('storage.familyUpload') }}
          </el-button>
        </div>
      </PageToolbar>

      <div class="card" v-loading="familyLoading" @keydown="moveListFocus($event, '.file-cell')">
        <el-table v-if="familyFiles.length" :data="familyFiles" stripe>
          <el-table-column :label="$t('storage.name')" :min-width="compactActions ? 128 : 220">
            <template #default="{ row }">
              <button
                type="button"
                class="file-cell"
                @click="isFamilyPreviewable(row) ? previewFamily(row) : openFileMenu(row, $event)"
                @contextmenu.prevent="openFileMenu(row, $event)"
              >
                <span class="file-ico" aria-hidden="true">{{ fileIcon(row.fileName) }}</span>
                <span class="file-name">{{ row.fileName }}</span>
              </button>
            </template>
          </el-table-column>
          <el-table-column v-if="!isMobile && !compactShell" :label="$t('storage.size')" width="120">
            <template #default="{ row }">{{ formatSize(row.fileSize) }}</template>
          </el-table-column>
          <el-table-column v-if="!isMobile && !compactShell" :label="$t('storage.uploadedAt')" width="170">
            <template #default="{ row }">{{ formatIsoTime(row.createdAt) }}</template>
          </el-table-column>
          <el-table-column :label="$t('common.actions')" :width="compactActions ? 76 : 148">
            <template #default="{ row }">
              <FileRowActions :compact="compactActions" :name="row.fileName" :items="fileActions(row)" @open="openFileMenu(row, $event)" />
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!familyLoading" :description="$t('storage.familyEmpty')" :image-size="70">
          <el-button type="primary" @click="pickFamilyFile">{{ $t('storage.familyUpload') }}</el-button>
        </el-empty>
      </div>

      <!-- 隐藏的选文件控件:家庭文件与分享收件的「存到文件」共用同一套上传接口 -->
      <input ref="familyInput" type="file" class="family-input" @change="onFamilyFilePicked" />
    </template>

    <!-- 存储设备:未初始化设备时引导添加(仅 OWNER),成员只读提示 -->
    <template v-else>
      <div v-if="!customDevices.length" class="card browse-empty paper-surface">
        <el-empty :description="userStore.isOwner ? $t('storage.noDeviceOwnerHint') : $t('storage.noDevice')">
          <el-button v-if="userStore.isOwner" type="primary" @click="$router.push('/settings')">{{ $t('storage.goSettings') }}</el-button>
        </el-empty>
      </div>

      <template v-else>
        <PageToolbar>
          <div class="tb-left">
            <el-select
              v-model="activeDeviceId"
              size="small"
              class="device-picker"
              clearable
              :placeholder="$t('storage.pickDevice')"
              @change="onDeviceChange"
            >
              <el-option v-for="d in customDevices" :key="d.id" :label="d.name" :value="d.id" />
            </el-select>
            <el-button size="small" :disabled="!activePath" @click="goParent">{{ $t('storage.backToParent') }}</el-button>
            <el-breadcrumb v-if="pathParts.length" separator="/" class="crumb">
              <el-breadcrumb-item v-a11y-click v-for="(seg, i) in pathParts" :key="i" @click="navigateToPath(seg.path)">
                {{ seg.name }}
              </el-breadcrumb-item>
            </el-breadcrumb>
          </div>
          <div v-if="canManage" class="tb-right">
            <template v-if="!selectMode">
              <el-button size="small" @click="createDir">{{ $t('storage.mkdir') }}</el-button>
              <el-button size="small" @click="enterSelect">{{ $t('common.select') }}</el-button>
            </template>
            <template v-else>
              <span class="select-count">{{ $t('storage.selectedCount', { n: selectedPaths.length }) }}</span>
              <el-button size="small" @click="selectAllFiles">{{ $t('common.selectAll') }}</el-button>
              <el-button size="small" type="danger" plain :disabled="!selectedPaths.length" @click="deleteSelected">{{
                $t('common.delete')
              }}</el-button>
              <el-button size="small" @click="exitSelect">{{ $t('common.cancel') }}</el-button>
            </template>
          </div>
        </PageToolbar>

        <!-- 宽屏右栏预览:≥900px 且非多选时表格与预览并排,两列各自滚
           (列高由 useWideCols 写 --wide-col-max,通用规则在 main.css 的 .wide-col)。
           窄屏不加 .wide-cols,表格整宽,预览仍走 70% 弹窗。 -->
        <div ref="wideEl" class="file-cols" :class="{ 'wide-cols': previewWide }" :style="previewWide ? colStyle : {}">
          <div :class="{ 'wide-col': previewWide }" @keydown="moveListFocus($event, '.file-cell')">
            <div class="card" v-loading="loadingFiles">
              <!-- 未选中/选中设备识别不到:显示空态,不调接口不出错 -->
              <el-table v-if="activeDeviceId" :data="files" stripe @row-dblclick="onFileDblClick" @row-click="onRowClick">
                <!-- 宽屏分栏时左栏只有内容区一半宽(900px 视口约 300px),只留名称+操作,
                   大小/时间移到预览栏标题下,避免表格横向滚动 -->
                <el-table-column :label="$t('storage.name')" :min-width="compactActions ? 128 : previewWide ? 160 : 220">
                  <template #default="{ row }">
                    <div
                      v-a11y-click
                      class="file-cell"
                      @click.stop="activateEntry(row, $event)"
                      :class="{ selectable: selectMode }"
                      @pointerdown="canManage && pressStart(row)"
                      @pointerup="cancelPress"
                      @pointercancel="cancelPress"
                      @pointerleave="cancelPress"
                      @contextmenu.prevent="openFileMenu(row, $event)"
                    >
                      <span v-if="selectMode" class="pick-badge" :class="{ on: isSelected(row) }">
                        <svg viewBox="0 0 16 16" width="12" height="12">
                          <path
                            d="M3 8.5 L6.5 12 L13 4.5"
                            fill="none"
                            stroke="#fff"
                            stroke-width="2.4"
                            stroke-linecap="round"
                            stroke-linejoin="round"
                          />
                        </svg>
                      </span>
                      <span class="file-ico">{{ row.isDir ? '📁' : fileIcon(row.name) }}</span>
                      <span class="file-name">{{ row.name }}</span>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column v-if="!isMobile && !compactShell && !previewWide" :label="$t('storage.size')" width="120">
                  <template #default="{ row }">{{ row.isDir ? '-' : formatSize(row.size) }}</template>
                </el-table-column>
                <el-table-column v-if="!isMobile && !compactShell && !previewWide" :label="$t('storage.modified')" width="160">
                  <template #default="{ row }">{{ formatTime(row.modified) }}</template>
                </el-table-column>
                <el-table-column v-if="!selectMode" :label="$t('common.actions')" :width="compactActions ? 76 : 148">
                  <template #default="{ row }">
                    <FileRowActions
                      :compact="compactActions"
                      :name="row.name"
                      :items="fileActions(row)"
                      @open="openFileMenu(row, $event)"
                    />
                  </template>
                </el-table-column>
              </el-table>
              <el-empty v-else :description="$t('storage.pickDevice')" :image-size="60" />
            </div>
          </div>
          <div v-if="previewWide" class="wide-col preview-col">
            <FilePreviewPane
              v-if="previewSrc"
              class="card"
              :src="previewSrc"
              :name="previewName"
              :meta="previewMeta"
              :is-image="previewIsImage"
              :is-video="previewIsVideo"
              @close="clearPreview"
            />
            <div v-else class="card pane-empty paper-surface">{{ $t('storage.previewHint') }}</div>
          </div>
        </div>
      </template>
    </template>
    <LongPressMenu v-model:visible="menuOpen" v-bind="fileMenu" @select="(item) => item.run()" />
    <!-- 图片/视频预览(窄屏弹窗;宽屏走右栏,同一份组件) -->
    <el-dialog
      v-model="previewDialog"
      append-to-body
      destroy-on-close
      :width="isMobile ? '94%' : '70%'"
      :title="previewName"
      header-class="file-preview-header"
      top="6vh"
      @closed="onPreviewClosed"
      :show-close="false"
    >
      <FilePreviewPane
        :src="previewSrc"
        :name="previewName"
        :meta="previewMeta"
        :is-image="previewIsImage"
        :is-video="previewIsVideo"
        @close="previewDialog = false"
      />
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, shallowRef, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { View, Download, EditPen, Share, Delete } from '@element-plus/icons-vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { useDevice } from '@/composables/useDevice'
import { useLayoutState } from '@/composables/useLayoutState'
import { useWideCols } from '@/composables/useWideCols'
import { moveListFocus } from '@/utils/listNavigation'
import { usePickSelect } from '@/composables/usePickSelect'
import { useGlobalSearch } from '@/composables/useGlobalSearch'
import { storageApi, familyFileApi } from '@/api'
import { shareFiles } from '@/native/shareOut'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import FilePreviewPane from './FilePreviewPane.vue'
import FileRowActions from './FileRowActions.vue'
import LongPressMenu from '@/components/ui/LongPressMenu.vue'
import { usePlaybackLighting } from '@/utils/useSunLight'

const { t } = useI18n()
const route = useRoute()
const userStore = useUserStore()
const { isMobile, isTablet, compactShell, hasPointer, isWide: viewWide } = useDevice()
const search = useGlobalSearch()

// 家庭文件(通用文件列表)与存储设备是两种数据来源,用顶部标签切换;
// 带 ?deviceId= 的跳转(设置页「浏览」)直接落在设备标签,平时默认看家庭文件。
const browseTab = ref(route.query.deviceId ? 'device' : 'family')
const familyFiles = ref([])
const familyLoading = ref(false)
const familyUploading = ref(false)
const familyKeyword = ref('')
const familyInput = ref(null)
const canDeleteFamily = (row) => userStore.isOwner || row.uploaderId === userStore.userInfo?.id

const devices = ref([])
const customDevices = computed(() => devices.value.filter((d) => d.id !== 0))

const activeDeviceId = ref(0)
const activePath = ref('')
const files = ref([])
const loadingFiles = ref(false)

// 文件管理(新建/重命名/删除):仅 OWNER + 自定义设备(系统设备存业务内容,后端只读)
const canManage = computed(() => userStore.isOwner && activeDeviceId.value > 0)
// 多选(手机长按文件行进多选):选择集存「路径字符串」(同一文件树里的稳定标识)
const {
  selectMode,
  selectedIds: selectedPaths,
  toggle,
  enter,
  exit,
  pressStart,
  cancelPress,
  swallowClick,
  dispose,
} = usePickSelect({
  onLongPress: (row) => {
    if (row) toggle(entryPath(row))
  },
})
const previewDialog = ref(false)
const previewSrc = ref('')
const previewName = ref('')
const familyPreviewId = ref(null)
const restored = useLayoutState({ browseTab, familyKeyword, activeDeviceId, activePath, previewName, familyPreviewId })
const previewMeta = ref('')
const previewIsImage = ref(false)
const previewIsVideo = ref(false)
const entryPath = (row) => (activePath.value ? `${activePath.value}/${row.name}` : row.name)
const isSelected = (row) => selectedPaths.value.includes(entryPath(row))

// 触屏只显示一个行尾菜单。大窗口鼠标和键盘可直接操作，两处复用同一组权限。
const compactActions = computed(() => compactShell.value || isMobile.value || isTablet.value || !hasPointer.value)
const menuOpen = ref(false)
const fileMenu = shallowRef({ x: 0, y: 0, items: [] })

function fileActions(row) {
  const family = browseTab.value === 'family'
  const items = []
  function add(key, icon, handle, type) {
    items.push({ key, icon, label: t(key), run: () => handle(row), type })
  }
  if (family ? isFamilyPreviewable(row) : !row.isDir && isPreviewable(row.name)) {
    add('storage.preview', View, family ? previewFamily : preview)
  }
  if (family || (userStore.isLoggedIn && !row.isDir)) add('common.share', Share, family ? shareFamily : shareFile)
  add('storage.download', Download, family ? downloadFamily : download)
  if (family && canDeleteFamily(row)) add('common.delete', Delete, deleteFamily, 'danger')
  if (!family && canManage.value) add('storage.rename', EditPen, renameEntry)
  return items
}

function openFileMenu(row, event) {
  if (selectMode.value && browseTab.value === 'device') return
  if (event.type === 'contextmenu' && (event.pointerType === 'touch' || !hasPointer.value)) return
  const el = event.currentTarget
  el.focus({ preventScroll: true })
  const rect = el.getBoundingClientRect()
  const atPointer = event.type === 'contextmenu' && (event.clientX || event.clientY)
  fileMenu.value = {
    x: atPointer ? event.clientX : rect.right - 168,
    y: atPointer ? event.clientY : rect.bottom,
    items: fileActions(row),
  }
  menuOpen.value = true
}

watch([browseTab, activeDeviceId, activePath, selectMode, familyFiles, files], () => {
  menuOpen.value = false
})

// 宽屏右侧预览栏:多选是纯选择场景,右栏收起、表格整宽;窄屏不加 .wide-cols。
// 设备列表是异步来的,拿到设备后容器才渲染 —— 一并纳入 enabled,让 composable 那时再量一次列高。
const previewWide = computed(() => browseTab.value === 'device' && viewWide.value && !selectMode.value && customDevices.value.length > 0)
watch(previewWide, (wide) => {
  if (browseTab.value === 'device' && previewSrc.value && !selectMode.value) previewDialog.value = !wide
})
watch(browseTab, clearPreview)
function onPreviewClosed() {
  // Element Plus 先发 closed，再更新 v-model。按 Esc 和点遮罩也要清除选中项。
  // 只有弹窗切到右侧预览栏时，仍要保留当前文件。
  if (!previewWide.value) clearPreview()
}
usePlaybackLighting(
  () => (previewDialog.value || previewWide.value) && !!previewSrc.value && (previewIsImage.value || previewIsVideo.value),
)
const { wideEl, colStyle } = useWideCols(previewWide)

function clearPreview() {
  previewSrc.value = ''
  previewName.value = ''
  familyPreviewId.value = null
  previewMeta.value = ''
  previewIsImage.value = false
  previewIsVideo.value = false
  previewDialog.value = false
}

function enterSelect() {
  clearPreview()
  enter()
}

function exitSelect() {
  exit()
}

function selectAllFiles() {
  selectedPaths.value = files.value.map(entryPath)
}

function onRowClick(row, column, event) {
  // 长按已选中这一行:吞掉松手后的 row-click,避免重复切换
  if (swallowClick()) return
  if (selectMode.value) {
    toggle(entryPath(row))
    return
  }
  // 点操作列按钮(下载/分享/重命名/预览)时不顺带切预览
  if (event?.target?.closest?.('button, a')) return
  // 宽屏还支持点击名称以外的空白区域预览。
  if (previewWide.value && !row.isDir && isPreviewable(row.name)) preview(row)
}

async function createDir() {
  const { value } = await ElMessageBox.prompt(t('storage.dirNamePrompt'), t('storage.mkdir'), {
    inputPattern: /\S/,
    inputErrorMessage: t('storage.nameRequired'),
  }).catch(() => ({}))
  if (!value) return
  await storageApi.mkdir(activeDeviceId.value, value.trim())
  ElMessage.success(t('common.success'))
  loadFiles()
}

async function renameEntry(row) {
  const { value } = await ElMessageBox.prompt(t('storage.renamePrompt'), t('storage.rename'), {
    inputValue: row.name,
    inputPattern: /\S/,
    inputErrorMessage: t('storage.nameRequired'),
  }).catch(() => ({}))
  if (!value || value.trim() === row.name) return
  await storageApi.rename(activeDeviceId.value, entryPath(row), value.trim())
  ElMessage.success(t('common.success'))
  loadFiles()
}

async function deleteSelected() {
  const confirmed = await ElMessageBox.confirm(t('storage.confirmDeleteEntries', { n: selectedPaths.value.length }), t('common.warning'), {
    type: 'warning',
    closeOnClickModal: true,
  }).catch(() => false)
  if (!confirmed) return
  await storageApi.removeEntries(activeDeviceId.value, selectedPaths.value)
  ElMessage.success(t('common.deleted'))
  exit()
  loadFiles()
}

const pathParts = computed(() => {
  if (!activePath.value) return []
  const parts = []
  let acc = ''
  activePath.value.split('/').forEach((seg) => {
    acc = acc ? `${acc}/${seg}` : seg
    parts.push({ name: seg, path: acc })
  })
  return parts
})

function onDeviceChange() {
  activePath.value = ''
  exit()
  clearPreview()
  loadFiles()
}

function navigateToPath(path) {
  activePath.value = path
  exit()
  clearPreview()
  loadFiles()
}

function goParent() {
  if (!activePath.value) return
  const idx = activePath.value.lastIndexOf('/')
  activePath.value = idx >= 0 ? activePath.value.slice(0, idx) : ''
  exit()
  clearPreview()
  loadFiles()
}

async function loadFiles() {
  if (!activeDeviceId.value) {
    files.value = []
    return
  }
  loadingFiles.value = true
  try {
    files.value = await storageApi.browse(activeDeviceId.value, activePath.value)
  } catch (e) {
    // 选中设备识别不到/不可达(如 NAS 掉线):清空列表显示空态,报错 toast 由 request.js 统一提示
    files.value = []
  } finally {
    loadingFiles.value = false
  }
}

// 触屏点名称、键盘按 Enter 即可进目录或预览，鼠标仍可双击整行。
function activateEntry(row, event) {
  if (selectMode.value || isMobile.value || isTablet.value || event.pointerType === 'touch' || event.detail === 0) {
    if (swallowClick()) return
    if (selectMode.value) toggle(entryPath(row))
    else if (!row.isDir && !isPreviewable(row.name)) openFileMenu(row, event)
    else onFileDblClick(row)
  } else onRowClick(row, null, event)
}

function onFileDblClick(row) {
  if (selectMode.value) return
  if (row.isDir) navigateToPath(activePath.value ? `${activePath.value}/${row.name}` : row.name)
  else if (isPreviewable(row.name)) preview(row)
}

function preview(row) {
  previewSrc.value = row.signedUrl || storageApi.fileUrl(activeDeviceId.value, entryPath(row), false)
  previewName.value = row.name
  previewMeta.value = row.isDir ? '' : [formatSize(row.size), formatTime(row.modified)].filter(Boolean).join(' · ')
  previewIsImage.value = /\.(jpg|jpeg|png|gif|webp|bmp)$/i.test(row.name)
  previewIsVideo.value = /\.(mp4|webm|ogg)$/i.test(row.name)
  // 宽屏出右栏,窄屏才弹 70% 弹窗
  previewDialog.value = !previewWide.value
}

function download(row) {
  window.open(row.signedUrl ? `${row.signedUrl}&download=true` : storageApi.fileUrl(activeDeviceId.value, entryPath(row), true), '_blank')
}

// 分享文件:私有存储需要登录态,壳内下载时带 Bearer;Web 不支持文件分享时退回下载
function shareFile(row) {
  if (row.isDir) return
  const url = row.signedUrl || storageApi.fileUrl(activeDeviceId.value, entryPath(row), false)
  shareFiles([url], row.name)
}

// ---- 家庭文件 ----
async function loadFamilyFiles() {
  familyLoading.value = true
  try {
    familyFiles.value = (await familyFileApi.list(familyKeyword.value.trim())) || []
  } catch (e) {
    familyFiles.value = []
  } finally {
    familyLoading.value = false
  }
}

function pickFamilyFile() {
  familyInput.value?.click()
}

async function onFamilyFilePicked(e) {
  const file = e?.target?.files?.[0]
  // 同一文件连续选两次也要触发 change:读完即清空输入框
  if (!file) return
  familyUploading.value = true
  try {
    await familyFileApi.upload(file)
    ElMessage.success(t('storage.familyUploaded'))
    await loadFamilyFiles()
  } catch (err) {
    ElMessage.error(t('storage.familyUploadFailed'))
  } finally {
    familyUploading.value = false
    if (e?.target) e.target.value = ''
  }
}

async function deleteFamily(row) {
  const confirmed = await ElMessageBox.confirm(t('storage.familyDeleteConfirm', { name: row.fileName }), t('common.warning'), {
    type: 'warning',
    closeOnClickModal: true,
  }).catch(() => false)
  if (!confirmed) return
  try {
    await familyFileApi.remove(row.id)
    ElMessage.success(t('common.deleted'))
    await loadFamilyFiles()
  } catch (e) {
    ElMessage.error(t('storage.familyDeleteFailed'))
  }
}

function downloadFamily(row) {
  // 同源直链:用 download 属性让浏览器按原名存盘(能直接看的内容也不会霸屏打开)
  const a = document.createElement('a')
  a.href = row.fileUrl
  a.download = row.fileName || ''
  a.rel = 'noopener'
  document.body.appendChild(a)
  a.click()
  a.remove()
}

function shareFamily(row) {
  shareFiles([row.fileUrl], row.fileName)
}

const isFamilyPreviewable = (row) => /^(image|video)\//.test(row.mimeType || '')
function previewFamily(row) {
  familyPreviewId.value = row.id
  previewSrc.value = row.fileUrl
  previewName.value = row.fileName
  previewMeta.value = [formatSize(row.fileSize), formatIsoTime(row.createdAt)].filter((x) => x && x !== '-').join(' · ')
  previewIsImage.value = (row.mimeType || '').startsWith('image/')
  previewIsVideo.value = (row.mimeType || '').startsWith('video/')
  previewDialog.value = true
}

/** 后端的 LocalDateTime(ISO 串)统一按本机时区展示到分钟 */
function formatIsoTime(iso) {
  if (!iso) return '-'
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return String(iso).slice(0, 10)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
}

function isPreviewable(name) {
  return /\.(jpg|jpeg|png|gif|webp|bmp|mp4|webm|ogg)$/i.test(name)
}

function fileIcon(name) {
  if (/\.(jpg|jpeg|png|gif|webp|bmp)$/i.test(name)) return '🖼️'
  if (/\.(mp4|webm|ogg)$/i.test(name)) return '🎞️'
  if (/\.(mp3|wav|flac)$/i.test(name)) return '🎵'
  if (/\.(pdf)$/i.test(name)) return '📄'
  if (/\.(doc|docx)$/i.test(name)) return '📘'
  if (/\.(zip|rar|7z)$/i.test(name)) return '🗜️'
  return '📄'
}

function formatSize(bytes) {
  if (bytes == null) return '-'
  if (bytes < 1024) return bytes + ' B'
  if (bytes < 1048576) return (bytes / 1024).toFixed(1) + ' KB'
  if (bytes < 1073741824) return (bytes / 1048576).toFixed(1) + ' MB'
  return (bytes / 1073741824).toFixed(1) + ' GB'
}

function formatTime(ms) {
  if (!ms) return '-'
  const d = new Date(ms)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
}

onMounted(async () => {
  loadFamilyFiles().then(() => {
    if (!restored || browseTab.value !== 'family' || !familyPreviewId.value) return
    const row = familyFiles.value.find((file) => file.id === familyPreviewId.value)
    if (row && isFamilyPreviewable(row)) previewFamily(row)
  })
  devices.value = await storageApi.devices()
  if (restored && customDevices.value.some((d) => d.id === activeDeviceId.value)) {
    // 换外壳后重新读取目录并匹配名称，使用本次授权的链接。
    const name = previewName.value
    await loadFiles()
    if (name && name === previewName.value && browseTab.value === 'device') {
      const row = files.value.find((file) => !file.isDir && file.name === name)
      if (row && isPreviewable(name)) preview(row)
    }
    return
  }
  activeDeviceId.value = 0
  activePath.value = ''
  // 初始设备:URL ?deviceId=(设置页跳转) > localStorage 默认设备 > 首个自定义设备
  const fromQuery = Number(route.query.deviceId)
  const saved = parseInt(localStorage.getItem('ihomy:default-storage') || '0')
  if (fromQuery && customDevices.value.some((d) => d.id === fromQuery)) activeDeviceId.value = fromQuery
  else if (saved && customDevices.value.some((d) => d.id === saved)) activeDeviceId.value = saved
  else if (customDevices.value.length) activeDeviceId.value = customDevices.value[0].id
  // 全局搜索的结果要能落到具体目录:?path= 在设备确定后覆盖初始目录
  if (typeof route.query.path === 'string') activePath.value = route.query.path
  if (activeDeviceId.value) loadFiles()
})

// 全局搜索的文件类只搜「当前目录」:把这里当作唯一上下文来源,离开文件页即清空
watch(
  [activeDeviceId, activePath],
  () => {
    search.setFileContext(activeDeviceId.value ? { deviceId: activeDeviceId.value, path: activePath.value } : null)
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  dispose()
  search.setFileContext(null)
})
</script>

<style scoped>
.crumb {
  cursor: pointer;
}
.file-ico {
  margin-right: 6px;
}
.file-name {
  min-width: 0;
  overflow: hidden;
  overflow-wrap: anywhere;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}
.file-cell {
  cursor: pointer;
  min-height: 32px;
  width: 100%;
  display: flex;
  align-items: center;
  padding: 0;
  border: 0;
  background: transparent;
  font: inherit;
  text-align: left;
  color: inherit;
}
.file-cell:focus-visible {
  outline: 2px solid var(--leaf-ink);
  outline-offset: -2px;
}
@media (any-pointer: coarse), (max-width: 1079px) {
  .file-cell {
    min-height: 44px;
  }
}
/* 弹窗 title 保留 aria-label，文件名、元信息和关闭键只在预览区显示一次。 */
:global(.file-preview-header) {
  display: none;
}
/* 多选对勾圆标(统一交互,与相册多选一致;禁左上 checkbox 角标) */
.pick-badge {
  position: static;
  flex: none;
  width: 20px;
  height: 20px;
  margin-right: 8px;
}
.select-count {
  font-size: 13px;
  color: var(--color-text-secondary);
  white-space: nowrap;
}
.browse-empty {
  padding: 40px 20px;
}
.browse-tabs {
  margin-bottom: 12px;
}
.family-search {
  width: 220px;
  max-width: 100%;
}
.device-picker {
  width: 180px;
}
@media (any-pointer: coarse), (max-width: 768px) {
  .family-search :deep(.el-input__wrapper) {
    min-height: 44px;
  }
  .family-search :deep(.el-input__inner) {
    font-size: 16px;
  }
}
@media (max-width: 520px) {
  .tb-left {
    flex: 1 1 100%;
    min-width: 0;
  }
  .tb-left :is(.family-search, .device-picker) {
    flex: 1 1 116px;
    min-width: 0;
    width: auto;
  }
  .crumb {
    flex-basis: 100%;
    overflow-wrap: anywhere;
    line-height: 1.7;
  }
}
/* 隐藏的原生选文件控件:只由「上传」按钮触发 */
.family-input {
  display: none;
}
/* 宽屏右栏预览:预览栏 260–380px 随可用宽度收放(外壳侧栏占掉 320px 左右,
   900px 视口下内容区只有 ~580px,固定 380 会把表格挤到 184px),表格占余下宽度;
   列内滚动由 main.css 的 .wide-col 统一。 */
.file-cols.wide-cols {
  display: grid;
  grid-template-columns: minmax(0, 1fr) clamp(260px, 34%, 380px);
  gap: 16px;
}
.preview-col {
  min-width: 0;
}
.pane-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 200px;
  color: var(--color-text-secondary);
  font-size: 13px;
}

@media (max-width: 768px) {
  .page {
    overflow-x: hidden;
  }
}
</style>
