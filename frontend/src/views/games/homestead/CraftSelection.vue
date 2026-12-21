<template>
  <section class="craft-selection" :aria-busy="pending">
    <p v-if="failed" role="alert">
      {{ $t('games.homestead.loadFailed') }}
      <button type="button" class="hs-mini" @click="retry++">{{ $t('games.homestead.retry') }}</button>
    </p>
    <p v-if="pending && !quote" role="status">{{ $t('common.loading') }}</p>
    <template v-if="quote">
      <div v-if="lines.length" class="craft-choice">
        <p v-if="tool && quote.currentMaterial">
          {{ $t('games.homestead.remake.currentMaterial', { item: itemName(quote.currentMaterial) }) }}
        </p>
        <strong>{{ $t('games.homestead.remake.' + (lines.length > 1 ? 'chooseOne' : 'additive')) }}</strong>
        <div class="craft-lines" role="group" :aria-label="$t('games.homestead.remake.additive')">
          <button
            type="button"
            v-for="group in lines"
            :key="group.line"
            :aria-pressed="group.active"
            :disabled="pending || busy"
            :data-hs-item="group.picked.item"
            @click="choose(group.picked)"
          >
            <span>{{ $t('games.homestead.remake.lines.' + group.line) }}</span>
            <span><MaterialIcon :code="group.picked.item" /> {{ nameOf(group.picked) }} · T{{ group.picked.tier }}</span>
          </button>
        </div>
        <button
          v-if="quote.optionalMaterial"
          type="button"
          class="hs-mini"
          :aria-pressed="!selected"
          :disabled="busy || pending"
          @click="choose(null)"
        >
          {{ !selected ? '✓ ' : '' }}{{ $t('games.homestead.remake.basic') }}
        </button>
        <label v-if="active?.materials.length > 1" class="hs-recipe-line">
          {{ $t('games.homestead.remake.additiveTier') }}
          <select
            :value="selected"
            :disabled="pending || busy"
            @change="choose(active.materials.find((row) => row.item === $event.target.value))"
          >
            <option v-for="mat in active.materials" :key="mat.item" :value="mat.item">T{{ mat.tier }} · {{ nameOf(mat) }}</option>
          </select>
        </label>
        <p v-if="quote.sameMaterial" class="hs-short" role="status">{{ $t('games.homestead.remake.sameMaterial') }}</p>
        <p v-else-if="quote.doubled" class="hs-short">{{ $t('games.homestead.remake.doubleCost') }}</p>
        <small v-if="!tool && selected">{{ $t('games.homestead.remake.recraftHint') }}</small>
      </div>
      <CraftCosts
        :coins="quote.coins"
        :wallet="coins"
        :count="count"
        :materials="quote.materials"
        :inventory="inventory"
        :item-name="itemName"
        @inspect="$emit('inspect', $event)"
      />
    </template>
  </section>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { homesteadApi } from '@/api'
import { pickName } from '@/utils/games/homestead'
import MaterialIcon from './MaterialIcon.vue'
import { craftLines, onlyMaterial, selectedMaterial } from './craftMaterials'
import CraftCosts from './CraftCosts.vue'
const props = defineProps({
  code: String,
  inventory: Object,
  coins: Number,
  gate: String,
  tool: Boolean,
  modelValue: Object,
  itemName: Function,
  replace: Boolean,
  busy: Boolean,
  count: { type: Number, default: 1 },
})
const emit = defineEmits(['update:modelValue', 'quoted', 'inspect'])
const { locale } = useI18n()
const quote = ref(null)
const failed = ref(false)
const pending = ref(true)
const retry = ref(0)
const selected = computed(() => selectedMaterial(quote.value?.craftSpec))
const lines = computed(() => craftLines(quote.value?.options, selected.value))
const active = computed(() => lines.value.find((group) => group.active))

// 只在本配方用量、铜板或门槛发生变化时向服务端重新报价。不要轮询中重置玩家的辅材选择。
const refresh = ref(0)
watch([() => props.inventory, () => props.coins, () => props.gate], ([stock, coins, gate], [previous, previousCoins, previousGate]) => {
  if (!stock || !previous || !quote.value) return
  const materialsChanged = quote.value.materials.some(({ item }) => (stock[item] || 0) !== (previous[item] || 0))
  if (gate !== previousGate || coins !== previousCoins || materialsChanged) refresh.value++
})

function nameOf(material) {
  return pickName(material, locale.value) || props.itemName(material.item)
}
function choose(material) {
  if (pending.value || props.busy || selected.value === (material?.item || '')) return
  emit('update:modelValue', material ? onlyMaterial(material) : {})
}
watch(
  [() => props.code, () => props.modelValue, () => props.replace, retry, refresh],
  async ([code, selection, replace], _, onCleanup) => {
    let active = true
    onCleanup(() => {
      active = false
    })
    pending.value = true
    failed.value = false
    emit('quoted', quote.value ? { ...quote.value, ready: false } : null)
    try {
      const result = await (props.tool ? homesteadApi.toolQuote(code, selection, replace) : homesteadApi.gearQuote(code, selection))
      if (active) {
        quote.value = result
        emit('quoted', result)
      }
    } catch {
      if (active) {
        failed.value = true
        quote.value = null
        emit('quoted', null)
      }
    } finally {
      if (active) pending.value = false
    }
  },
  { immediate: true },
)
</script>
<style scoped>
.craft-selection {
  display: grid;
  gap: 12px;
  font-size: 13px;
  overflow-wrap: anywhere;
}
.craft-choice small {
  color: var(--color-text-secondary);
}
.craft-lines {
  display: grid;
  gap: 6px;
  margin: 6px 0;
}
.craft-lines {
  grid-template-columns: repeat(auto-fit, minmax(min(104px, 100%), 1fr));
}
.craft-lines button {
  display: grid;
  gap: 5px;
  min-width: 0;
  padding: 6px;
  background: var(--color-card);
  color: var(--color-text);
  border: 1px solid var(--hs-line);
  border-radius: 7px;
  font: inherit;
  text-align: left;
  cursor: pointer;
}
.craft-lines button[aria-pressed='true'] {
  border-color: var(--gs-accent);
  background: color-mix(in srgb, var(--gs-accent) 10%, var(--color-card));
}
.craft-lines button[aria-pressed='true'] > span:first-child {
  font-weight: 700;
  color: var(--gs-accent);
}
.craft-lines button[aria-pressed='true'] > span:first-child::before {
  content: '✓ ';
}
.craft-lines button:disabled {
  cursor: wait;
}
</style>
