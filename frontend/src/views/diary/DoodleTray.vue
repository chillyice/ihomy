<!-- 日记涂鸦笔盘：宽屏放在纸旁，窄屏在纸张上方收放。 -->
<template>
  <section class="doodle-area" :class="{ compact }" :aria-label="$t('diary.doodleTitle')">
    <!-- 仅箭头把手可收起/展开:整行标题不做开关,防止手写笔书写时手掌误触抽屉弹跳 -->
    <div class="tray-title">
      <span v-if="brush" class="ink-sample" :style="{ backgroundColor: brushColor }" aria-hidden="true"></span>
      <span class="tray-name">{{ compact && collapsed && brush ? activeBrushLabel : $t('diary.doodleTitle') }}</span>
      <button
        v-if="compact"
        type="button"
        class="tray-toggle"
        :class="{ up: collapsed }"
        :aria-expanded="!collapsed"
        :title="collapsed ? $t('common.expand') : $t('common.collapse')"
        @click="collapsed = !collapsed"
      >
        <svg
          viewBox="0 0 24 24"
          width="16"
          height="16"
          fill="none"
          stroke="currentColor"
          stroke-width="2"
          stroke-linecap="round"
          stroke-linejoin="round"
        >
          <path d="M6 15l6-6 6 6" />
        </svg>
      </button>
    </div>

    <div v-show="!collapsed || !compact" class="tray-body">
      <div class="pen-grid">
        <button
          v-for="b in BRUSHES"
          :key="b.id"
          type="button"
          class="pen-item"
          :class="{ active: brush === b.id }"
          :aria-pressed="brush === b.id"
          :title="$t(b.labelKey)"
          @click="pickBrush(b)"
        >
          <span class="pen-svg">
            <!-- 签字笔 -->
            <svg v-if="b.id === 'gel'" viewBox="0 0 26 52">
              <rect x="9" y="3" width="8" height="25" rx="2.5" fill="none" stroke="currentColor" stroke-width="1.5" />
              <path d="M10.5 8 h5" stroke="currentColor" stroke-width="1.2" />
              <path d="M9 28 L17 28 L14.2 39 L11.8 39 Z" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linejoin="round" />
              <path d="M11.8 39 L14.2 39 L13 48 Z" :fill="brushColor" />
            </svg>
            <!-- 铅笔 -->
            <svg v-else-if="b.id === 'pencil'" viewBox="0 0 26 52">
              <rect x="9.5" y="3" width="7" height="24" fill="none" stroke="currentColor" stroke-width="1.5" />
              <path d="M11.5 9 h3 M11.5 13 h3" stroke="currentColor" stroke-width="1" opacity="0.5" />
              <path d="M9.5 27 L16.5 27 L13 41 Z" fill="#E8CE9E" stroke="currentColor" stroke-width="1.5" stroke-linejoin="round" />
              <path d="M11.9 36.5 L14.1 36.5 L13 41 Z" :fill="brushColor" />
            </svg>
            <!-- 蜡笔 -->
            <svg v-else-if="b.id === 'crayon'" viewBox="0 0 26 52">
              <path
                d="M8 6 h10 v22 q0 3 -2 4 l-2 9 h-2 l-2 -9 q-2 -1 -2 -4 Z"
                :fill="brushColor"
                fill-opacity="0.75"
                stroke="currentColor"
                stroke-width="1.5"
                stroke-linejoin="round"
              />
              <path d="M8 14 h10 M8 18 h10" stroke="currentColor" stroke-width="1" opacity="0.45" />
            </svg>
            <!-- 荧光笔 -->
            <svg v-else-if="b.id === 'marker'" viewBox="0 0 26 52">
              <rect x="9" y="3" width="8" height="20" rx="2" fill="none" stroke="currentColor" stroke-width="1.5" />
              <path d="M9 9 h8" stroke="currentColor" stroke-width="1.2" />
              <path
                d="M8.5 23 L17.5 23 L15.5 41 L10.5 39 Z"
                :fill="brushColor"
                fill-opacity="0.7"
                stroke="currentColor"
                stroke-width="1.5"
                stroke-linejoin="round"
              />
            </svg>
            <!-- 画笔 -->
            <svg v-else-if="b.id === 'brush'" viewBox="0 0 26 52">
              <rect x="11.5" y="3" width="3" height="19" rx="1.5" fill="none" stroke="currentColor" stroke-width="1.5" />
              <rect x="10.5" y="22" width="5" height="5" fill="none" stroke="currentColor" stroke-width="1.3" />
              <path
                d="M10.5 27 Q13.5 34 11 44 Q13 50 15.5 44 Q14.5 34 15.5 27 Z"
                :fill="brushColor"
                fill-opacity="0.85"
                stroke="currentColor"
                stroke-width="1.3"
                stroke-linejoin="round"
              />
            </svg>
            <!-- 像素橡皮 -->
            <svg v-else-if="b.id === 'eraserP'" viewBox="0 0 26 52">
              <rect x="7" y="12" width="12" height="22" rx="3" fill="none" stroke="currentColor" stroke-width="1.5" />
              <path d="M7 19 h12" stroke="currentColor" stroke-width="1" opacity="0.45" />
              <g :fill="brushColor">
                <rect x="9" y="41" width="3" height="3" />
                <rect x="14" y="41" width="3" height="3" />
                <rect x="11.5" y="45" width="3" height="3" />
              </g>
            </svg>
            <!-- 对象橡皮 -->
            <svg v-else viewBox="0 0 26 52">
              <rect x="7" y="12" width="12" height="22" rx="3" fill="none" stroke="currentColor" stroke-width="1.5" />
              <path d="M7 19 h12" stroke="currentColor" stroke-width="1" opacity="0.45" />
              <path
                d="M7 45 q3.5 -5 6.5 0 t6.5 0"
                fill="none"
                stroke="currentColor"
                stroke-width="1.6"
                stroke-linecap="round"
                opacity="0.55"
              />
              <path d="M18.5 40.5 l5 5 M23.5 40.5 l-5 5" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" />
            </svg>
          </span>
          <span class="pen-name">{{ $t(b.labelKey) }}</span>
        </button>
      </div>

      <div class="tray-row">
        <span class="tray-label"
          >{{ $t('diary.thickness') }} <b>{{ size }}</b></span
        >
        <el-slider
          :aria-label="$t('diary.thickness')"
          :model-value="size"
          :min="1"
          :max="12"
          :step="1"
          size="small"
          @update:model-value="(v) => $emit('update:size', v)"
        />
      </div>

      <div class="tray-row">
        <span class="tray-label"
          >{{ $t('diary.alphaLabel') }} <b>{{ alpha }}%</b></span
        >
        <el-slider
          :aria-label="$t('diary.alphaLabel')"
          :model-value="alpha"
          :min="10"
          :max="100"
          :step="5"
          size="small"
          @update:model-value="(v) => $emit('update:alpha', v)"
        />
      </div>

      <div class="tray-row palette-row">
        <div class="palette-heading">
          <span class="tray-label">{{ $t('diary.colorLabel') }}</span>
          <label
            class="swatch custom"
            :class="{ active: !INK_COLORS.some((c) => c.toLowerCase() === brushColor.toLowerCase()) }"
            :title="$t('diary.customColor')"
          >
            <input
              type="color"
              :aria-label="$t('diary.customColor')"
              :value="safeColor"
              @input="(e) => $emit('update:brushColor', e.target.value)"
            />
          </label>
        </div>
        <div class="palette">
          <button
            v-for="c in INK_COLORS"
            :key="c"
            type="button"
            class="swatch"
            :class="{ active: brushColor.toLowerCase() === c.toLowerCase() }"
            :aria-label="`${$t('diary.colorLabel')} ${c}`"
            :aria-pressed="brushColor.toLowerCase() === c.toLowerCase()"
            :style="{ background: c }"
            @click="$emit('update:brushColor', c)"
          />
        </div>
      </div>

      <div class="tray-actions">
        <button type="button" class="ghost-btn small" :disabled="!canUndo" @click="$emit('undo')">
          <svg
            viewBox="0 0 24 24"
            width="13"
            height="13"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
            stroke-linejoin="round"
          >
            <path d="M9 14L4 9l5-5" />
            <path d="M4 9h10a6 6 0 0 1 0 12h-3" />
          </svg>
          {{ $t('diary.undo') }}
        </button>
        <button type="button" class="ghost-btn small" :disabled="!canRedo" @click="$emit('redo')">
          <svg
            viewBox="0 0 24 24"
            width="13"
            height="13"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
            stroke-linejoin="round"
          >
            <path d="M15 14l5-5-5-5" />
            <path d="M20 9H10a6 6 0 0 0 0 12h3" />
          </svg>
          {{ $t('diary.redo') }}
        </button>
      </div>

      <div class="desktop-hint tray-hint">{{ $t('diary.trayHint') }}</div>
    </div>
  </section>
</template>

<script setup>
import { ref, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { BRUSHES, INK_COLORS } from '@/utils/doodle'

const { t } = useI18n()
const collapsed = ref(true)

const props = defineProps({
  compact: Boolean,
  brush: { type: String, default: null },
  size: { type: Number, default: 4 },
  alpha: { type: Number, default: 100 },
  brushColor: { type: String, default: '#3A2E22' },
  canUndo: { type: Boolean, default: false },
  canRedo: { type: Boolean, default: false },
})
const emit = defineEmits(['update:brush', 'update:size', 'update:alpha', 'update:brushColor', 'undo', 'redo'])

// 选笔后移动端自动收起抽屉:笔盘不再遮挡纸面,手掌也碰不到笔盘控件;换笔点箭头重新展开
const pickBrush = (b) => {
  emit('update:brush', props.brush === b.id ? null : b.id)
  if (props.compact) collapsed.value = true
}

const activeBrushLabel = computed(() => t(BRUSHES.find((b) => b.id === props.brush)?.labelKey || 'diary.doodleTitle'))

const safeColor = computed(() => (/^#[0-9a-fA-F]{6}$/.test(props.brushColor) ? props.brushColor : '#3A2E22'))
</script>

<style scoped>
.doodle-area {
  background-color: rgb(var(--color-card-rgb));
  border-radius: 14px;
  width: 272px;
  box-sizing: border-box;
  padding: 14px 16px;
  border: 1px solid var(--color-border);
  box-shadow: var(--shadow);
  flex-shrink: 0;
  position: sticky;
  top: 16px;
  align-self: flex-start;
  display: flex;
  flex-direction: column;
  max-height: calc(100dvh - 100px);
  z-index: var(--z-sticky);
}
.tray-body {
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 6px;
}

.tray-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text);
  padding-bottom: 8px;
  border-bottom: 1px solid var(--color-border);
}
.ink-sample {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  box-shadow: 0 0 0 1px var(--color-text-secondary);
}

/* 移动端标题栏 + 箭头把手(唯一开关,触控目标 ≥40px) */
.compact .tray-title {
  padding: 0;
  border: 0;
  -webkit-tap-highlight-color: transparent;
  user-select: none;
}
.compact .tray-name {
  flex: 1;
}
.tray-toggle {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 44px;
  height: 44px;
  padding: 0;
  border: none;
  background: transparent;
  color: var(--color-text-secondary);
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
  transition:
    transform 0.25s ease,
    background 0.15s;
  border-radius: 8px;
}
.tray-toggle:active {
  background: rgba(var(--color-brand-rgb), 0.12);
}
.tray-toggle.up {
  transform: rotate(180deg);
}

.pen-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 4px 2px;
}

.pen-item {
  border: none;
  background: transparent;
  cursor: pointer;
  padding: 4px 0 6px;
  border-radius: 10px;
  color: var(--color-text-secondary);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  transition: background 0.2s;
}
.pen-item:hover {
  background: rgba(var(--color-brand-rgb), 0.08);
}
html.dark .pen-item:hover {
  background: rgba(var(--color-brand-rgb), 0.08);
}

.pen-svg {
  display: block;
  width: 26px;
  height: 52px;
  transition: transform 0.22s ease;
}
.pen-item:hover .pen-svg {
  transform: translateY(-5px) rotate(-4deg);
}
.pen-item.active {
  color: var(--color-text);
  background: rgba(var(--color-brand-rgb), 0.1);
  box-shadow: inset 0 0 0 1px var(--color-brand);
}
html.dark .pen-item.active {
  background: rgba(var(--color-brand-rgb), 0.12);
  color: #e8dcc8;
}
.pen-item.active .pen-svg {
  transform: translateY(-5px) rotate(-4deg);
  filter: drop-shadow(0 4px 6px rgba(58, 46, 34, 0.25));
}

.pen-name {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.pen-item.active .pen-name {
  color: var(--color-brand);
  opacity: 1;
  font-weight: 600;
}
html.dark .pen-item.active .pen-name {
  color: var(--color-brand);
}

.tray-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 12px;
}
.tray-label {
  font-size: 12px;
  color: var(--color-text-secondary);
  flex-shrink: 0;
  min-width: 3.2em;
}
.tray-row .el-slider {
  flex: 1;
  margin-inline: 8px;
  width: auto;
}
.tray-label b {
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
}
.palette-row {
  align-items: flex-start;
  flex-direction: column;
}
.palette-heading {
  display: flex;
  width: 100%;
  justify-content: space-between;
  align-items: center;
}
.doodle-area :is(button:focus-visible, .custom:focus-within) {
  outline: 2px solid var(--color-brand);
  outline-offset: 2px;
}

.palette {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 6px;
  flex: 1;
  justify-items: center;
  width: 100%;
}
.swatch {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  border: 2px solid rgba(255, 255, 255, 0.8);
  cursor: pointer;
  padding: 0;
  position: relative;
  box-shadow: 0 1px 3px rgba(58, 46, 34, 0.2);
  transition:
    transform 0.15s ease,
    box-shadow 0.15s ease;
}
.swatch:hover {
  transform: scale(1.18);
}
.swatch.active {
  box-shadow:
    0 0 0 2px var(--color-brand),
    0 1px 4px rgba(58, 46, 34, 0.3);
  transform: scale(1.12);
}
html.dark .swatch {
  border-color: rgba(255, 255, 255, 0.25);
}
.swatch.custom {
  border: none;
  background: conic-gradient(#e3b23c, #5b8c5a, #4a7fb5, #7b5ea7, #c96a8b, #d97b29, #e3b23c);
}
.swatch.custom::after {
  content: '+';
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
  color: #fff;
  text-shadow: 0 0 3px rgba(0, 0, 0, 0.6);
  pointer-events: none;
}
.swatch.custom input {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  opacity: 0;
  cursor: pointer;
}

.tray-actions {
  display: flex;
  gap: 8px;
  margin-top: 14px;
}
.tray-actions .ghost-btn {
  flex: 1;
  justify-content: center;
}

.tray-hint {
  font-size: 11px;
  color: var(--color-text-secondary);
  line-height: 1.6;
  margin-top: 12px;
}

.doodle-area.compact {
  align-self: center;
  width: min(100%, 496px);
  top: calc(var(--mobile-header-space, 0px) + 4px);
  max-height: 48vh;
  max-height: 48dvh;
  padding: 0 12px;
  /* 标题栏固定抽屉顶部,工具内容在 body 内部滚动(收起把手始终可见) */
  .tray-body {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 8px 20px;
    flex: 1;
    min-height: 0;
    overflow-y: auto;
    overflow-x: clip;
    border-top: 1px solid var(--color-border);
    padding: 8px 4px;
    overscroll-behavior: contain;
  }
  .pen-grid,
  .palette-row,
  .tray-actions,
  .tray-hint {
    grid-column: 1 / -1;
  }
  .pen-grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 4px;
  }
  .pen-item {
    flex-direction: row;
    justify-content: center;
    min-height: 44px;
    padding: 2px;
  }
  .pen-name {
    overflow-wrap: anywhere;
  }
  .pen-svg {
    flex: none;
    width: 15px;
    height: 30px;
  }
  .tray-row,
  .tray-actions,
  .tray-hint {
    margin-top: 0;
  }
  .tray-row:not(.palette-row) {
    flex-direction: column;
    align-items: stretch;
    gap: 0;
    padding-inline: 18px;
  }
  .tray-row .el-slider {
    flex: none;
    margin-inline: 0;
  }
}
</style>
