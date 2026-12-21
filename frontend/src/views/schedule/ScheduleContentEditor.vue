<!-- 日程内容输入:小输入框右上角展开按钮 → 全屏富文本编辑(加粗/斜体/下划线/删除线 + 勾选条目),
     完成后回到原输入框;存储仍是 Markdown 轻量文本,详情页与邮件等旧消费方都能直接读。 -->
<template>
  <div class="sce-compact">
    <el-input
      :model-value="modelValue"
      type="textarea"
      :rows="2"
      resize="none"
      :maxlength="maxlength"
      :placeholder="placeholder"
      @update:model-value="onCompactInput"
    />
    <el-tooltip :content="$t('schedule.editor.expand')" placement="top" :show-after="300">
      <el-button
        class="sce-expand"
        size="small"
        text
        :icon="FullScreen"
        :aria-label="$t('schedule.editor.expand')"
        @click="openFullscreen"
      />
    </el-tooltip>
  </div>

  <Teleport to="body">
    <div
      v-if="fullscreen"
      class="sce-fullscreen"
      role="dialog"
      aria-modal="true"
      :aria-label="$t('schedule.editor.title')"
      @keydown.esc.stop.prevent="closeFullscreen"
    >
      <header class="sce-head">
        <div class="sce-head-main">
          <span class="sce-title">{{ $t('schedule.editor.title') }}</span>
          <span class="sce-sub">{{ $t('schedule.editor.hint') }}</span>
        </div>
        <el-button size="small" :icon="Close" @click="closeFullscreen">{{ $t('schedule.editor.exit') }}</el-button>
      </header>

      <div class="sce-toolbar" role="toolbar" :aria-label="$t('schedule.editor.toolbar')">
        <button
          type="button"
          class="sce-tool"
          :class="{ active: activeFormats.bold }"
          :title="$t('schedule.editor.bold')"
          :aria-label="$t('schedule.editor.bold')"
          @mousedown.prevent
          @click="applyFormat('bold')"
        >
          <b>B</b>
        </button>
        <button
          type="button"
          class="sce-tool"
          :class="{ active: activeFormats.italic }"
          :title="$t('schedule.editor.italic')"
          :aria-label="$t('schedule.editor.italic')"
          @mousedown.prevent
          @click="applyFormat('italic')"
        >
          <i>I</i>
        </button>
        <button
          type="button"
          class="sce-tool"
          :class="{ active: activeFormats.underline }"
          :title="$t('schedule.editor.underline')"
          :aria-label="$t('schedule.editor.underline')"
          @mousedown.prevent
          @click="applyFormat('underline')"
        >
          <u>U</u>
        </button>
        <button
          type="button"
          class="sce-tool"
          :class="{ active: activeFormats.strike }"
          :title="$t('schedule.editor.strike')"
          :aria-label="$t('schedule.editor.strike')"
          @mousedown.prevent
          @click="applyFormat('strikeThrough')"
        >
          <s>S</s>
        </button>
        <span class="sce-tool-sep" aria-hidden="true"></span>
        <button
          type="button"
          class="sce-tool sce-tool-task"
          :class="{ active: activeLineTask }"
          :title="$t('schedule.editor.toggleTask')"
          :aria-label="$t('schedule.editor.toggleTask')"
          @mousedown.prevent
          @click="toggleTaskLine"
        >
          <el-icon><Check /></el-icon>
          <span>{{ $t('schedule.editor.toggleTask') }}</span>
        </button>
        <span class="sce-count" :class="{ over: overLimit }">{{ charCount }}/{{ maxlength }}</span>
      </div>

      <div class="sce-body" @click.self="focusSurface">
        <div
          ref="surface"
          class="sce-surface"
          contenteditable="true"
          role="textbox"
          aria-multiline="true"
          spellcheck="false"
          :data-placeholder="$t('schedule.editor.placeholder')"
          @input="onInput"
          @keydown="onKeydown"
          @paste="onPaste"
          @mousedown="onSurfaceMousedown"
        ></div>
      </div>

      <footer class="sce-foot">
        <span class="sce-foot-hint">{{ $t('schedule.editor.footHint') }}</span>
        <el-button type="primary" size="small" @click="closeFullscreen">{{ $t('schedule.editor.done') }}</el-button>
      </footer>
    </div>
  </Teleport>
</template>

<script setup>
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { Check, Close, FullScreen } from '@element-plus/icons-vue'
import { renderInlineMarkdown } from '@/utils/markdown'
import { isBlankScheduleContent, parseScheduleContent, scheduleContentLength, serializeScheduleContent } from '@/utils/scheduleContent'

const props = defineProps({
  modelValue: { type: String, default: '' },
  placeholder: { type: String, default: '' },
  maxlength: { type: Number, default: 500 },
})
const emit = defineEmits(['update:modelValue', 'fullscreen-change'])
const { t } = useI18n()

const fullscreen = ref(false)
const surface = ref(null)
const charCount = ref(0)
const overLimit = ref(false)
const activeLineTask = ref(false)
const activeFormats = ref({ bold: false, italic: false, underline: false, strike: false })

const syncCount = (value) => {
  charCount.value = scheduleContentLength(value)
  overLimit.value = charCount.value > props.maxlength
}

watch(
  () => props.modelValue,
  (value) => {
    if (!fullscreen.value) syncCount(value)
  },
  { immediate: true },
)

const onCompactInput = (value) => {
  syncCount(value)
  emit('update:modelValue', value)
}

// ---- 内容 ↔ 可编辑行 ----
// 把已消毒的行内 HTML 解析成 DOM 节点替换进容器,避免直接写 innerHTML
const replaceWithHtml = (el, html) => {
  el.replaceChildren()
  if (html) {
    const doc = new DOMParser().parseFromString(`<body>${html}</body>`, 'text/html')
    Array.from(doc.body.childNodes).forEach((node) => el.appendChild(document.importNode(node, true)))
  }
  if (!el.childNodes.length) el.appendChild(document.createElement('br'))
}

const makeLine = (line) => {
  const wrap = document.createElement('div')
  wrap.className = 'sce-line'
  wrap.dataset.check = line.type === 'task' ? (line.checked ? 'done' : 'todo') : 'none'
  const box = document.createElement('span')
  box.className = 'sce-box'
  box.contentEditable = 'false'
  box.setAttribute('role', 'checkbox')
  box.setAttribute('aria-checked', line.type === 'task' && line.checked ? 'true' : 'false')
  const text = document.createElement('span')
  text.className = 'sce-text'
  replaceWithHtml(text, line.text ? renderInlineMarkdown(line.text) : '')
  wrap.append(box, text)
  return wrap
}

const setLineCheck = (line, check) => {
  line.dataset.check = check
  const box = line.querySelector('.sce-box')
  if (box) box.setAttribute('aria-checked', check === 'done' ? 'true' : 'false')
}

const wrapInline = (inner, open, close = open) => {
  if (!inner || !inner.trim()) return inner
  return `${open}${inner}${close}`
}

const inlineNodeToMarkdown = (node) => {
  if (node.nodeType === 3) {
    return (node.nodeValue || '').replace(/\u00a0/g, ' ').replace(/[\u200b\ufeff]/g, '')
  }
  if (node.nodeType !== 1) return ''
  const tag = node.tagName.toLowerCase()
  if (tag === 'br') return '\n'
  const inner = Array.from(node.childNodes).map(inlineNodeToMarkdown).join('')
  if (tag === 'b' || tag === 'strong') return wrapInline(inner, '**')
  if (tag === 'i' || tag === 'em') return wrapInline(inner, '*')
  if (tag === 'u' || tag === 'ins') return wrapInline(inner, '<u>', '</u>')
  if (tag === 's' || tag === 'strike' || tag === 'del') return wrapInline(inner, '~~')
  if (tag === 'span') {
    const style = (node.getAttribute('style') || '').toLowerCase()
    let out = inner
    if (/font-weight\s*:\s*(bold|[6-9]00)/.test(style)) out = wrapInline(out, '**')
    if (/font-style\s*:\s*italic/.test(style)) out = wrapInline(out, '*')
    if (/text-decoration[^;]*underline/.test(style)) out = wrapInline(out, '<u>', '</u>')
    if (/text-decoration[^;]*line-through/.test(style)) out = wrapInline(out, '~~')
    return out
  }
  return inner
}

const serializeSurface = () => {
  const root = surface.value
  if (!root) return ''
  const lines = Array.from(root.querySelectorAll(':scope > .sce-line')).map((lineEl) => {
    const textEl = lineEl.querySelector('.sce-text')
    const raw = textEl ? Array.from(textEl.childNodes).map(inlineNodeToMarkdown).join('') : ''
    const text = raw
      .replace(/\n+/g, ' ')
      .replace(/\u00a0/g, ' ')
      .replace(/[\u200b\ufeff]/g, '')
      .replace(/\s+$/, '')
    const check = lineEl.dataset.check || 'none'
    return { type: check === 'none' ? 'text' : 'task', checked: check === 'done', text }
  })
  return serializeScheduleContent(lines)
}

const emitContent = () => {
  const content = serializeSurface()
  syncCount(content)
  const root = surface.value
  if (root) root.dataset.empty = isBlankScheduleContent(content) ? 'true' : 'false'
  emit('update:modelValue', content)
  updateSelectionState()
}

const currentLineFromNode = (node) => {
  const el = node?.nodeType === 1 ? node : node?.parentElement
  const line = el?.closest?.('.sce-line')
  return line && surface.value?.contains(line) ? line : null
}

const currentLine = () => {
  const sel = window.getSelection()
  if (!sel || !sel.rangeCount) return null
  return currentLineFromNode(sel.getRangeAt(0).startContainer)
}

const placeCaret = (el, atStart = false) => {
  if (!el) return
  const sel = window.getSelection()
  const range = document.createRange()
  range.selectNodeContents(el)
  const hasContent = !!el.textContent && el.textContent.replace(/[\u200b\ufeff]/g, '').length > 0
  range.collapse(atStart || !hasContent)
  sel.removeAllRanges()
  sel.addRange(range)
}

const caretAtStart = (range, el) => {
  const probe = range.cloneRange()
  probe.selectNodeContents(el)
  probe.setEnd(range.startContainer, range.startOffset)
  return probe.toString().length === 0
}

const focusSurface = () => {
  surface.value?.focus()
}

const onSurfaceMousedown = (e) => {
  const box = e.target.closest?.('.sce-box')
  if (!box) return
  const line = box.closest('.sce-line')
  if (!line || line.dataset.check === 'none') return
  e.preventDefault()
  setLineCheck(line, line.dataset.check === 'done' ? 'todo' : 'done')
  emitContent()
  updateSelectionState()
}

const onInput = () => {
  emitContent()
}

const insertNewLine = () => {
  const sel = window.getSelection()
  if (!sel || !sel.rangeCount) return
  const range = sel.getRangeAt(0)
  const line = currentLineFromNode(range.startContainer)
  if (!line) return
  if (!range.collapsed) range.deleteContents()
  const textEl = line.querySelector('.sce-text')
  let tailHtml = ''
  if (textEl && (textEl === range.startContainer || textEl.contains(range.startContainer))) {
    if (textEl.childNodes.length === 1 && textEl.firstChild.nodeName === 'BR') textEl.replaceChildren()
    const after = range.cloneRange()
    after.selectNodeContents(textEl)
    try {
      after.setStart(range.endContainer, range.endOffset)
    } catch {
      return
    }
    const holder = document.createElement('div')
    holder.appendChild(after.extractContents())
    tailHtml = holder.innerHTML.trim()
    if (/^(<br\s*\/?>|&nbsp;)$/i.test(tailHtml)) tailHtml = ''
  }
  if (textEl && !textEl.innerHTML.trim()) replaceWithHtml(textEl, '')
  const nextLine = makeLine({ type: 'text', checked: false, text: '' })
  const nextText = nextLine.querySelector('.sce-text')
  if (tailHtml) replaceWithHtml(nextText, tailHtml)
  line.after(nextLine)
  placeCaret(nextText, true)
  emitContent()
}

const handleBackspace = (e) => {
  const sel = window.getSelection()
  if (!sel || !sel.rangeCount || !sel.isCollapsed) return
  const range = sel.getRangeAt(0)
  const line = currentLineFromNode(range.startContainer)
  if (!line) return
  const textEl = line.querySelector('.sce-text')
  if (!textEl || !textEl.contains(range.startContainer)) return
  if (!caretAtStart(range, textEl)) return
  // 勾选行在行首退格先去掉条目属性
  if (line.dataset.check !== 'none') {
    e.preventDefault()
    setLineCheck(line, 'none')
    emitContent()
    return
  }
  const prev = line.previousElementSibling
  if (!prev || !prev.classList.contains('sce-line')) return
  e.preventDefault()
  const prevText = prev.querySelector('.sce-text')
  const textOnly = (textEl.textContent || '').replace(/[\u200b\ufeff\u00a0 ]/g, '')
  if (!textOnly) {
    line.remove()
  } else {
    if (prevText.childNodes.length === 1 && prevText.firstChild.nodeName === 'BR') prevText.replaceChildren()
    while (textEl.firstChild) prevText.appendChild(textEl.firstChild)
    line.remove()
  }
  if (!prevText.innerHTML.trim()) replaceWithHtml(prevText, '')
  placeCaret(prevText, false)
  emitContent()
}

const onKeydown = (e) => {
  if (e.isComposing) return
  const mod = e.ctrlKey || e.metaKey
  if (e.key === 'Enter') {
    e.preventDefault()
    insertNewLine()
    return
  }
  if (e.key === 'Backspace') {
    handleBackspace(e)
    return
  }
  if (mod && !e.shiftKey && !e.altKey) {
    const key = e.key.toLowerCase()
    if (key === 'b' || key === 'i' || key === 'u') {
      e.preventDefault()
      applyFormat(key === 'b' ? 'bold' : key === 'i' ? 'italic' : 'underline')
    }
  }
}

const onPaste = (e) => {
  const text = (e.clipboardData?.getData('text/plain') || '').replace(/\r\n?/g, '\n')
  if (!text) return
  e.preventDefault()
  const incoming = parseScheduleContent(text)
  if (!incoming.length) return
  const line = currentLine()
  document.execCommand('insertText', false, incoming[0].text || '')
  if (incoming[0].type === 'task' && line) setLineCheck(line, incoming[0].checked ? 'done' : 'todo')
  if (incoming.length > 1) {
    let anchor = line || surface.value?.querySelector('.sce-line:last-child')
    for (let i = 1; i < incoming.length; i++) {
      const nextLine = makeLine(incoming[i])
      anchor?.after(nextLine)
      if (anchor) anchor = nextLine
    }
    const lastText = anchor?.querySelector('.sce-text')
    if (lastText) placeCaret(lastText, false)
  }
  emitContent()
}

// ---- 工具栏 ----
const applyFormat = (cmd) => {
  if (!fullscreen.value || !surface.value) return
  surface.value.focus()
  try {
    document.execCommand('styleWithCSS', false, false)
    document.execCommand(cmd, false, null)
  } catch {
    /* 浏览器不支持时静默忽略 */
  }
  emitContent()
}

const toggleTaskLine = () => {
  const line = currentLine()
  if (!line) return
  const current = line.dataset.check || 'none'
  setLineCheck(line, current === 'none' ? 'todo' : 'none')
  emitContent()
  surface.value?.focus()
}

const updateSelectionState = () => {
  if (!fullscreen.value || !surface.value) return
  const sel = window.getSelection()
  if (!sel || !sel.rangeCount || !surface.value.contains(sel.anchorNode)) return
  const line = currentLineFromNode(sel.anchorNode)
  activeLineTask.value = !!line && line.dataset.check !== 'none'
  try {
    activeFormats.value = {
      bold: document.queryCommandState('bold'),
      italic: document.queryCommandState('italic'),
      underline: document.queryCommandState('underline'),
      strike: document.queryCommandState('strikeThrough'),
    }
  } catch {
    /* 非浏览器环境无 queryCommandState */
  }
}

const onSelectionChange = () => updateSelectionState()

// ---- 全屏开关 ----
const openFullscreen = async () => {
  if (fullscreen.value) return
  fullscreen.value = true
  emit('fullscreen-change', true)
  await nextTick()
  const root = surface.value
  if (!root) return
  const parsed = parseScheduleContent(props.modelValue)
  const lines = parsed.length ? parsed : [{ type: 'text', checked: false, text: '' }]
  root.innerHTML = ''
  lines.forEach((line) => root.appendChild(makeLine(line)))
  root.dataset.empty = isBlankScheduleContent(props.modelValue) ? 'true' : 'false'
  syncCount(props.modelValue)
  root.focus()
  const lastText = root.querySelector('.sce-line:last-child .sce-text')
  placeCaret(lastText, false)
  document.addEventListener('selectionchange', onSelectionChange)
  updateSelectionState()
}

const teardownFullscreen = () => {
  document.removeEventListener('selectionchange', onSelectionChange)
  fullscreen.value = false
  activeLineTask.value = false
  activeFormats.value = { bold: false, italic: false, underline: false, strike: false }
  emit('fullscreen-change', false)
}

const closeFullscreen = () => {
  if (!fullscreen.value) return
  const content = serializeSurface()
  if (scheduleContentLength(content) > props.maxlength) {
    ElMessage.warning(t('schedule.dialog.contentTooLong', { max: props.maxlength }))
    return
  }
  emit('update:modelValue', content)
  teardownFullscreen()
}

// 父弹窗被关闭时强制收起全屏,不再校验字数(丢弃的编辑回写保持与可见一致)
const leaveFullscreen = () => {
  if (!fullscreen.value) return
  emit('update:modelValue', serializeSurface())
  teardownFullscreen()
}

onBeforeUnmount(() => {
  document.removeEventListener('selectionchange', onSelectionChange)
})

defineExpose({ leaveFullscreen, openFullscreen, closeFullscreen })
</script>

<style scoped>
.sce-compact {
  position: relative;
  width: 100%;
}
.sce-compact :deep(.el-textarea__inner) {
  padding-right: 34px;
}
.sce-expand {
  position: absolute;
  top: 3px;
  right: 4px;
  width: 26px;
  height: 26px;
  padding: 0;
  color: var(--color-text-secondary);
}
.sce-expand:hover {
  color: var(--color-text);
}
.sce-fullscreen {
  position: fixed;
  inset: 0;
  z-index: calc(var(--z-overlay) + 1);
  display: flex;
  flex-direction: column;
  background: var(--color-bg);
  color: var(--color-text);
  padding-top: var(--safe-area-inset-top);
  padding-bottom: env(safe-area-inset-bottom, 0px);
}
.sce-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px clamp(14px, 3vw, 28px);
  background: var(--color-card);
  border-bottom: 1px solid var(--color-border);
  flex-shrink: 0;
}
.sce-head-main {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.sce-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text);
}
.sce-sub {
  font-size: 12px;
  color: var(--color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sce-toolbar {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  padding: 8px clamp(14px, 3vw, 28px);
  background: var(--color-card);
  border-bottom: 1px solid var(--color-border);
  flex-shrink: 0;
}
.sce-tool {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  min-width: 32px;
  height: 30px;
  padding: 0 9px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-surface);
  color: var(--color-text);
  font-size: 13px;
  line-height: 1;
  cursor: pointer;
  transition:
    background var(--dur-fast, 0.16s),
    border-color var(--dur-fast, 0.16s);
}
.sce-tool:hover {
  border-color: var(--color-text-secondary);
}
.sce-tool.active {
  background: var(--leaf-wash);
  border-color: var(--leaf-accent);
  color: var(--leaf-ink);
}
.sce-tool-task {
  padding: 0 10px;
}
.sce-tool-sep {
  width: 1px;
  height: 20px;
  background: var(--color-border);
  margin: 0 2px;
}
.sce-count {
  margin-left: auto;
  font-size: 12px;
  color: var(--color-text-tertiary, var(--color-text-secondary));
  font-variant-numeric: tabular-nums;
}
.sce-count.over {
  color: var(--color-danger);
  font-weight: 600;
}
.sce-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: clamp(16px, 3vw, 28px) clamp(14px, 3vw, 28px);
  cursor: text;
}
.sce-surface {
  position: relative;
  max-width: 820px;
  min-height: 100%;
  margin: 0 auto;
  padding: 20px clamp(16px, 3vw, 28px);
  border-radius: 12px;
  background: var(--color-card);
  border: 1px solid var(--color-border);
  box-shadow: var(--shadow);
  font-size: 16px;
  line-height: 1.75;
  outline: none;
  word-break: break-word;
}
.sce-surface[data-empty='true']::before {
  content: attr(data-placeholder);
  position: absolute;
  top: 20px;
  left: clamp(16px, 3vw, 28px);
  color: var(--color-text-tertiary, var(--color-text-secondary));
  pointer-events: none;
}
/* 行节点由 JS 动态生成,不含 scoped 的 data-v 属性,选择器需经 :deep() 穿透 */
.sce-surface :deep(.sce-line) {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  min-height: 1.75em;
}
.sce-surface :deep(.sce-line[data-check='none'] .sce-box) {
  display: none;
}
.sce-surface :deep(.sce-box) {
  flex-shrink: 0;
  width: 18px;
  height: 18px;
  margin-top: calc((1.75em - 18px) / 2);
  border-radius: 5px;
  border: 1.5px solid var(--color-text-secondary);
  background: transparent;
  cursor: pointer;
  position: relative;
  transition:
    background var(--dur-fast, 0.16s),
    border-color var(--dur-fast, 0.16s);
}
.sce-surface :deep(.sce-line[data-check='done'] .sce-box) {
  background: var(--color-primary);
  border-color: var(--color-primary);
}
.sce-surface :deep(.sce-line[data-check='done'] .sce-box::after) {
  content: '';
  position: absolute;
  left: 5px;
  top: 1px;
  width: 5px;
  height: 10px;
  border-right: 2px solid var(--color-card);
  border-bottom: 2px solid var(--color-card);
  transform: rotate(42deg);
}
.sce-surface :deep(.sce-text) {
  flex: 1;
  min-width: 0;
  white-space: pre-wrap;
  outline: none;
}
.sce-surface :deep(.sce-line[data-check='done'] .sce-text) {
  color: var(--color-text-secondary);
  text-decoration: line-through;
}
.sce-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px clamp(14px, 3vw, 28px);
  background: var(--color-card);
  border-top: 1px solid var(--color-border);
  flex-shrink: 0;
}
.sce-foot-hint {
  font-size: 12px;
  color: var(--color-text-secondary);
  min-width: 0;
}
@media (max-width: 600px) {
  .sce-sub {
    display: none;
  }
  .sce-surface {
    font-size: 17px;
    padding: 16px 14px;
    min-height: 100%;
  }
  .sce-surface[data-empty='true']::before {
    top: 16px;
    left: 14px;
  }
  .sce-foot-hint {
    display: none;
  }
  .sce-foot {
    justify-content: flex-end;
  }
}
</style>
