<template>
  <div class="chain-pack">
    <header>
      <h4>{{ label }}</h4>
      <button v-if="group.nodes.length > limit" type="button" class="chain-toggle" :aria-expanded="expanded" @click="expanded = !expanded">
        {{ expanded ? $t('games.homestead.codex.less') : $t('games.homestead.chain.expand', { n: group.nodes.length }) }}
      </button>
    </header>
    <div class="chain-icons" :class="{ 'is-expanded': expanded }" :style="{ '--columns': Math.min(limit, nodes.length) }">
      <component
        :is="node.click ? 'button' : 'span'"
        v-for="(node, i) in nodes"
        :key="i"
        :type="node.click ? 'button' : undefined"
        class="chain-node"
        :data-hs-item="node.item"
        :title="node.title || node.name"
        :aria-label="node.title || node.name"
        @click="node.click"
      >
        <span class="chain-icon">
          <ReferenceIcon v-if="referenceIcon(node)" :code="node.code" :skill="node.skill" :monster="node.monster" :size="34" />
          <span v-else aria-hidden="true">{{ node.glyph }}</span>
          <b v-if="node.badge">{{ node.badge }}</b>
        </span>
        <span class="chain-name">{{ node.name }}</span>
        <small v-if="node.note">{{ node.note }}</small>
      </component>
    </div>
    <details v-if="group.recipes.length" @toggle="showRecipes = $event.target.open">
      <summary>{{ $t('games.homestead.chain.recipes') }}</summary>
      <slot v-if="showRecipes" />
    </details>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import ReferenceIcon from './ReferenceIcon.vue'
import { referenceIcon } from './referenceIcon'

const props = defineProps({
  group: { type: Object, required: true },
  label: { type: String, required: true },
  limit: { type: Number, required: true },
  describe: { type: Function, required: true },
})
const expanded = ref(false)
const showRecipes = ref(false)
// 一种辅材可能用于数百件装备，收起时只解析一行图标。
const nodes = computed(() => {
  const rows = expanded.value ? props.group.nodes : props.group.nodes.slice(0, props.limit)
  return rows.map(props.describe)
})
</script>

<style scoped>
.chain-pack {
  padding: 6px 8px 8px;
}
header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  column-gap: 4px;
  margin-bottom: 4px;
}
h4 {
  margin: 0;
  color: var(--flow);
  font-size: 13px;
  font-weight: 750;
}
.chain-toggle,
summary {
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 11px;
  cursor: pointer;
}
.chain-toggle {
  border: none;
  padding: 3px 0;
  background: none;
}
summary {
  margin-top: 5px;
  border-top: 1px solid var(--hs-line-soft);
  padding-top: 5px;
}
.chain-toggle:hover,
summary:hover {
  color: var(--flow);
  text-decoration: underline;
}
.chain-icons {
  --columns: 1;
  display: grid;
  grid-template-columns: repeat(var(--columns), minmax(0, 1fr));
  gap: 4px;
}
.is-expanded {
  max-height: min(38vh, 336px);
  overflow-y: auto;
  overscroll-behavior: contain;
}
.chain-node {
  display: flex;
  flex-direction: column;
  align-items: center;
  min-width: 0;
  gap: 4px;
  padding: 5px 2px;
  border-radius: 8px;
  background: color-mix(in srgb, var(--flow) 5%, var(--color-card));
  color: var(--color-text);
  border: 0;
  font: inherit;
  font-size: 12px;
  line-height: 1.25;
  text-align: center;
  overflow-wrap: anywhere;
}
button.chain-node {
  cursor: pointer;
}
button.chain-node:is(:hover, :focus-visible) {
  background: color-mix(in srgb, var(--flow) 11%, var(--color-card));
  box-shadow: inset 0 0 0 1px var(--flow);
}
button:focus-visible,
summary:focus-visible {
  outline: 2px solid var(--flow);
  outline-offset: -2px;
}
.chain-icon {
  display: grid;
  place-items: center;
  position: relative;
  min-width: 34px;
  font-size: 26px;
}
.chain-icon .reference-icon {
  margin: 0;
}
.chain-icon b {
  position: absolute;
  bottom: -3px;
  left: 60%;
  border-radius: 4px;
  background: var(--color-card);
  color: var(--flow);
  font-size: 10px;
  font-variant-numeric: tabular-nums;
  padding: 1px 3px;
  white-space: nowrap;
}
.chain-name {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-weight: 600;
}
.chain-node small {
  color: var(--color-text-secondary);
  font-size: 11px;
}
@container (max-width: 620px) {
  .chain-pack {
    padding: 5px;
  }
  header {
    justify-content: center;
    text-align: center;
  }
  h4 {
    font-size: 12px;
  }
  .chain-node {
    font-size: 11px;
  }
}
</style>
