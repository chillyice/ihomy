<template>
  <div class="hs-tiles" :aria-label="label" role="group">
    <button
      v-for="row in rows"
      :key="row.key ?? row.code"
      type="button"
      class="hs-tile"
      :class="{
        'is-chosen': isSelected(row),
        'is-muted': row.muted,
        'is-disabled': row.disabled,
        'is-region': row.accent,
        'is-dashed': dashed || row.dashed,
        ['is-tier-' + row.tier]: row.tier >= 1 && row.tier <= 9,
      }"
      :aria-pressed="isSelected(row)"
      :aria-disabled="row.disabled || undefined"
      :title="row.tileTitle"
      :aria-label="row.tileTitle"
      :aria-haspopup="row.opensDialog ? 'dialog' : undefined"
      :data-hs-item="row.item || row.code || row.key || undefined"
      @click="select(row, $event)"
    >
      <slot :row="row">
        <span class="hs-tile-art" aria-hidden="true">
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
        </span>
        <span v-if="tierText(row.tier)" class="hs-tile-tier">{{ tierText(row.tier) }}</span>
        <b v-if="row.enhance > 0" class="hs-tile-enhance">+{{ row.enhance }}</b>
        <span class="hs-tile-name">{{ row.name }}</span>
        <small v-if="row.badge != null && row.badge !== ''" class="hs-tile-count">{{ row.badge }}</small>
      </slot>
      <slot name="marker" :row="row" />
    </button>
  </div>
</template>
<script setup>
import { nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import MaterialIcon from './MaterialIcon.vue'
import GearIcon from './GearIcon.vue'
import { isTieredTool } from './ToolArt'
import { gearArtwork } from './gearArt'
import { itemArt } from './productionArt'
import { tierLabel } from '@/utils/games/homesteadTier.js'
const props = defineProps({ rows: { type: Array, required: true }, selected: [String, Number, Array], label: String, dashed: Boolean })
const emit = defineEmits(['select'])
const { locale } = useI18n()
const tierText = (tier) => tierLabel(tier, locale.value)
const keyOf = (row) => row.key ?? row.code
const isSelected = (row) => (Array.isArray(props.selected) ? props.selected.includes(keyOf(row)) : keyOf(row) === props.selected)
async function select(row, event) {
  if (row.disabled) return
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
  gap: 8px;
  align-content: start;
}
.hs-tile {
  position: relative;
  display: grid;
  place-items: center;
  min-height: 92px;
  padding: 0;
  border: 1px solid var(--tile-border, var(--color-border));
  border-radius: 10px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
  cursor: pointer;
  overflow: hidden;
  container-type: inline-size;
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
.hs-tile-art {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  pointer-events: none;
  color: inherit;
}
.hs-tile-art > .gear-icon,
.hs-tile-art > .hs-tile-icon,
.hs-tile-art > .hs-material-icon,
.hs-tile-art > .reference-icon {
  --hs-material-size: clamp(34px, 58cqw, 64px);
  --reference-size: clamp(34px, 58cqw, 64px);
  margin-inline-end: 0;
  font-size: clamp(34px, 58cqw, 64px);
  line-height: 1;
}
html.ht-mode .hs-tile-art > .gear-icon,
html.ht-mode .hs-tile-art > .hs-tile-icon {
  font-size: 22px;
}
html:not(.ht-mode) .hs-text-glyph {
  display: none;
}
.hs-tile-tier,
.hs-tile-enhance,
.hs-tile-name,
.hs-tile-count {
  position: absolute;
  z-index: 1;
  pointer-events: none;
}
.hs-tile-tier {
  top: 3px;
  left: 4px;
  padding: 0 3px;
  border-radius: 4px;
  background: color-mix(in srgb, var(--color-card) 78%, transparent);
  color: var(--color-text);
  font-size: 10px;
  font-weight: 800;
  line-height: 14px;
}
.hs-tile-enhance {
  top: 3px;
  right: 4px;
  color: var(--gs-accent);
  font-size: 11px;
  font-weight: 800;
  line-height: 14px;
  font-variant-numeric: tabular-nums;
  text-shadow: 0 1px 2px var(--color-card);
}
.hs-tile-name {
  left: 4px;
  bottom: 3px;
  max-width: calc(100% - 8px);
  font-size: 10.5px;
  font-weight: 700;
  line-height: 1.15;
  text-align: left;
  overflow-wrap: anywhere;
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  overflow: hidden;
  text-shadow: 0 1px 2px var(--color-card);
}
.hs-tile-count {
  right: 4px;
  bottom: 3px;
  padding: 0 4px;
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.18);
  color: var(--color-text-secondary);
  font-size: 10px;
  font-weight: 700;
  line-height: 15px;
  font-variant-numeric: tabular-nums;
}
.hs-tile.is-muted {
  background: transparent;
  color: var(--color-text-secondary);
}
.hs-tile.is-muted .hs-tile-art {
  filter: grayscale(0.9);
  opacity: 0.55;
}
.hs-tile.is-disabled {
  cursor: default;
}
.hs-tile.is-disabled:hover {
  border-color: var(--tile-border, var(--color-border));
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
