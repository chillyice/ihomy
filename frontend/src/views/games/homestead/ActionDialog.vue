<template>
  <section v-if="embedded" v-show="open" class="inline-order hs-action-dialog" :aria-label="title">
    <template v-if="open">
      <header>
        <slot name="header" :title-id="titleId" /><button
          class="dismiss"
          type="button"
          :aria-label="$t('common.close')"
          @click="open = false"
        >
          ×
        </button>
      </header>
      <slot />
      <footer v-if="$slots.footer"><slot name="footer" /></footer>
    </template>
  </section>
  <el-dialog
    v-else
    v-model="open"
    :title="title"
    class="hs-action-dialog"
    :class="{ 'hs-order-sheet': sheet }"
    :width="width || (sheet ? 'min(490px, calc(100vw - 20px))' : 'min(420px, calc(100vw - 24px))')"
    append-to="#homestead-action-layer"
    align-center
    destroy-on-close
    :lock-scroll="false"
  >
    <template v-if="$slots.header" #header="slotProps"><slot name="header" v-bind="slotProps" /></template>
    <slot />
    <template v-if="$slots.footer" #footer><slot name="footer" /></template>
  </el-dialog>
</template>

<script setup>
import { useId } from 'vue'
const titleId = useId()
defineProps({ width: String, embedded: Boolean, sheet: Boolean, title: { type: String, required: true } })
const open = defineModel({ type: Boolean, default: false })
</script>

<style>
.hs-shell .el-overlay-dialog .hs-action-dialog {
  --gs-accent: var(--color-green);
  margin: auto;
  margin-block: var(--hs-dialog-margin, auto) !important;
  padding: 0;
  border: 1px solid var(--hs-line);
  border-radius: 14px;
  background: var(--color-card);
  color: var(--color-text);
}
.hs-shell .el-overlay-dialog:has(> .hs-action-dialog) {
  display: flex;
  align-items: safe center;
  justify-content: center;
  padding: 6px;
  box-sizing: border-box;
}
/* 站点弹窗统一覆盖了内边距，工作单要给关闭键留出独立的位置。 */
.hs-action-dialog.el-dialog > .el-dialog__header {
  min-height: 44px;
  padding: 12px 48px 10px 18px !important;
  margin: 0;
  background: var(--hs-grain), var(--hs-wood);
  border-radius: 13px 13px 0 0;
  border-bottom: 1px solid var(--hs-line);
}
.hs-action-dialog.el-dialog > .el-dialog__header .el-dialog__headerbtn {
  top: 10px !important;
  right: 8px !important;
}
.hs-action-dialog .el-dialog__title {
  color: var(--hs-wood-ink);
  font-weight: 750;
  font-size: 17px;
}
.hs-shell .el-overlay-dialog .hs-action-dialog > .el-dialog__body {
  /* 内容再多也留在对话框里滚,弹窗本身不顶出可视区 */
  max-height: calc(100vh - 150px);
  max-height: calc(100dvh - 150px);
  overflow: auto;
  overscroll-behavior: contain;
  padding: 14px 18px !important;
  color: var(--color-text);
}
.hs-action-dialog.el-dialog > .el-dialog__footer {
  padding: 0 18px 14px !important;
  border: 0;
  background: transparent;
}
.hs-action-dialog .action-tabs {
  display: flex;
  gap: 4px;
  padding: 3px;
  border-radius: 9px;
  background: var(--color-bg-2);
}
.hs-action-dialog .action-tabs button {
  flex: 1;
  min-width: 0;
  min-height: 34px;
  border: 1px solid transparent;
  border-radius: 6px;
  background: transparent;
  color: var(--color-text-secondary);
  font: inherit;
  cursor: pointer;
}
.hs-action-dialog .action-tabs button:hover:where(:enabled) {
  background: var(--color-card-2);
  color: var(--color-text);
}
.hs-action-dialog .action-tabs button:is([aria-selected='true'], [aria-pressed='true'], .is-on, .is-active) {
  background: color-mix(in srgb, var(--gs-accent) 15%, var(--color-card));
  border-color: var(--gs-accent);
  color: var(--color-text);
  font-weight: 700;
}
.hs-action-dialog .action-fields {
  display: grid;
  gap: 8px;
}
.hs-action-dialog .action-buttons {
  display: flex;
  gap: 8px;
}
.hs-action-dialog .action-buttons > button {
  flex: 1;
  min-height: 38px;
  margin: 0;
}
.hs-action-dialog :is(button, select, input):focus-visible {
  outline: 2px solid var(--color-green);
  outline-offset: 1px;
}
@media (max-height: 480px) {
  .hs-action-dialog.el-dialog > .el-dialog__header {
    min-height: 36px;
    padding-block: 7px !important;
  }
  .hs-action-dialog.el-dialog > .el-dialog__header .el-dialog__headerbtn {
    top: 4px !important;
  }
  .hs-shell .el-overlay-dialog .hs-action-dialog > .el-dialog__body {
    padding-block: 8px !important;
  }
  .hs-action-dialog.el-dialog > .el-dialog__footer {
    padding-bottom: 8px !important;
  }
}
.hs-shell .el-overlay-dialog .hs-action-dialog.hs-order-sheet {
  display: flex;
  flex-direction: column;
  max-height: calc(100vh - 24px);
  max-height: calc(100dvh - 24px);
  --gs-accent: var(--color-brand);
  border-radius: 18px;
  box-shadow: 0 24px 70px -24px rgba(13, 40, 44, 0.34);
}
.hs-order-sheet.el-dialog > .el-dialog__header {
  background: none;
  padding: 18px 46px 8px 18px !important;
  border-bottom: 0;
  flex: none;
}
.hs-shell .el-overlay-dialog .hs-order-sheet.el-dialog > .el-dialog__body {
  min-height: 0;
  max-height: none;
  padding: 10px 18px 12px !important;
  overflow-anchor: none;
}
.hs-order-sheet.el-dialog > .el-dialog__footer {
  padding: 12px 18px 16px !important;
  border-top: 1px solid var(--color-border);
  flex: none;
}
.hs-order-sheet.el-dialog > .el-dialog__footer > button.hs-card-go {
  width: 100%;
  min-height: 42px;
}
.hs-order-sheet.el-dialog > .el-dialog__footer button {
  font-size: 14px;
  min-height: 40px;
  margin: 0;
  white-space: normal;
}
@media (max-width: 440px), (max-height: 520px) {
  .hs-order-sheet.el-dialog > .el-dialog__header {
    padding: 12px 44px 5px 14px !important;
  }
  .hs-shell .el-overlay-dialog .hs-order-sheet.el-dialog > .el-dialog__body {
    padding: 8px 14px 10px !important;
  }
  .hs-order-sheet.el-dialog > .el-dialog__footer {
    padding: 10px 14px 12px !important;
  }
}
</style>
