<!-- 相册详情页:照片墙 + 分享/上传/备注编辑/删除(更多菜单与右键共用操作),家长或上传者可管理;?token 分享模式供游客观看公开相册。
     宽屏双栏时由 Album.vue 以 inline 方式嵌入右栏并传 albumId(路由 /album/:id 直链行为不变)。 -->
<template>
  <div ref="sheet" class="album-detail-view" :class="inline ? 'album-inline' : 'page'">
    <Breadcrumb v-if="!inline" :items="breadcrumbItems" />

    <div v-if="album.id" class="album-header card">
      <div class="album-head-info">
        <span class="album-name">{{ album.name }}</span>
        <el-tag size="small" :type="visTagType">
          {{ visibilityLabel(t, albumVisibility) }}
        </el-tag>
        <span v-if="sharedFrom" class="shared-badge">{{ sharedFromText }}</span>
        <span v-if="isMapped" class="mapped-badge">
          <span class="status-dot" :class="album.syncStatus || 'OFFLINE'" :title="statusText"></span>
          {{ t('album.mappedReadOnly') }} · {{ album.sourceDeviceName || '' }}
          <span v-if="album.lastSyncedAt" class="synced-at">· {{ t('album.lastSynced') }} {{ timeAgo(album.lastSyncedAt) }}</span>
        </span>
        <span class="photo-count">{{ t('album.photoCountLabel', { n: photos.length }) }}</span>
        <p v-if="album.description" class="album-desc">{{ album.description }}</p>
      </div>
      <div class="album-head-actions">
        <TouchBind v-if="!selectMode && !readOnly && !currentShareToken && currentAlbumId" kind="ALBUM" :id="currentAlbumId" />
        <template v-if="selectMode">
          <span class="select-count">{{ selectSummary }}</span>
          <el-button :disabled="batchDeleting || moveDialog.moving" @click="selectAllPhotos">{{ t('common.selectAll') }}</el-button>
          <el-button :disabled="batchDeleting || moveDialog.moving" @click="toggleSelect">{{ t('album.cancelSelect') }}</el-button>
          <el-button v-if="!isMapped && !readOnly" :disabled="!selectedIds.length" :loading="moveDialog.moving" @click="openMoveDialog">{{
            t('album.moveSelected')
          }}</el-button>
          <el-button
            v-if="aiCaption.available && !isMapped && !readOnly"
            :disabled="!selectedIds.length"
            :loading="aiCaption.batchRunning"
            @click="onAiCaptionSelected"
            >{{ t('album.aiCaptionSelected') }}</el-button
          >
          <el-button
            type="danger"
            :loading="batchDeleting"
            :disabled="!selectedChildIds.length && !selectedIds.length"
            @click="onBatchDelete"
            >{{ t('album.deleteSelected') }}</el-button
          >
        </template>
        <template v-else>
          <div v-if="photos.length" class="view-toggle">
            <button
              type="button"
              class="vt-btn"
              :class="{ active: photoView === 'grid' }"
              :aria-pressed="photoView === 'grid'"
              :aria-label="t('common.viewGrid')"
              :title="t('common.viewGrid')"
              @click="photoView = 'grid'"
            >
              <svg viewBox="0 0 16 16" width="14" height="14">
                <rect x="1.5" y="1.5" width="5" height="5" rx="1" fill="currentColor" />
                <rect x="9.5" y="1.5" width="5" height="5" rx="1" fill="currentColor" />
                <rect x="1.5" y="9.5" width="5" height="5" rx="1" fill="currentColor" />
                <rect x="9.5" y="9.5" width="5" height="5" rx="1" fill="currentColor" />
              </svg>
            </button>
            <button
              type="button"
              class="vt-btn"
              :class="{ active: photoView === 'list' }"
              :aria-pressed="photoView === 'list'"
              :aria-label="t('common.viewList')"
              :title="t('common.viewList')"
              @click="photoView = 'list'"
            >
              <svg viewBox="0 0 16 16" width="14" height="14">
                <rect x="1.5" y="2.5" width="13" height="3" rx="1" fill="currentColor" />
                <rect x="1.5" y="6.5" width="13" height="3" rx="1" fill="currentColor" />
                <rect x="1.5" y="10.5" width="13" height="3" rx="1" fill="currentColor" />
              </svg>
            </button>
          </div>
          <div v-if="children.length" class="view-toggle">
            <button
              type="button"
              class="vt-btn"
              :class="{ active: childView === 'grid' }"
              :aria-pressed="childView === 'grid'"
              :aria-label="t('album.gridView')"
              :title="t('album.gridView')"
              @click="setChildView('grid')"
            >
              <svg viewBox="0 0 16 16" width="14" height="14">
                <rect x="1.5" y="1.5" width="5" height="5" rx="1" fill="currentColor" />
                <rect x="9.5" y="1.5" width="5" height="5" rx="1" fill="currentColor" />
                <rect x="1.5" y="9.5" width="5" height="5" rx="1" fill="currentColor" />
                <rect x="9.5" y="9.5" width="5" height="5" rx="1" fill="currentColor" />
              </svg>
            </button>
            <button
              type="button"
              class="vt-btn"
              :class="{ active: childView === 'list' }"
              :aria-pressed="childView === 'list'"
              :aria-label="t('album.listView')"
              :title="t('album.listView')"
              @click="setChildView('list')"
            >
              <svg viewBox="0 0 16 16" width="14" height="14">
                <rect x="1.5" y="2.5" width="13" height="3" rx="1" fill="currentColor" />
                <rect x="1.5" y="6.5" width="13" height="3" rx="1" fill="currentColor" />
                <rect x="1.5" y="10.5" width="13" height="3" rx="1" fill="currentColor" />
              </svg>
            </button>
          </div>
          <el-button v-if="isMapped && !readOnly && userStore.isOwner" class="ghost-btn" :loading="refreshing" @click="onRefresh">{{
            t('album.refreshMap')
          }}</el-button>
          <template v-if="!compactHeader">
            <el-button v-if="canManageAlbum" class="ghost-btn" @click="pickCover">{{ t('album.setCover') }}</el-button>
            <el-button v-if="canSelectContent" class="ghost-btn" @click="toggleSelect">{{ t('album.select') }}</el-button>
            <el-button v-if="canCopyLink" class="ghost-btn" @click="copyAlbumShare">{{ t('album.share') }}</el-button>
          </template>
          <!-- 按详情栏实际宽度收起次要操作，访客无可用操作时不展示空菜单。 -->
          <el-dropdown v-else-if="canManageAlbum || canCopyLink || cameraInMenu" trigger="click" @command="onHeaderCommand">
            <el-button class="ghost-btn album-header-more" :aria-label="t('album.moreActions')">{{ t('common.more') }}</el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-if="cameraInMenu" command="camera" :disabled="capturing">{{ t('album.takePhoto') }}</el-dropdown-item>
                <el-dropdown-item v-if="canManageAlbum" command="cover">{{ t('album.setCover') }}</el-dropdown-item>
                <el-dropdown-item v-if="canSelectContent" command="select">{{ t('album.select') }}</el-dropdown-item>
                <el-dropdown-item v-if="canCopyLink" command="share">{{ t('album.share') }}</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
          <el-button v-if="canUpload" type="primary" :loading="uploading" @click="pickPhotos">{{ t('album.uploadPhotos') }}</el-button>
          <!-- 相机直传:只在原生壳里出现(系统相机拍完直接进当前相册) -->
          <el-button v-if="canCapture && canUpload && !cameraInMenu" :loading="capturing" @click="onCapture">
            {{ t('album.takePhoto') }}
          </el-button>
          <!-- 宽屏右栏嵌入时由外壳(Album.vue)补改名/删除/收起入口 -->
          <slot name="actions" />
        </template>
      </div>
    </div>
    <LongPressMenu v-model:visible="photoMenu.visible" :items="photoActions" :x="photoMenu.x" :y="photoMenu.y" @select="actOnPhoto" />
    <input ref="coverInput" type="file" accept="image/*" class="hidden-input" @change="onCoverPicked" />
    <input ref="photoInput" type="file" accept="image/*,video/quicktime,.mov" multiple class="hidden-input" @change="onPhotosPicked" />

    <!-- 子相册(设备目录映射层级):方块/列表两种展示模式,支持多选删除 -->
    <div v-if="children.length" class="child-section">
      <!-- 方块模式:大封面卡片 -->
      <div v-if="childView === 'grid'" class="child-grid" @keydown="moveListFocus($event, '.child-tile', true)">
        <div
          v-a11y-click
          v-for="c in children"
          :key="c.id"
          class="child-tile card"
          :class="{ selected: selectMode && selectedChildIds.includes(c.id) }"
          @click="selectMode ? togglePickChild(c) : openChild(c)"
        >
          <div class="child-tile-cover">
            <AlbumThumbnail :url="c.cover" :size="56" />
            <span class="status-dot" :class="c.syncStatus || 'OFFLINE'"></span>
            <span v-if="selectMode" class="pick-badge" :class="{ on: selectedChildIds.includes(c.id) }">
              <svg viewBox="0 0 16 16" width="11" height="11">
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
          </div>
          <div class="child-tile-info paper-surface">
            <span class="child-tile-name">{{ c.name }}</span>
            <span class="child-tile-meta">
              {{ t('album.photoCount', { n: c.photoCount })
              }}<template v-if="c.childCount"> · {{ t('album.subAlbumCount', { n: c.childCount }) }}</template>
            </span>
          </div>
        </div>
      </div>
      <!-- 列表模式:横条(单个占一整行) -->
      <div v-else class="child-list" @keydown="moveListFocus($event, '.child-card')">
        <div
          v-a11y-click
          v-for="c in children"
          :key="c.id"
          class="child-card card"
          :class="{ selected: selectMode && selectedChildIds.includes(c.id) }"
          @click="selectMode ? togglePickChild(c) : openChild(c)"
        >
          <div class="child-cover">
            <AlbumThumbnail :url="c.cover" :size="30" />
            <span class="status-dot" :class="c.syncStatus || 'OFFLINE'"></span>
            <span v-if="selectMode" class="pick-badge" :class="{ on: selectedChildIds.includes(c.id) }">
              <svg viewBox="0 0 16 16" width="11" height="11">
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
          </div>
          <div class="child-info paper-heading">
            <span class="child-name">{{ c.name }}</span>
            <span class="child-meta">
              {{ t('album.photoCount', { n: c.photoCount })
              }}<template v-if="c.childCount"> · {{ t('album.subAlbumCount', { n: c.childCount }) }}</template>
            </span>
          </div>
        </div>
      </div>
    </div>

    <div
      v-loading="loading"
      class="album-body"
      :class="{ 'is-drop-target': dropActive }"
      @dragenter="onDragEnter"
      @dragover="onDragOver"
      @dragleave="onDragLeave"
      @drop="onDrop"
    >
      <div v-if="dropActive" class="drop-hint" aria-hidden="true">{{ t('album.dropHere') }}</div>
      <!-- 列表模式:缩略图行 + 多选,照片多时比瀑布好翻 -->
      <div v-if="photos.length && photoView === 'list'" class="resource-list" @keydown="moveListFocus($event, '.rl-row')">
        <div
          v-a11y-click
          v-for="p in photos"
          :key="p.id"
          class="rl-row card"
          :data-photo="p.id"
          :class="{ selected: selectMode && selectedIds.includes(p.id) }"
          @click="onPhotoClick(p)"
          @pointerdown="onPhotoPointerDown($event, p)"
          @pointerup="cancelPress"
          @pointercancel="cancelPress"
          @pointerleave="cancelPress"
          @contextmenu.prevent="showPhotoMenu($event, p)"
        >
          <span v-if="selectMode" class="pick-badge" :class="{ on: selectedIds.includes(p.id) }" @click.stop="togglePick(p.id)">
            <svg viewBox="0 0 16 16" width="11" height="11">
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
          <div class="rl-thumb">
            <AlbumThumbnail :url="p.url" :alt="p.description || ''" />
            <span v-if="p.liveVideoUrl" class="live-badge">LIVE</span>
          </div>
          <div class="rl-main">
            <span class="rl-name">{{ p.title || p.description || t('album.photoFallbackName') }}</span>
            <span class="rl-meta">
              <template v-if="p.uploaderName">{{ p.uploaderName }} · </template>{{ formatDateTime(p.takenAt) || p.location }}
            </span>
          </div>
          <button
            v-if="!selectMode && canManagePhoto(p)"
            type="button"
            class="photo-more"
            aria-haspopup="menu"
            :aria-expanded="photoMenu.visible && photoMenu.photo?.id === p.id"
            :aria-label="t('album.moreActions') + ' · ' + (p.title || p.description || t('album.photoFallbackName'))"
            @pointerdown.stop
            @click.stop="showPhotoMenu($event, p)"
            @contextmenu.stop.prevent="showPhotoMenu($event, p)"
          >
            <el-icon><MoreFilled /></el-icon>
          </button>
        </div>
      </div>
      <div v-else-if="photos.length" class="photo-wall" @keydown="moveListFocus($event, '.photo-wrap', true)">
        <div
          v-for="p in photos"
          :key="p.id"
          class="photo-card"
          :data-photo="p.id"
          :class="{ selected: selectMode && selectedIds.includes(p.id) }"
        >
          <div
            v-a11y-click
            class="photo-wrap"
            @click="onPhotoClick(p)"
            @pointerdown="onPhotoPointerDown($event, p)"
            @pointerup="cancelPress"
            @pointercancel="cancelPress"
            @pointerleave="cancelPress"
            @contextmenu.prevent="showPhotoMenu($event, p)"
          >
            <AlbumThumbnail :url="p.url" :alt="p.title || p.description || album.name" />
            <span v-if="p.liveVideoUrl" class="live-badge">LIVE</span>
            <span v-if="selectMode" class="pick-badge" :class="{ on: selectedIds.includes(p.id) }">
              <svg viewBox="0 0 16 16" width="11" height="11">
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
          </div>
          <button
            v-if="!selectMode && canManagePhoto(p)"
            type="button"
            class="photo-more"
            aria-haspopup="menu"
            :aria-expanded="photoMenu.visible && photoMenu.photo?.id === p.id"
            :aria-label="t('album.moreActions') + ' · ' + (p.title || p.description || t('album.photoFallbackName'))"
            @pointerdown.stop
            @click.stop="showPhotoMenu($event, p)"
            @contextmenu.stop.prevent="showPhotoMenu($event, p)"
          >
            <el-icon><MoreFilled /></el-icon>
          </button>
          <div v-if="p.title" class="photo-title">{{ p.title }}</div>
          <div v-if="p.description" class="photo-desc">{{ p.description }}</div>
          <div v-if="p.location || p.takenAt" class="photo-meta">
            <el-icon v-if="p.location"><Location /></el-icon>{{ p.location }} <el-icon v-if="p.takenAt"><Clock /></el-icon
            >{{ formatDateTime(p.takenAt) }}
          </div>
        </div>
      </div>
      <div v-if="loadError" class="album-load-error" role="status">
        {{ t('common.loadFailed') }} <el-button text @click="load">{{ t('common.retry') }}</el-button>
      </div>
      <el-empty
        v-else-if="!loading && !photos.length && !children.length"
        :description="userStore.isGuest ? t('album.noPublicPhotos') : t('album.emptyPhotoHint')"
      />
    </div>

    <!-- 多选移动:把选中的照片挪到另一本相册 -->
    <el-dialog v-model="moveDialog.visible" append-to-body :title="t('album.moveSelected')" width="420px">
      <div v-loading="moveDialog.loading">
        <el-select v-model="moveDialog.albumId" filterable :placeholder="t('album.moveTargetPlaceholder')" style="width: 100%">
          <el-option v-for="a in moveDialog.albums" :key="a.id" :label="a.name" :value="a.id" />
        </el-select>
      </div>
      <template #footer>
        <el-button @click="moveDialog.visible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :disabled="!moveDialog.albumId" :loading="moveDialog.moving" @click="onBatchMove">
          {{ t('common.confirm') }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="descEditor.visible" append-to-body :title="t('album.noteTitle')" width="480px">
      <el-input
        v-model="descEditor.title"
        class="desc-title-input"
        maxlength="100"
        show-word-limit
        :placeholder="t('album.titlePlaceholder')"
      />
      <el-input v-model="descEditor.value" type="textarea" :rows="3" :placeholder="t('album.notePlaceholder')" />
      <template #footer>
        <el-button v-if="aiCaption.available" class="desc-ai-btn" :loading="descEditor.generating" @click="generateIntoEditor">
          <el-icon><MagicStick /></el-icon>{{ t('album.aiCaption') }}
        </el-button>
        <el-button @click="descEditor.visible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="descEditor.saving" @click="onSaveDesc">{{ t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 单张照片的分享范围:不选圈 = 只给自家人 -->
    <el-dialog v-model="photoAudience.visible" append-to-body :title="t('audience.label')" width="420px">
      <div v-loading="photoAudience.loading">
        <AudiencePicker v-if="photoShare.canShare" v-model="photoShare.selected" :families="photoShare.families" />
        <p v-else class="audience-hint">{{ t('audience.canShareFalse') }}</p>
      </div>
      <template #footer>
        <el-button @click="photoAudience.visible = false">{{ t('common.cancel') }}</el-button>
        <el-button type="primary" :disabled="photoAudience.loading || !photoShare.canShare" @click="savePhotoAudience">
          {{ t('common.save') }}
        </el-button>
      </template>
    </el-dialog>

    <PhotoViewer
      v-model:visible="viewer.visible"
      :photos="photos"
      :initial-index="viewer.index"
      :share-of="shareOf"
      :can-delete-of="canManagePhoto"
      @delete="onViewerDelete"
      @close="clearPhotoQuery"
    />
  </div>
</template>

<script setup>
import TouchBind from '@/components/TouchBind.vue'
import LongPressMenu from '@/components/ui/LongPressMenu.vue'
import { moveListFocus } from '@/utils/listNavigation'
import { usePhotoPosition } from './useAlbumBrowse'
import { ref, reactive, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { albumApi, photoApi, audienceApi } from '@/api'
import { useAudience } from '@/composables/useAudience'
import { usePickSelect } from '@/composables/usePickSelect'
import { useViewMode } from '@/composables/useViewMode'
import { useUserStore } from '@/stores/user'
import { ElMessage, ElMessageBox } from 'element-plus'
import { MoreFilled, Location, Clock, MagicStick } from '@element-plus/icons-vue'
import { useI18n } from 'vue-i18n'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PhotoViewer from '@/components/PhotoViewer.vue'
import AlbumThumbnail from '@/components/AlbumThumbnail.vue'
import { albumMemoryKey } from '@/utils/albumImages'
import AudiencePicker from '@/components/common/AudiencePicker.vue'
import { shareId } from '@/utils/shareId'
import { albumReadOnly, albumUploadPlan, confirmedAlbumPhotos, photoShareDestination, publicAlbumPath } from '@/utils/albumPhotos'
import { isNativeApp } from '@/utils/platform'
import { VISIBILITY, visibilityLabel } from '@/utils/visibility'
import { formatRelativeTime, formatDateTime } from '@/utils/datetime'
import { useSyncStore } from '@/stores/sync'
import { useDevice } from '@/composables/useDevice'

// 受控组件:宽屏右栏传 albumId / inline;直接访问 /album/:id 或分享链接时不传,回落路由参数
const props = defineProps({
  albumId: { type: [String, Number], default: null },
  shareToken: { type: String, default: '' },
  inline: { type: Boolean, default: false },
})
const emit = defineEmits(['open-album', 'close'])

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const { hasPointer, isMobile } = useDevice()
const { t } = useI18n()
const currentShareToken = computed(() => props.shareToken || route.params.token || '')
const currentAlbumId = computed(() => props.albumId ?? route.params.id)
const sheet = ref(null)
const { restorePosition, sheetWidth } = usePhotoPosition(userStore.userInfo, sheet, currentAlbumId, currentShareToken)
const album = ref({})
const photos = ref([])
const children = ref([])
const refreshing = ref(false)
const loading = ref(false)
const loadError = ref(false)
let loadSequence = 0
const descEditor = reactive({ visible: false, title: '', value: '', currentId: null, generating: false, saving: false })
// 照片 AI 标题描述:available=家庭已绑定看图模型(没绑定就不显示入口);enabled=新上传照片自动生成
const aiCaption = reactive({ available: false, enabled: false, batchRunning: false })
let aiCaptionStateLoaded = false
const viewer = reactive({ visible: false, index: 0 })
// 单张照片的分享范围(亲友圈):不选圈 = 只给自家人
const photoAudience = reactive({ visible: false, loading: false, photoId: null })
const { state: photoShare, load: loadPhotoAudience } = useAudience('photo')

// 映射相册:只读(影子记录),隐藏上传与照片管理;别人家分享进来的相册同样只读
const isMapped = computed(() => !!album.value.sourceDeviceId)
// 相册可见范围:新列优先,老数据按 type 推导;照片可见范围跟随相册
const albumVisibility = computed(() => album.value.visibility || (album.value.type === 'private' ? VISIBILITY.PRIVATE : VISIBILITY.PUBLIC))
const visTagType = computed(() => (albumVisibility.value === VISIBILITY.PUBLIC ? 'primary' : 'warning'))
// 单张照片分享只在「亲友圈」相册里有意义(照片本身跟随相册可见范围)
const canEditPhotoAudience = (photo) =>
  canManagePhoto(photo) && albumVisibility.value === VISIBILITY.CIRCLE && photo.visibility !== VISIBILITY.PRIVATE
const sharedFrom = ref(null)
const readOnly = ref(true)
const sharedFromText = computed(() => {
  const s = sharedFrom.value
  if (!s) return ''
  return t('audience.sharedFrom', { name: s.alias || s.familyName || '' })
})
const statusText = computed(
  () =>
    ({
      VALID: t('album.statusValid'),
      OFFLINE: t('album.statusOffline'),
      MISSING: t('album.statusMissing'),
      SYNCING: t('album.statusSyncing'),
    })[album.value.syncStatus] || '',
)

// 相对时间(x 前)
const timeAgo = (d) => formatRelativeTime(t, d)

// 照片管理权限:家长或上传者本人;映射相册与别人家分享来的相册只读
const canManagePhoto = (p) =>
  !isMapped.value && !readOnly.value && userStore.isLoggedIn && (userStore.isOwner || p.authorId === userStore.userInfo?.id)

// 右键、键盘菜单键和可见按钮共用权限与二次确认，长按仍然进入多选。
const photoMenu = reactive({ visible: false, photo: null, x: 0, y: 0 })
const photoActions = computed(() => [
  { key: 'edit', label: t('album.editNote') },
  ...(aiCaption.available ? [{ key: 'caption', label: t('album.aiCaption') }] : []),
  ...(photoMenu.photo && canEditPhotoAudience(photoMenu.photo) ? [{ key: 'share', label: t('album.share') }] : []),
  { key: 'delete', type: 'danger', label: t('common.delete') },
])
function showPhotoMenu(event, photo) {
  if (selectMode.value || !canManagePhoto(photo) || currentShareToken.value) return
  if (event.type === 'contextmenu' && event.pointerType === 'touch') return
  cancelPress()
  const anchor = event.currentTarget
  anchor.focus({ preventScroll: true })
  const rect = anchor.getBoundingClientRect()
  const pointer = event.type === 'contextmenu' && (event.clientX || event.clientY)
  Object.assign(photoMenu, { visible: true, photo, x: pointer ? event.clientX : rect.left, y: pointer ? event.clientY : rect.bottom })
}
function actOnPhoto({ key }) {
  const photo = photoMenu.photo
  if (!photo || !canManagePhoto(photo) || selectMode.value || currentShareToken.value) return
  if (key === 'edit') openDesc(photo)
  if (key === 'caption' && aiCaption.available) openAiCaption(photo)
  if (key === 'share' && canEditPhotoAudience(photo)) openPhotoAudience(photo)
  if (key === 'delete') return onDelPhoto(photo)
}

// 相册分享链接基准(公开相册才有):游客凭链接查看,家庭需已公开
const shareBase = computed(() => {
  const path = publicAlbumPath(album.value)
  return path ? location.origin + path : ''
})
const shareOf = (photo) => photoShareDestination(album.value, photo, !!currentShareToken.value)

function openPhotoQuery() {
  const token = route.query.p
  if (props.inline || !token) return
  const index = photos.value.findIndex((photo) => shareId(photo.id) === String(token))
  if (index >= 0) {
    viewer.index = index
    viewer.visible = true
  }
}
function clearPhotoQuery() {
  if (props.inline || !route.query.p) return
  const query = { ...route.query }
  delete query.p
  router.replace({ path: route.path, query, hash: route.hash })
}
watch(
  () => route.query.p,
  () => {
    if (!loading.value) openPhotoQuery()
  },
)

// 拉取相册详情与照片列表:分享模式走令牌接口(游客可访问),普通模式走详情接口
const load = async () => {
  const firstLoad = !album.value.id
  const sequence = ++loadSequence
  loading.value = true
  loadError.value = false
  try {
    const data = currentShareToken.value ? await albumApi.shared(currentShareToken.value) : await albumApi.detail(currentAlbumId.value)
    if (sequence !== loadSequence) return
    album.value = data.album || {}
    photos.value = data.photos || []
    children.value = data.children || []
    parents.value = data.parents || []
    sharedFrom.value = data.sharedFrom || null
    readOnly.value = albumReadOnly(data, currentShareToken.value, userStore.isLoggedIn)
    if (album.value.id && !currentShareToken.value) localStorage.setItem(albumMemoryKey(userStore.userInfo), String(album.value.id))
    // 分享链接带 ?p= 混淆照片ID时,定位到该照片并打开播放页(仅整页分享模式;右栏嵌入不受 URL 旧参数影响)
    openPhotoQuery()
    ensureAiCaptionState()
    if (firstLoad) restorePosition()
  } catch {
    if (sequence === loadSequence) loadError.value = true
  } finally {
    if (sequence === loadSequence) loading.value = false
  }
}

// 面包屑:家庭相册 → 各级父相册(可点) → 当前相册
const parents = ref([])
const breadcrumbItems = computed(() => [
  { label: t('album.familyTitle'), to: '/album' },
  ...parents.value.map((p) => ({ label: p.name, to: `/album/${p.id}` })),
  { label: album.value.name || t('album.title') },
])

// 手动刷新映射相册(递归子树,后台执行)
const onRefresh = async () => {
  if (readOnly.value || !isMapped.value || !userStore.isOwner || refreshing.value) return
  refreshing.value = true
  try {
    await albumApi.refresh(currentAlbumId.value)
    ElMessage.success(t('album.refreshStarted'))
  } finally {
    refreshing.value = false
  }
}

// 批量上传照片(含实况照片:静态图 + 同名 MOV 一并提交,后端按同名配对)
const photoInput = ref(null)
const uploading = ref(false)
// 系统选片/拍照期间可能切换右栏相册或家庭。只允许提交到发起操作时的目标。
const uploadTarget = computed(() => {
  if (readOnly.value || !userStore.isLoggedIn || currentShareToken.value || String(album.value.id) !== String(currentAlbumId.value))
    return ''
  return [userStore.userInfo?.id, userStore.userInfo?.familyId, currentAlbumId.value].join(':')
})
let pickerTarget = ''
const pickPhotos = () => {
  pickerTarget = uploadTarget.value
  photoInput.value?.click()
}
const uploadFiles = async (files, target = uploadTarget.value) => {
  const list = Array.from(files || [])
  if (!list.length || uploading.value) return
  if (!target || target !== uploadTarget.value || isMapped.value) return ElMessage.warning(t('album.uploadTargetChanged'))
  const { expected, error } = albumUploadPlan(list)
  if (error) return ElMessage.warning(t(error))
  const id = currentAlbumId.value
  uploading.value = true
  try {
    const rows = await photoApi.upload(id, list)
    if (target !== uploadTarget.value) return
    const actual = confirmedAlbumPhotos(rows, id)
    if (actual !== expected || rows?.length !== expected) {
      ElMessage.error(t('album.uploadMismatch', { actual, expected }))
      return
    }
    ElMessage.success(t('album.uploadSuccess'))
  } catch {
    // 请求层已报告网络/业务错误。批量写入可能部分成功，刷新后再决定补传哪些照片。
    if (list.length > 1 && target === uploadTarget.value) ElMessage.warning(t('album.uploadCheck'))
  } finally {
    uploading.value = false
    if (target === uploadTarget.value) load()
  }
}
const onPhotosPicked = async (e) => {
  const input = e.target
  try {
    await uploadFiles(input.files, pickerTarget)
  } finally {
    input.value = ''
  }
}

// 相机直传:仅原生壳可用(有无相机由原生桥回报,没有就不显示按钮)
const canCapture = ref(false)
const capturing = ref(false)
if (isNativeApp()) {
  import('@/native/camera')
    .then((m) => m.cameraAvailable())
    .then((ok) => {
      canCapture.value = !!ok
    })
    .catch(() => {})
}

const onCapture = async () => {
  if (capturing.value || uploading.value || !uploadTarget.value || isMapped.value) return
  const target = uploadTarget.value
  capturing.value = true
  try {
    const m = await import('@/native/camera')
    const file = await m.capturePhoto()
    await uploadFiles([file], target)
  } catch (e) {
    // 用户点取消是正常操作,不弹错
    if (e && e.code !== 'cancel') {
      console.warn('[album] 拍照上传失败', e)
      ElMessage.error(t('album.captureFailed'))
    }
  } finally {
    capturing.value = false
  }
}

// 复制相册分享链接(仅家庭已公开时外人可打开,否则 404)
const copyAlbumShare = async () => {
  if (!shareBase.value) return
  try {
    await navigator.clipboard.writeText(shareBase.value)
    ElMessage.success(t('photoViewer.linkCopied'))
  } catch {
    ElMessage.error(t('photoViewer.copyFailed'))
  }
}

// 照片 AI 标题描述:只查一次配置状态;分享模式/只读相册不显示入口
const loadAiCaptionState = async () => {
  if (!userStore.isLoggedIn || currentShareToken.value || readOnly.value) {
    aiCaption.available = false
    return
  }
  try {
    const s = await photoApi.aiCaptionStatus()
    aiCaption.available = !!s?.available
    aiCaption.enabled = !!s?.enabled
  } catch {
    aiCaption.available = false
  }
}
const ensureAiCaptionState = () => {
  if (aiCaptionStateLoaded) return
  aiCaptionStateLoaded = true
  loadAiCaptionState()
}

// 打开标题/备注编辑框,记录当前照片
const openDesc = (p) => {
  descEditor.currentId = p.id
  descEditor.title = p.title || ''
  descEditor.value = p.description || ''
  descEditor.visible = true
}

// 悬停「AI 生成」:打开编辑框并先跑一次预览,用户看过再决定保存
const openAiCaption = (p) => {
  openDesc(p)
  generateIntoEditor()
}

// 只生成不落库(预览),填进弹窗输入框;失败由请求层提示并保留原内容
const generateIntoEditor = async () => {
  if (!descEditor.currentId || descEditor.generating) return
  descEditor.generating = true
  try {
    const r = await photoApi.aiCaption(descEditor.currentId, true)
    if (r?.title) descEditor.title = r.title
    if (r?.description) descEditor.value = r.description
  } catch {
    /* 请求层已提示 */
  } finally {
    descEditor.generating = false
  }
}

const onSaveDesc = async () => {
  if (descEditor.saving) return
  descEditor.saving = true
  try {
    await photoApi.updatePhoto(descEditor.currentId, { title: descEditor.title, description: descEditor.value })
    ElMessage.success(t('common.saved'))
    descEditor.visible = false
    load()
  } finally {
    descEditor.saving = false
  }
}

// 多选批量生成:后端逐张校验并保存,失败的只统计数量
const onAiCaptionSelected = async () => {
  if (!selectedIds.value.length || aiCaption.batchRunning) return
  if (selectedIds.value.length > 20) {
    ElMessage.warning(t('album.aiCaptionTooMany', { n: 20 }))
    return
  }
  aiCaption.batchRunning = true
  try {
    const r = await photoApi.aiCaptionBatch([...selectedIds.value])
    if (r?.failed) ElMessage.warning(t('album.aiCaptionPartial', { ok: r.updated || 0, failed: r.failed }))
    else ElMessage.success(t('album.aiCaptionDone', { n: r?.updated || 0 }))
    exit()
    selectedChildIds.value = []
    load()
  } catch {
    /* 请求层已提示 */
  } finally {
    aiCaption.batchRunning = false
  }
}

const onDelPhoto = async (p) => {
  if (!canManagePhoto(p)) return
  await ElMessageBox.confirm(t('album.photoDeleteConfirm'), t('common.tip'), { type: 'warning', closeOnClickModal: true })
  if (!canManagePhoto(p) || !photos.value.some((photo) => photo.id === p.id)) return
  await photoApi.remove(p.id)
  ElMessage.success(t('common.deleted'))
  load()
}

// 查看器右上角删除:复用相册页确认与删除流程,删完关掉查看器(照片列表已变)
const onViewerDelete = async ({ photo }) => {
  try {
    await onDelPhoto(photo)
    viewer.visible = false
  } catch {
    /* 取消确认或请求层已提示 */
  }
}

// 照片分享范围:打开时读当前设置(可选圈随家庭缓存一次)
const openPhotoAudience = async (p) => {
  if (!canEditPhotoAudience(p)) return
  photoAudience.visible = true
  photoAudience.loading = true
  photoAudience.photoId = p.id
  try {
    await loadPhotoAudience(p.id)
  } finally {
    if (photoAudience.photoId === p.id) photoAudience.loading = false
  }
}

const savePhotoAudience = async () => {
  const photo = photos.value.find((p) => p.id === photoAudience.photoId)
  if (!photo || !canEditPhotoAudience(photo) || photoAudience.loading || !photoShare.canShare) return
  try {
    const picked = [...photoShare.selected]
    const res = await audienceApi.save('photo', photoAudience.photoId, picked)
    photoAudience.visible = false
    load()
    if (picked.length && res?.targetCount === 0) ElMessage.info(t('audience.noTarget'))
    else ElMessage.success(t('common.saved'))
  } catch {
    /* 请求层已提示 */
  }
}

const openViewer = (p) => {
  viewer.index = photos.value.findIndex((x) => x.id === p.id)
  if (viewer.index < 0) viewer.index = 0
  viewer.visible = true
}

// 子相册下钻:右栏嵌入时交给外壳改选中(不跳页);整页模式仍走路由,深链与窄屏行为不变
const openChild = (c) => {
  if (props.inline) emit('open-album', c.id)
  else router.push(`/album/${c.id}`)
}

// ---------- 相册封面(自定义,优先于照片封面) ----------
const coverInput = ref(null)
// 相册管理权限:家长或创建者,且非游客分享模式
const canManageAlbum = computed(
  () =>
    !currentShareToken.value &&
    !readOnly.value &&
    userStore.isLoggedIn &&
    (userStore.isOwner || album.value.createdBy === userStore.userInfo?.id),
)
const canSelectContent = computed(() => canManageAlbum.value && ((!isMapped.value && photos.value.length > 0) || children.value.length > 0))
const canCopyLink = computed(() => !!shareBase.value)
const canUpload = computed(() => userStore.isLoggedIn && !currentShareToken.value && !isMapped.value && !readOnly.value)
const compactHeader = computed(() => isMobile.value || sheetWidth.value < (children.value.length ? 800 : 680))
const cameraInMenu = computed(() => canCapture.value && canUpload.value && sheetWidth.value < (props.inline ? 540 : 360))
let coverTarget = ''
const pickCover = () => {
  coverTarget = uploadTarget.value
  coverInput.value?.click()
}
const onCoverPicked = async (e) => {
  const file = e.target.files?.[0]
  if (!file) return
  if (!coverTarget || coverTarget !== uploadTarget.value || !canManageAlbum.value) {
    e.target.value = ''
    return ElMessage.warning(t('album.uploadTargetChanged'))
  }
  await albumApi.setCover(currentAlbumId.value, file)
  ElMessage.success(t('common.saved'))
  e.target.value = ''
  load()
}

// ---------- 子相册展示模式(方块/列表,localStorage 记忆) ----------
const childView = ref(localStorage.getItem('ihomy:album:childView') || 'grid')
const setChildView = (v) => {
  childView.value = v
  localStorage.setItem('ihomy:album:childView', v)
}
// 照片展示模式(网格/列表):本机记忆,切换即持久化
const photoView = useViewMode('album-photos')
const selectAllPhotos = () => selectAll(photos.value.map((p) => p.id))

// ---------- 子相册 + 照片多选(照片走 usePickSelect:含长按进多选;子相册选择集页面自管) ----------
const {
  selectMode,
  selectedIds,
  toggle: togglePick,
  enter,
  exit,
  selectAll,
  pressStart,
  cancelPress,
  swallowClick,
  dispose,
} = usePickSelect({
  enabled: () => userStore.isLoggedIn && !currentShareToken.value && !isMapped.value && !readOnly.value,
  onLongPress: () => {
    selectedChildIds.value = []
  },
})

// ---------- 拖拽上传(T7):鼠标把系统文件拖进照片墙,松手即上传 ----------
const dropActive = ref(false)
// 进入计数:照片卡等子元素间移动会连续触发 enter/leave,计数归零才算真正离开
let dragDepth = 0
// 登录、非公开分享、非映射只读、非多选、且有精细指针时才接
const canDrop = computed(
  () => userStore.isLoggedIn && !currentShareToken.value && !isMapped.value && !readOnly.value && !selectMode.value && hasPointer.value,
)
const isFileDrag = (e) => Array.from(e.dataTransfer?.types || []).includes('Files')
const clearDrop = () => {
  dragDepth = 0
  dropActive.value = false
  document.body.classList.remove('dragging-files')
}
const onDragEnter = (e) => {
  if (!canDrop.value || !isFileDrag(e)) return
  e.preventDefault()
  dragDepth += 1
  dropActive.value = true
  document.body.classList.add('dragging-files')
}
const onDragOver = (e) => {
  if (!isFileDrag(e)) return
  // 任何情况下都要 preventDefault:否则松手时浏览器会直接打开拖入的文件
  e.preventDefault()
  if (!canDrop.value) {
    if (e.dataTransfer) e.dataTransfer.dropEffect = 'none'
    return
  }
  if (e.dataTransfer) e.dataTransfer.dropEffect = 'copy'
}
const onDragLeave = () => {
  dragDepth = Math.max(0, dragDepth - 1)
  if (!dragDepth) clearDrop()
}
const onDrop = async (e) => {
  e.preventDefault()
  if (!canDrop.value) return
  const files = Array.from(e.dataTransfer?.files || [])
  clearDrop()
  if (!files.length) {
    // 部分 ROM 给的是 content:// URI,DataTransfer.files 可能为空:给提示而不是静默失败
    ElMessage.warning(t('album.dropNoFile'))
    return
  }
  const accepted = files.filter((f) => /^(image|video)\//i.test(f.type) || /\.(heif|heic|jpe?g|png|webp|mov|mp4|m4v)$/i.test(f.name))
  if (!accepted.length || accepted.length !== files.length) {
    ElMessage.warning(t('album.dropWrongType'))
    return
  }
  await uploadFiles(accepted)
}

const selectedChildIds = ref([]) // 选中子相册 id
const batchDeleting = ref(false)
const toggleSelect = () => {
  if (selectMode.value) exit()
  else enter()
  selectedChildIds.value = []
}
const togglePickChild = (c) => {
  const i = selectedChildIds.value.indexOf(c.id)
  if (i >= 0) selectedChildIds.value.splice(i, 1)
  else selectedChildIds.value.push(c.id)
}
const selectSummary = computed(() => {
  const a = selectedChildIds.value.length
  const p = selectedIds.value.length
  if (a && p) return t('album.selectedMixed', { a, p })
  if (a) return t('album.selectedAlbums', { n: a })
  return t('album.selectedCount', { n: p })
})
const onBatchDelete = async () => {
  const a = selectedChildIds.value.length
  const p = selectedIds.value.length
  await ElMessageBox.confirm(t('album.batchMixedConfirm', { a, p }), t('common.tip'), { type: 'warning', closeOnClickModal: true })
  batchDeleting.value = true
  try {
    for (const id of [...selectedChildIds.value]) await albumApi.remove(id)
    for (const id of [...selectedIds.value]) await photoApi.remove(id)
    ElMessage.success(t('common.deleted'))
    selectedIds.value = []
    selectedChildIds.value = []
    selectMode.value = false
    load()
  } finally {
    batchDeleting.value = false
  }
}

// ---------- 多选移动到其他相册 ----------
const moveDialog = reactive({ visible: false, loading: false, moving: false, albumId: null, albums: [] })
const openMoveDialog = async () => {
  moveDialog.visible = true
  moveDialog.albumId = null
  moveDialog.loading = true
  try {
    // 排除当前相册(移动到自己没有意义);路由 id 是字符串,按数字比
    moveDialog.albums = ((await albumApi.list()) || []).filter((a) => a.id !== Number(currentAlbumId.value))
  } catch {
    moveDialog.albums = []
  } finally {
    moveDialog.loading = false
  }
}
const onBatchMove = async () => {
  if (!moveDialog.albumId || !selectedIds.value.length) return
  moveDialog.moving = true
  try {
    const moved = await photoApi.batchMove([...selectedIds.value], moveDialog.albumId)
    ElMessage.success(t('album.moveDone', { n: moved }))
    moveDialog.visible = false
    exit()
    selectedChildIds.value = []
    load()
  } catch {
    /* 请求层已提示 */
  } finally {
    moveDialog.moving = false
  }
}

// ---------- 后台同步完成时自动刷新(停留在本页也能看到新照片) ----------
const syncStore = useSyncStore()
watch(
  () => syncStore.doneCount,
  () => load(),
)

// 受控 id 变化(右栏换相册 / 路由参数变化)时重拉,并清掉上一本的选中与播放器状态
watch([currentAlbumId, currentShareToken], () => {
  photoMenu.visible = false
  photoMenu.photo = null
  album.value = {}
  photos.value = []
  children.value = []
  parents.value = []
  readOnly.value = true
  photoAudience.visible = false
  photoAudience.photoId = null
  exit()
  selectedChildIds.value = []
  viewer.visible = false
  clearDrop()
  load()
})

onMounted(() => {
  load()
  // 拖拽中切窗/失焦时浏览器不再补 dragleave,兜底清掉高亮与光标
  window.addEventListener('blur', clearDrop)
})
// ---------- 手机长按多选:长按照片直接进入选择模式并选中,删除不必再精确点小按钮 ----------
// 计时/吞 click/选择集都在 usePickSelect;这里只做模板事件转发
const onPhotoPointerDown = (event, p) => {
  if (event.button === 0 && (event.pointerType === 'touch' || isMobile.value)) pressStart(p)
}
const onPhotoClick = (p) => {
  // 长按已经选中了这张:吞掉松手后的 click,避免又弹出播放页
  if (swallowClick()) return
  if (selectMode.value) togglePick(p.id)
  else openViewer(p)
}

// 更多菜单与直接显示的按钮共用权限，打开菜单后切换相册也不能执行旧操作。
const onHeaderCommand = (cmd) => {
  if (cmd === 'camera' && cameraInMenu.value) onCapture()
  else if (cmd === 'cover' && canManageAlbum.value) pickCover()
  else if (cmd === 'select' && canSelectContent.value) toggleSelect()
  else if (cmd === 'share' && canCopyLink.value) copyAlbumShare()
}

onBeforeUnmount(() => {
  readOnly.value = true
  loadSequence++
  dispose()
  window.removeEventListener('blur', clearDrop)
  clearDrop()
})
</script>

<style scoped>
/* 右栏嵌入:不再套 .page(全局 1100px/内边距在这里没意义),只保留内容本身 */
.album-inline {
  min-width: 0;
}
.hidden-input {
  display: none;
}
.album-header {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  margin-bottom: 16px;
  padding: 10px 16px; /* 对齐全局 .page-toolbar 规范高度 */
}
.album-header h2 {
  color: var(--color-primary);
  margin-bottom: 6px;
}
.album-head-info {
  display: flex;
  min-width: 0;
  overflow-wrap: anywhere;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
}
.album-name {
  font-size: 17px;
  font-weight: 600;
  color: var(--color-primary);
  display: inline-flex;
  align-items: center;
}
.photo-count {
  font-size: 13px;
  color: var(--color-text-secondary);
}
.mapped-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--color-text-secondary);
  padding: 3px 10px;
  border-radius: 8px;
  background: var(--color-bg-2, #f3eee6);
}
.mapped-badge .synced-at {
  color: var(--color-text-secondary);
  opacity: 0.7;
}
/* 别人家分享进来的相册:标题旁标出来源,只读 */
.shared-badge {
  display: inline-flex;
  align-items: center;
  font-size: 12px;
  color: #fff;
  padding: 3px 10px;
  border-radius: 8px;
  background: rgba(var(--color-brand-rgb), 0.85);
}
.audience-hint {
  margin: 0;
  font-size: 13px;
  line-height: 1.5;
  color: var(--color-text-secondary);
}
.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
}
.status-dot.VALID {
  background: #67b26b;
  box-shadow: 0 0 4px rgba(103, 178, 107, 0.9);
}
.status-dot.OFFLINE,
.status-dot.SYNCING {
  background: #9a9a9a;
}
.status-dot.MISSING {
  background: #b96058;
  box-shadow: 0 0 4px rgba(185, 96, 88, 0.9);
}
.child-section {
  margin-bottom: 20px;
}
.child-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  gap: 14px;
}
.child-tile {
  overflow: hidden;
  cursor: pointer;
  transition:
    transform 0.15s,
    box-shadow 0.15s;
}
.child-tile:hover {
  transform: translateY(-3px);
  box-shadow: 0 8px 24px rgba(31, 58, 95, 0.15);
}
.child-tile.selected {
  outline: 2px solid var(--leaf-accent);
  outline-offset: -2px;
}
.child-tile-cover {
  position: relative;
  aspect-ratio: 4 / 3;
}
.album-load-error {
  padding: 1.5rem;
  text-align: center;
  color: var(--color-text-secondary);
}
.child-tile-cover .status-dot {
  position: absolute;
  top: 8px;
  right: 8px;
  border: 2px solid var(--color-bg, #fcf8f0);
}
.child-tile-info {
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.child-tile-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.child-tile-meta {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.child-list {
  display: grid;
  grid-template-columns: 1fr;
  gap: 10px;
}
.child-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 12px;
  cursor: pointer;
  transition:
    transform 0.15s,
    box-shadow 0.15s;
}
.child-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 6px 18px rgba(31, 58, 95, 0.12);
}
.child-card.selected {
  outline: 2px solid var(--leaf-accent);
  outline-offset: -2px;
}
.child-cover {
  position: relative;
  width: 52px;
  height: 52px;
  border-radius: 8px;
  overflow: hidden;
  background-size: cover;
  background-position: center;
  background-color: var(--color-bg-2, #eef2f7);
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
}
.child-cover .status-dot {
  position: absolute;
  bottom: -2px;
  right: -2px;
  border: 2px solid var(--color-bg, #fcf8f0);
}
.child-info {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}
.child-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.child-meta {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.select-count {
  font-size: 13px;
  color: var(--color-text-secondary);
}
.photo-card.selected .photo-wrap {
  outline: 2px solid var(--leaf-accent);
  outline-offset: -2px;
}
.live-badge {
  position: absolute;
  top: 8px;
  right: 8px;
  padding: 1px 7px;
  border-radius: 10px;
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.5px;
  color: #fff;
  background: rgba(0, 0, 0, 0.45);
  backdrop-filter: blur(4px);
  pointer-events: none;
}
.album-desc {
  margin-top: 8px;
  color: var(--color-text-secondary);
  font-size: 13px;
}
.album-head-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}
.album-head-actions {
  display: flex;
  flex-wrap: wrap;
  max-width: 100%;
  flex-direction: row;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}
.album-body {
  margin-top: 20px;
  position: relative;
}
/* 拖拽上传落点(只在鼠标拖文件进来时出现):虚线框 + 轻遮罩,不挡任何点击 */
.album-body.is-drop-target::before {
  content: '';
  position: absolute;
  inset: -8px;
  z-index: 2;
  border: 2px dashed var(--color-brand);
  border-radius: 14px;
  background: rgba(var(--color-brand-rgb), 0.06);
  pointer-events: none;
}
.drop-hint {
  position: absolute;
  top: -14px;
  left: 50%;
  z-index: 3;
  transform: translateX(-50%);
  padding: 6px 14px;
  border-radius: 999px;
  background: var(--color-brand);
  color: var(--color-brand-text);
  font-size: 12.5px;
  white-space: nowrap;
  pointer-events: none;
}
.photo-wall {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 14px;
}
.photo-card {
  position: relative;
}
.photo-wrap {
  position: relative;
  aspect-ratio: 1 / 1;
  overflow: hidden;
  border-radius: 10px;
  cursor: pointer;
}
.photo-wrap img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.2s;
}
.photo-wrap:hover img {
  transform: scale(1.05);
}
.photo-more {
  display: grid;
  place-items: center;
  flex: 0 0 44px;
  width: 44px;
  height: 44px;
  padding: 0;
  border: none;
  background: transparent;
  cursor: pointer;
  color: var(--color-text-secondary);
}
.photo-more .el-icon {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  font-size: 17px;
}
.photo-card .photo-more {
  position: absolute;
  right: 0;
  top: 0;
}
.photo-card .photo-more .el-icon {
  color: white;
  background: rgb(37 29 22 / 65%);
}
.photo-more:is(:active, :hover, [aria-expanded='true']) .el-icon {
  color: var(--color-card);
  background: var(--color-primary);
}
.photo-title {
  margin-top: 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text-primary);
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.photo-desc {
  margin-top: 6px;
  font-size: 12px;
  color: var(--color-text-secondary);
  line-height: 1.4;
}
.desc-title-input {
  margin-bottom: 10px;
}
.desc-ai-btn {
  margin-right: auto;
}
.photo-meta {
  display: flex;
  gap: 6px;
  align-items: center;
  margin-top: 2px;
  font-size: 11px;
  color: var(--color-text-secondary);
}

@media (max-width: 768px) {
  .photo-wall {
    grid-template-columns: repeat(2, 1fr);
    gap: 6px;
  }
  .album-header {
    flex-direction: column;
    align-items: flex-start;
    gap: 10px;
    padding: 12px;
  }
  /* 标题行按钮:手机上只留上传/拍照 + 更多,间距收紧,不再挤成好几行 */
  .album-head-actions {
    flex-wrap: wrap;
    gap: 6px;
    width: 100%;
  }
  .album-head-actions :deep(.el-button) {
    margin-left: 0;
    padding: 5px 9px;
    font-size: 12.5px;
  }
  .album-title {
    font-size: 18px;
  }
  .upload-bar {
    flex-direction: column;
    gap: 8px;
  }
}
</style>
