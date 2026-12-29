<!-- 日记书单页:首页带页眉(日期/时间/心情/天气)+ 正文裁剪窗口(504px/页)+ 页脚页码 -->
<template>
  <div class="sheet diary-paper" :class="sideClass">
    <div v-if="page.blank" class="sheet-head"></div>
    <div v-else class="sheet-head">
      <template v-if="page.first">
        <div class="head-row">
          <div class="head-left">
            <div class="hl-line">{{ dateStr }}</div>
            <div class="hl-line">{{ timeStr }}</div>
          </div>
          <div class="head-right">
            <div class="mw-line">
              <span class="mw-icon">{{ page.e.mood || '😊' }}</span
              >{{ moodLabel(page.e.mood) }}
            </div>
            <div class="mw-line">
              <span class="mw-icon">{{ page.e.weather || '☀️' }}</span
              >{{ weatherLabel(page.e.weather) }}
            </div>
          </div>
        </div>
        <div v-if="canEdit || canDelete || shareable" class="head-actions">
          <TouchBind v-if="page.e?.id && !page.e?.sharedFrom" compact size="small" kind="DIARY" :id="page.e.id" />
          <template v-if="canEdit">
            <el-tooltip :content="$t('common.edit')" placement="top" :show-after="300">
              <el-button size="small" text @click.stop="$emit('action', 'edit')"
                ><el-icon><Edit /></el-icon
              ></el-button>
            </el-tooltip>
          </template>
          <template v-if="canDelete">
            <el-tooltip :content="$t('common.delete')" placement="top" :show-after="300">
              <el-button size="small" text type="danger" @click.stop="$emit('action', 'delete')"
                ><el-icon><Delete /></el-icon
              ></el-button>
            </el-tooltip>
          </template>
          <el-tooltip v-if="shareable && loggedIn" :content="$t('common.share')" placement="top" :show-after="300">
            <el-button size="small" text @click.stop="$emit('action', 'share')"
              ><el-icon><Share /></el-icon
            ></el-button>
          </el-tooltip>
          <el-tooltip
            v-if="shareable && loggedIn && page.e.visibility !== 'PRIVATE'"
            :content="$t('chat.share.toChat')"
            placement="top"
            :show-after="300"
          >
            <el-button size="small" text @click.stop="$emit('action', 'chat-share')"
              ><el-icon><ChatDotRound /></el-icon
            ></el-button>
          </el-tooltip>
        </div>
      </template>
    </div>

    <div class="sheet-body">
      <div class="ruling-bg"></div>
      <div v-if="page.photos?.length" class="diary-photo-grid">
        <img
          v-for="(photo, index) in page.photos"
          :key="index"
          :src="photo"
          :alt="$t('device.photoNumber', { number: (page.p - page.e._paperPages) * 4 + index + 1 })"
        />
      </div>
      <div v-else-if="!page.blank" class="page-text" :style="{ transform: `translateY(${-(page.p || 0) * PAGE_H}px)` }">
        {{ page.e.content }}
      </div>
      <template v-if="!page.blank && strokes.length">
        <canvas ref="markRef" class="doodle-canvas doodle-mark" :style="canvasStyle"></canvas>
        <canvas ref="inkRef" class="doodle-canvas" :style="canvasStyle"></canvas>
      </template>
    </div>

    <div class="sheet-foot">
      <span v-if="!page.blank && page.first && page.e.visibility === 'PRIVATE'" class="vis-tag private">{{ $t('diary.onlySelf') }}</span>
      <span v-else-if="!page.blank && page.first && page.e.visibility === 'PUBLIC'" class="vis-tag public">{{
        $t('diary.publicVisible')
      }}</span>
      <span v-else></span>
      <span class="page-no">· {{ no }} ·</span>
      <span v-if="!page.blank && page.first" class="word-count">{{ page.e.content.length }} {{ $t('diary.words') }}</span>
      <span v-else></span>
    </div>
  </div>
</template>

<script setup>
import TouchBind from '@/components/TouchBind.vue'
import { computed, ref, watch, onMounted, nextTick } from 'vue'
import './diaryPaper.css'
import { Edit, Delete, Share } from '@element-plus/icons-vue'
import { PAGE_H, moodLabel, weatherLabel } from '@/utils/diary'
import { parseDoodle, doodleExtentY, renderStrokes, setupCanvas, clearCanvas } from '@/utils/doodle'
import { ChatDotRound } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'

const props = defineProps({
  page: { type: Object, required: true },
  no: { type: Number, default: 0 },
  side: { type: String, default: 'single' }, // left | right | single
  canEdit: { type: Boolean, default: false },
  canDelete: { type: Boolean, default: false },
  shareable: { type: Boolean, default: false }, // 是否显示「分享到聊天室」(日记本页 true,编辑预览 false)
})
defineEmits(['action'])

const userStore = useUserStore()
const loggedIn = computed(() => userStore.isLoggedIn)

const sideClass = computed(() => `sheet-${props.side}`)

const raw = computed(() => String(props.page.e?.createdAt || ''))
const dateStr = computed(() => raw.value.slice(0, 10))
const timeStr = computed(() => raw.value.slice(11, 16))

/* 涂鸦渲染:与正文同坐标(画布 top:0 + translateY 翻页偏移),由 sheet-body 裁剪窗口裁切 */
const strokes = computed(() => (props.page.blank || props.page.photos?.length ? [] : parseDoodle(props.page.e.doodle)))
const doodleH = computed(() => doodleExtentY(strokes.value))
const inkRef = ref(null)
const markRef = ref(null)
const canvasStyle = computed(() => ({
  height: doodleH.value + 'px',
  transform: `translateY(${-(props.page.p || 0) * PAGE_H}px)`,
}))

const renderDoodle = () => {
  nextTick(() => {
    const ink = inkRef.value
    const mark = markRef.value
    if (!ink || !mark || !strokes.value.length) return
    const cInk = setupCanvas(ink)
    const cMark = setupCanvas(mark)
    clearCanvas(cInk, ink)
    clearCanvas(cMark, mark)
    renderStrokes(cInk, cMark, strokes.value)
  })
}
onMounted(renderDoodle)
watch([strokes, () => props.page.p], renderDoodle)
</script>

<!-- 字体/行高/宽度必须与 utils/diary.js 的离屏测量样式一致,否则分页错位 -->
<style scoped>
.sheet {
  width: calc(28 * 16px + 24px * 2);
  flex-shrink: 0;
  overflow: hidden;
  position: relative;
  display: flex;
  flex-direction: column;
}
.sheet-left {
  border-radius: 14px 3px 3px 14px;
}
.sheet-right {
  border-radius: 3px 14px 14px 3px;
}
.sheet-single {
  border-radius: 14px;
}

/* 书脊阴影:左页右缘/右页左缘压暗 */
.sheet-left::after,
.sheet-right::before {
  content: '';
  position: absolute;
  top: 0;
  bottom: 0;
  width: 42px;
  pointer-events: none;
  z-index: 2;
}
.sheet-left::after {
  right: 0;
  background: linear-gradient(to left, rgba(58, 46, 34, 0.08), transparent);
}
.sheet-right::before {
  left: 0;
  background: linear-gradient(to right, rgba(58, 46, 34, 0.08), transparent);
}
html.dark .sheet-left::after {
  background: linear-gradient(to left, rgba(0, 0, 0, 0.2), transparent);
}
html.dark .sheet-right::before {
  background: linear-gradient(to right, rgba(0, 0, 0, 0.2), transparent);
}

.sheet-head {
  min-height: 56px;
  padding: 8px 24px 0;
  position: relative;
}
.head-row {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  min-height: 56px;
}
.head-left {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding-bottom: 3px;
}
.hl-line {
  font-size: 13px;
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
  border-bottom: 1px solid var(--ruling-color);
  line-height: 24px;
  min-width: 100px;
}
.head-right {
  display: flex;
  flex-direction: column;
  gap: 0;
  align-items: flex-start;
}
.mw-line {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  color: var(--color-text);
  line-height: 28px;
  height: 28px;
  border-bottom: 1px solid var(--ruling-color);
  min-width: 80px;
  padding: 0 2px 3px;
}
.mw-icon {
  font-size: 16px;
  line-height: 1;
}

.head-actions {
  position: absolute;
  top: 6px;
  right: 10px;
  display: flex;
  gap: 2px;
  opacity: 0;
  transition: opacity 0.2s;
}
.head-actions :deep(.el-button) {
  padding: 5px 6px;
}
.head-actions :deep(.el-button + .el-button) {
  margin-left: 4px;
}
.sheet:hover .head-actions {
  opacity: 1;
}

.sheet-body {
  position: relative;
  height: 504px;
  overflow: hidden;
}
.ruling-bg {
  position: absolute;
  top: 0;
  left: 24px;
  right: 24px;
  bottom: 0;
  background-image: repeating-linear-gradient(to bottom, transparent, transparent 27px, var(--ruling-color) 27px, var(--ruling-color) 28px);
  pointer-events: none;
  z-index: 0;
}
.diary-photo-grid {
  position: absolute;
  inset: 20px;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  grid-auto-rows: 220px;
  align-content: center;
  gap: 12px;
}
.diary-photo-grid img {
  width: 100%;
  height: 100%;
  border-radius: 8px;
  object-fit: cover;
}
.page-text {
  position: absolute;
  top: 0;
  left: 24px;
  right: 24px;
  font-family: 'Cascadia Mono', 'Consolas', 'Courier New', monospace;
  font-size: 16px;
  line-height: 28px;
  word-break: break-all;
  white-space: pre-wrap;
  color: var(--color-text);
  z-index: 1;
}

/* 涂鸦画布:荧光笔 multiply 叠文字(深色模式 screen),墨迹普通叠加;随正文一起被窗口裁剪 */
.doodle-canvas {
  position: absolute;
  top: 0;
  left: 0;
  width: 100%;
  pointer-events: none;
  z-index: 3;
}
.doodle-mark {
  z-index: 2;
  mix-blend-mode: multiply;
  opacity: 0.55;
}
html.dark .doodle-mark {
  mix-blend-mode: screen;
}

.sheet-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 6px 16px 8px;
  border-top: 1px solid var(--ruling-color);
  min-height: 30px;
}
.page-no {
  font-size: 12px;
  color: var(--color-text-secondary);
  opacity: 0.6;
  font-variant-numeric: tabular-nums;
}
.word-count {
  font-size: 11px;
  color: var(--color-text-secondary);
  opacity: 0.5;
}
.vis-tag {
  padding: 1px 8px;
  border-radius: 8px;
  font-size: 11px;
  line-height: 1.5;
  border: 1px solid transparent;
}
.vis-tag.private {
  background: rgba(58, 46, 34, 0.06);
  border-color: rgba(58, 46, 34, 0.1);
  color: var(--color-text-secondary);
}
.vis-tag.public {
  background: rgba(107, 155, 107, 0.1);
  border-color: rgba(107, 155, 107, 0.15);
  color: #6b9b6b;
}
html.dark .vis-tag.private {
  background: rgba(255, 255, 255, 0.06);
  color: rgba(232, 220, 200, 0.5);
}
html.dark .vis-tag.public {
  background: rgba(125, 186, 125, 0.12);
  color: #7dba7d;
}
</style>
