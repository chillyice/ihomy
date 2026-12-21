<template>
  <div class="hs-tiles" :aria-label="label" role="group">
    <button
      v-for="row in rows"
      :key="row.key ?? row.code"
      type="button"
      class="hs-tile"
      :class="{
        'is-chosen': (row.key ?? row.code) === selected,
        'is-muted': row.muted,
        'is-region': row.accent,
        'is-dashed': dashed,
        ['is-tier-' + row.tier]: row.tier >= 1 && row.tier <= 9,
      }"
      :aria-pressed="(row.key ?? row.code) === selected"
      :title="row.tileTitle"
      :aria-label="row.tileTitle"
      :aria-haspopup="row.opensDialog ? 'dialog' : undefined"
      :data-hs-item="row.item || row.code || row.key || undefined"
      @click="select(row, $event)"
    >
      <slot :row="row">
        <GearIcon
          v-if="isTieredTool(row.code) || gearArtwork(row.code)"
          class="hs-tile-icon"
          :code="row.code"
          :tier="row.tier"
          :fallback="row.icon"
        />
        <template v-else-if="itemArt(row.code || row.key)">
          <MaterialIcon :code="row.code || row.key" />
          <span v-if="row.icon" class="hs-tile-icon hs-text-glyph" aria-hidden="true">{{ row.icon }}</span>
        </template>
        <span v-else-if="row.icon" class="hs-tile-icon" aria-hidden="true">{{ row.icon }}</span>
        <span class="hs-tile-name">{{ row.name }}</span>
        <small v-if="row.badge != null" class="hs-tile-count">{{ row.badge }}</small>
      </slot>
      <slot name="marker" :row="row" />
    </button>
  </div>
</template>
<script setup>
import { nextTick } from 'vue'
import MaterialIcon from './MaterialIcon.vue'
import GearIcon from './GearIcon.vue'
import { isTieredTool } from './ToolArt'
import { gearArtwork } from './gearArt'
import { itemArt } from './productionArt'
defineProps({ rows: { type: Array, required: true }, selected: [String, Number], label: String, dashed: Boolean })
const emit = defineEmits(['select'])
async function select(row, event) {
  const bench = event.currentTarget.closest('.hs-bench')
  emit('select', row)
  await nextTick()
  const inspector = bench?.querySelector('.hs-inspector')
  const scroller = bench?.closest('.hs-main')
  if (
    inspector &&
    scroller &&
    (inspector.getBoundingClientRect().top > scroller.getBoundingClientRect().bottom - 50 ||
      inspector.getBoundingClientRect().bottom < scroller.getBoundingClientRect().top)
  ) {
    inspector.scrollIntoView({ block: 'start' })
  }
}
</script>
<style scoped>
.hs-tiles {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(92px, 1fr));
  gap: 6px;
  align-content: start;
}
.hs-tile {
  position: relative;
  display: grid;
  place-items: center;
  min-height: 68px;
  padding: 10px 6px 20px;
  border: 1px solid var(--tile-border, var(--color-border));
  border-radius: 8px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
  cursor: pointer;
  transition:
    border-color 0.15s ease,
    background-color 0.15s ease;
}
/* 阶位描边:物品按 T1–T9 给边框上色,未配置阶位的仍走默认描边 */
.hs-tile.is-tier-1 {
  --tile-border: var(--tier-1);
}
.hs-tile.is-tier-2 {
  --tile-border: var(--tier-2);
}
.hs-tile.is-tier-3 {
  --tile-border: var(--tier-3);
}
.hs-tile.is-tier-4 {
  --tile-border: var(--tier-4);
}
.hs-tile.is-tier-5 {
  --tile-border: var(--tier-5);
}
.hs-tile.is-tier-6 {
  --tile-border: var(--tier-6);
}
.hs-tile.is-tier-7 {
  --tile-border: var(--tier-7);
}
.hs-tile.is-tier-8 {
  --tile-border: var(--tier-8);
}
.hs-tile.is-tier-9 {
  --tile-border: var(--tier-9);
}
/* 有阶位的加粗一档,让九种颜色在卡片底色上更好分 */
.hs-tile[class*='is-tier-'] {
  border-width: 2px;
}
.hs-tile-name {
  font-size: 13px;
  font-weight: 600;
  line-height: 1.35;
  overflow-wrap: anywhere;
}
/* 装备/工具的图标是文字符号,和材料图标一样占一行 */
.hs-tile-icon {
  font-size: 22px;
  line-height: 1;
}
html:not(.ht-mode) .hs-text-glyph {
  display: none;
}
html:not(.ht-mode) .hs-tile:has(> .hs-material-icon) {
  align-content: center;
  row-gap: 2px;
  padding-block: 4px 20px;
}
.hs-tile-count {
  position: absolute;
  right: 5px;
  bottom: 3px;
  font-size: 10px;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.hs-tile.is-muted {
  background: transparent;
  color: var(--color-text-secondary);
}
/* 地区动作(在这一带扫一片):常亮描边 + 淡底,和普通单采分开 */
.hs-tile.is-region {
  border-color: var(--gs-accent);
  background: rgba(var(--color-brand-rgb), 0.07);
}
.hs-tile.is-region .hs-tile-name {
  font-weight: 700;
}
.hs-tile.is-chosen,
.hs-tile:hover {
  /* 有阶位的保持阶位色,无阶位的才用主题强调色 */
  border-color: var(--tile-border, var(--gs-accent));
}
.hs-tile.is-chosen {
  background: rgba(var(--color-brand-rgb), 0.09);
}
</style>
