<template>
  <section ref="panel" class="plan-inspect" :class="{ expanded, autoSize, compact }" :aria-label="$t('windowTools.inspect')">
    <header>
      <div>
        <small>{{ title }}</small
        ><strong :class="{ wrap: showName }" :title="name" v-a11y-click @click="showName = !showName" :aria-expanded="showName">{{
          name
        }}</strong>
      </div>
      <button
        class="expander"
        :aria-label="$t(expanded ? 'windowTools.closeMore' : 'windowTools.openMore')"
        @click="toggleHeight"
        :aria-expanded="expanded"
      >
        <svg viewBox="0 0 24 24"><path d="M5 15l7-7 7 7" /></svg>
      </button>
      <button :aria-label="$t('common.close')" @click="$emit('close')">
        <svg viewBox="0 0 24 24"><path d="m6 6 12 12M6 18 18 6" /></svg>
      </button>
    </header>
    <div class="inspector-scroll" @focusin="ensureInput"><slot /></div>
  </section>
</template>
<script setup>
import { ref, onMounted, onBeforeUnmount, nextTick } from 'vue'
defineProps({ name: String, title: String })
defineEmits(['close'])
const panel = ref(null)
const compact = ref(false)
const expanded = ref(false)
const autoSize = ref(false)
function toggleHeight() {
  expanded.value = !expanded.value
  autoSize.value = false
}
const showName = ref(false)
let page
function revealField() {
  const focused = document.activeElement
  const scroller = panel.value?.querySelector('.inspector-scroll')
  if (!scroller?.contains(focused) || !focused.matches('input,textarea')) return
  const bounds = scroller.getBoundingClientRect()
  const field = focused.getBoundingClientRect()
  const action = focused.form?.querySelector('button[type="submit"]')?.getBoundingClientRect()
  const bottom = action && action.bottom - field.top < bounds.height - 12 ? action.bottom : field.bottom
  if (field.top < bounds.top + 5) scroller.scrollTop += field.top - bounds.top - 5
  else if (bottom > bounds.bottom - 5) scroller.scrollTop += bottom - bounds.bottom + 5
}
function fitKeyboard() {
  const viewport = window.visualViewport
  // 部分 WebView 改变布局高度，另一些浏览器只缩小可见区。双指缩放时保留用户视图。
  const mobile = window.matchMedia('(pointer:coarse) and (max-width:899px)').matches
  const visible = mobile && viewport && viewport.scale === 1 ? viewport.height : window.innerHeight
  compact.value = mobile && window.innerWidth < 520 && visible < 460
  const inset = window.innerHeight - visible - (viewport?.offsetTop || 0)
  if (page && inset > 1) page.style.setProperty('--fp-ime-inset', inset + 'px')
  else page?.style.removeProperty('--fp-ime-inset')
  if (mobile) nextTick(revealField)
}
onMounted(() => {
  page = panel.value.closest('.fp-page')
  window.addEventListener('resize', fitKeyboard)
  window.visualViewport?.addEventListener('resize', fitKeyboard)
  window.visualViewport?.addEventListener('scroll', fitKeyboard)
  fitKeyboard()
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', fitKeyboard)
  window.visualViewport?.removeEventListener('resize', fitKeyboard)
  window.visualViewport?.removeEventListener('scroll', fitKeyboard)
  page?.style.removeProperty('--fp-ime-inset')
})
function ensureInput(e) {
  if (!e.target.matches('input:not([type=radio],[type=checkbox]),textarea')) return
  if (!expanded.value && window.matchMedia('(pointer:coarse) and (max-width:899px)').matches) {
    expanded.value = true
    autoSize.value = true
  }
  nextTick(revealField)
}
</script>
<style scoped>
.plan-inspect {
  flex: 0 0 272px;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--color-card);
  border-inline-start: 1px solid var(--color-border);
  font-size: 13px;
  color: var(--color-text);
  line-height: 1.55;
}
header {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 12px 10px 12px 16px;
  border-bottom: 1px solid var(--color-border);
}
header > div {
  min-width: 0;
  flex: 1;
}
header strong,
header small {
  display: block;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
header small {
  color: var(--color-text-secondary);
  font-size: 12px;
}
header strong {
  font-size: 17px;
  cursor: pointer;
}
header strong.wrap {
  white-space: normal;
  overflow-wrap: anywhere;
  max-height: 5em;
  overflow: auto;
}
header strong:focus-visible {
  outline: 2px solid var(--color-brand);
}
header button {
  display: grid;
  place-items: center;
  background: transparent;
  border: 0;
  border-radius: 8px;
  cursor: pointer;
  color: var(--color-text-secondary);
  width: 38px;
  height: 38px;
}
header button:hover {
  background: var(--color-card-2);
}
header svg {
  fill: none;
  stroke: currentColor;
  stroke-width: 1.8;
  width: 18px;
}
header .expander {
  display: none;
}
.inspector-scroll {
  overflow: auto;
  overscroll-behavior: contain;
  padding: 14px 16px 18px;
  min-height: 0;
  flex: 1;
  scrollbar-width: thin;
}
.inspector-scroll :deep(.prop-group) {
  display: flex;
  flex-direction: column;
  gap: 13px;
}
.inspector-scroll :deep(.prop-buttons) {
  display: flex;
  gap: 7px;
  flex-wrap: wrap;
}
.inspector-scroll :deep(.prop-buttons .el-button) {
  margin: 0;
  flex: 1;
  padding-inline: 8px;
}
.inspector-scroll :deep(.field-name) {
  display: block;
  font-weight: 600;
  margin-bottom: 6px;
}
.inspector-scroll :deep(.prop-row) {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}
.inspector-scroll :deep(.prop-row > span) {
  min-width: 0;
  overflow-wrap: anywhere;
}
.inspector-scroll :deep(.prop-row > b) {
  flex: none;
  font-variant-numeric: tabular-nums;
}
.inspector-scroll :deep(.prop-summary) {
  display: grid;
  gap: 7px;
  padding: 11px 12px;
  background: rgba(var(--color-brand-rgb), 0.07);
  border-radius: 11px;
  font-variant-numeric: tabular-nums;
}
.inspector-scroll :deep(.prop-note) {
  font-size: 12px;
  color: var(--color-text-secondary);
  margin: 0;
}
.inspector-scroll :deep(.prop-alert) {
  color: var(--color-danger);
  font-size: 13px;
  margin: 0;
}
.inspector-scroll :deep(.prop-divider) {
  border: 0;
  border-top: 1px solid var(--color-border);
  margin: 2px 0;
}
.inspector-scroll :deep(.el-input-number) {
  width: 100%;
}
.inspector-scroll :deep(.el-button + .el-button) {
  margin-left: 0;
}
.inspector-scroll :deep(.el-button) {
  height: auto;
  min-height: 36px;
  white-space: normal;
  line-height: 1.35;
}
@media (max-width: 899px) and (orientation: portrait), (max-width: 600px) and (min-height: 470px) {
  .plan-inspect {
    width: 100%;
    flex: 0 1 43%;
    border-inline-start: 0;
    border-top: 1px solid var(--color-border);
    border-radius: 14px 14px 0 0;
  }
  .plan-inspect.expanded {
    flex-basis: 76%;
  }
  .plan-inspect.expanded.autoSize {
    flex-basis: clamp(246px, 62%, 414px);
    max-height: calc(100% - 86px);
  }
  header {
    padding: 4px 8px 4px 14px;
  }
  header > div {
    display: flex;
    align-items: baseline;
    gap: 10px;
  }
  header strong {
    font-size: 16px;
  }
  header .expander {
    display: grid;
  }
  .expanded .expander svg {
    transform: rotate(180deg);
  }
  .inspector-scroll {
    padding: 10px 14px max(16px, env(safe-area-inset-bottom));
  }
  header button {
    width: 44px;
    height: 44px;
  }
  .plan-inspect .inspector-scroll :deep(.el-button) {
    min-height: 44px;
  }
  .inspector-scroll :deep(.el-input__wrapper) {
    min-height: 40px;
  }
  .inspector-scroll :deep(.el-radio-button__inner) {
    min-height: 36px;
    display: grid;
    place-items: center;
  }
  .inspector-scroll :deep(.prop-buttons .el-button) {
    min-height: 42px;
  }
  .inspector-scroll :deep(.prop-group) {
    gap: 10px;
  }
}
@media (max-height: 650px) and (orientation: portrait) {
  .plan-inspect {
    flex-basis: 57%;
  }
  header {
    padding-block: 0;
  }
  .inspector-scroll {
    padding-block: 6px;
  }
  .inspector-scroll :deep(.prop-group) {
    gap: 7px;
  }
}
@media (max-height: 469px) and (orientation: landscape) {
  .plan-inspect {
    flex-basis: min(42%, 265px);
  }
  header {
    padding: 2px 6px 2px 10px;
  }
  header small {
    display: none;
  }
  header strong {
    font-size: 15px;
  }
  .inspector-scroll {
    padding: 8px 10px;
  }
}
.plan-inspect.compact,
.plan-inspect.expanded.autoSize.compact {
  width: 100%;
  flex: 0 1 clamp(252px, 70%, 314px);
  max-height: calc(100% - min(48px, 12%));
  border-inline-start: 0;
  border-top: 1px solid var(--color-border);
}
.compact header {
  padding: 0 8px 0 12px;
}
.compact header > div {
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.compact header small {
  display: block;
}
.compact header .expander {
  display: none;
}
.compact header button {
  width: 44px;
  height: 44px;
}
.compact .inspector-scroll {
  padding: 6px 12px max(6px, env(safe-area-inset-bottom));
}
.compact .inspector-scroll :deep(.prop-group) {
  gap: 7px;
}
.compact .inspector-scroll :deep(.el-button) {
  min-height: 44px;
}
.compact .inspector-scroll :deep(.el-input__wrapper) {
  min-height: 40px;
}
.compact .inspector-scroll :deep(.el-input__inner) {
  font-size: 16px;
}
</style>
