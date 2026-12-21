<template>
  <component
    :is="tile.item ? 'button' : 'div'"
    class="reward-tile"
    :class="{ clickable: !!tile.item }"
    :type="tile.item ? 'button' : undefined"
    :data-hs-item="tile.item"
    :title="tile.hint"
    :aria-label="tile.hint"
    @click="tile.item && $emit('inspect', tile.item)"
  >
    <span class="tile-art" :class="{ 'is-art': tile.art }">
      <MaterialIcon v-if="tile.art" :code="tile.art" />
      <RiverGlyph v-else :name="tile.icon" />
    </span>
    <span class="tile-label">{{ tile.label }}</span>
    <b v-if="tile.qty" class="tile-qty">{{ tile.qty }}</b>
    <em v-if="tile.tag" class="tile-tag" :class="{ chance: tile.chance }">{{ tile.tag }}</em>
  </component>
</template>

<script setup>
import MaterialIcon from './MaterialIcon.vue'
import RiverGlyph from './RiverGlyph.vue'

defineProps({ tile: { type: Object, required: true } })
defineEmits(['inspect'])
</script>

<style scoped>
.reward-tile {
  position: relative;
  display: grid;
  justify-items: center;
  align-content: start;
  gap: 2px;
  min-width: 0;
  padding: 7px 5px 6px;
  border: 1px solid var(--hs-line-soft);
  border-radius: 10px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
  text-align: center;
}
.reward-tile.clickable {
  cursor: pointer;
}
.reward-tile.clickable:hover {
  border-color: var(--color-brand);
}
.tile-art {
  width: 36px;
  height: 36px;
  display: grid;
  place-items: center;
  font-size: 31px;
  color: var(--hs-wood-ink);
}
.tile-art.is-art {
  --hs-material-size: 34px;
}
.tile-label {
  max-width: 100%;
  font-size: 12px;
  line-height: 1.35;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tile-qty {
  position: absolute;
  top: 4px;
  inset-inline-end: 6px;
  font-size: 11px;
  font-weight: 600;
  color: var(--color-text-secondary);
}
.tile-tag {
  max-width: 100%;
  padding: 0 5px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--color-text-secondary) 12%, transparent);
  color: var(--color-text-secondary);
  font-size: 10px;
  font-style: normal;
  line-height: 1.55;
}
.tile-tag.chance {
  background: color-mix(in srgb, var(--color-brand) 14%, transparent);
  color: var(--color-brand);
}
</style>
