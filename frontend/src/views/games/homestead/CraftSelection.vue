<template>
  <section class="hs-inspector craft-selection" :aria-busy="pending">
    <p v-if="failed" role="alert">
      {{ $t('games.homestead.loadFailed') }}
      <button type="button" class="hs-mini" @click="retry++">{{ $t('games.homestead.retry') }}</button>
    </p>
    <p v-if="pending" role="status">{{ $t('common.loading') }}</p>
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
        <p v-if="!tool">{{ $t('games.homestead.remake.recraftHint') }}</p>
      </div>
      <div v-if="gains.length" class="hs-recipe-line">
        <span v-for="(gain, index) in gains" :key="index">{{ gain }}</span>
      </div>
      <div class="hs-recipe-line">
        <strong>{{ count === 1 ? $t('games.homestead.workshop.inputs') : $t('games.homestead.remake.totalInputs', { n: count }) }}</strong>
        <span :class="{ 'hs-short': quote.stockCoins < quote.coins * count }">{{
          $t('games.homestead.costCoins', { coins: quote.coins * count })
        }}</span>
      </div>
      <div class="craft-costs">
        <button
          v-for="mat in quote.materials"
          :key="mat.item"
          type="button"
          class="hs-mini"
          :class="{ 'hs-short': mat.have < mat.qty * count }"
          @click="$emit('inspect', mat.item)"
        >
          <span>
            <small v-if="mat.item === quote.mainMaterial">{{ $t('games.homestead.remake.lines.MAIN') }}</small>
            <small v-else-if="mat.item === selected">{{ $t('games.homestead.remake.additive') }}</small>
            <MaterialIcon :code="mat.item" /> {{ itemName(mat.item) }}
          </span>
          <span>{{ mat.have }} / {{ mat.qty * count }}</span>
        </button>
      </div>
      <p v-if="quote.unlocked === false" class="hs-short">{{ $t('games.homestead.remake.undiscovered') }}</p>
    </template>
  </section>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { homesteadApi } from '@/api'
import { formatGearEffect, pickName } from '@/utils/games/homestead'
import { percentText, statKey, statValueText } from '@/utils/games/homesteadStats'
import MaterialIcon from './MaterialIcon.vue'
import { craftLines, onlyMaterial, selectedMaterial } from './craftMaterials'
const props = defineProps({
  code: String,
  tool: Boolean,
  modelValue: Object,
  itemName: Function,
  replace: Boolean,
  busy: Boolean,
  count: { type: Number, default: 1 },
})
const emit = defineEmits(['update:modelValue', 'quoted', 'inspect'])
const { locale, t, te } = useI18n()
const quote = ref(null)
const failed = ref(false)
const pending = ref(true)
const retry = ref(0)
const selected = computed(() => selectedMaterial(quote.value?.craftSpec))
const lines = computed(() => craftLines(quote.value?.options, selected.value))
const active = computed(() => lines.value.find((group) => group.active))
const gains = computed(() => {
  const spec = quote.value?.craftSpec || {}
  const stats = Object.entries(spec.stats || {}).map(([kind, value]) => t(statKey(kind)) + ' +' + statValueText(kind, value))
  const effects = (spec.effects || []).map((effect) => {
    if (effect.kind === 'WEAR_GUARD') return t('games.homestead.buffKind.WEAR_GUARD') + ' −' + percentText(effect.bp)
    const phase = effect.target?.match(/_(PREP|MIX|MATURE|FINISH)$/)?.[1]
    return phase
      ? formatGearEffect(effect, t, te, () => t('games.homestead.remake.phases.' + phase))
      : formatGearEffect({ ...effect, target: 'ACTION' }, t, te, () => '')
  })
  return stats.concat(effects.filter(Boolean))
})

function nameOf(material) {
  return pickName(material, locale.value) || props.itemName(material.item)
}
function choose(material) {
  if (pending.value || props.busy || selected.value === (material?.item || '')) return
  emit('update:modelValue', material ? onlyMaterial(material) : {})
}
watch(
  [() => props.code, () => props.modelValue, () => props.replace, retry],
  async ([code, selection, replace], _, onCleanup) => {
    let active = true
    onCleanup(() => {
      active = false
    })
    pending.value = true
    failed.value = false
    emit('quoted', null)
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
  font-size: 13px;
  overflow-wrap: anywhere;
}
.craft-lines,
.craft-costs {
  display: grid;
  gap: 6px;
  margin: 6px 0;
}
.craft-lines {
  grid-template-columns: repeat(auto-fit, minmax(min(126px, 100%), 1fr));
}
.craft-lines button {
  display: grid;
  gap: 5px;
  min-width: 0;
  padding: 8px;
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
.craft-costs button {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  min-height: 32px;
  gap: 5px;
}
.craft-costs small {
  font-weight: 700;
  margin-right: 4px;
}
.craft-costs button > span:last-child {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
</style>
