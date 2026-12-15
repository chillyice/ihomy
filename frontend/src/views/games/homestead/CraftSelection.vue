<template>
  <section class="hs-inspector">
    <p v-if="failed" role="alert">
      {{ $t('games.homestead.loadFailed') }}
      <button type="button" class="hs-mini" @click="retry++">{{ $t('games.homestead.retry') }}</button>
    </p>
    <p v-if="pending" role="status">{{ $t('common.loading') }}</p>
    <template v-if="quote">
      <label v-for="slot in slots" :key="slot" class="hs-recipe-line">
        {{ $t('games.homestead.remake.' + slot) }}
        <select :value="effectiveSelection[slot] || ''" :disabled="pending" @change="select(slot, $event.target.value)">
          <option value="">{{ $t('games.homestead.remake.basic') }}</option>
          <option v-for="mat in quote.options[slot]" :key="mat.item" :value="mat.item">
            {{ pickName(mat, locale) || itemName(mat.item) }} · T{{ mat.tier }} · {{ mat.line }}
          </option>
        </select>
      </label>
      <div class="hs-recipe-line">
        <strong>{{ $t('games.homestead.workshop.inputs') }}</strong>
        <span :class="{ 'hs-short': quote.stockCoins < quote.coins }">{{ $t('games.homestead.costCoins', { coins: quote.coins }) }}</span>
        <button
          v-for="mat in quote.materials"
          :key="mat.item"
          type="button"
          class="hs-mini"
          :class="{ 'hs-short': mat.have < mat.qty }"
          @click="$emit('inspect', mat.item)"
        >
          {{ itemName(mat.item) }} · {{ mat.have }}/{{ mat.qty }}
        </button>
      </div>
      <div v-if="gains.length" class="hs-recipe-line">
        <span v-for="(gain, index) in gains" :key="index">{{ gain }}</span>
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
const props = defineProps({ code: String, tool: Boolean, modelValue: Object, itemName: Function })
const emit = defineEmits(['update:modelValue', 'quoted', 'inspect'])
const { locale, t, te } = useI18n()
const quote = ref(null)
const failed = ref(false)
const pending = ref(true)
const retry = ref(0)
const slots = computed(() => ['structure', 'process'].filter((key) => quote.value?.options?.[key]?.length))
const effectiveSelection = computed(() => quote.value?.craftSpec?.selections || props.modelValue || {})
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
function select(slot, code) {
  const selected = { ...props.modelValue }
  if (code) {
    if (quote.value.tier < 4) delete selected[slot === 'structure' ? 'process' : 'structure']
    selected[slot] = code
  } else delete selected[slot]
  emit('update:modelValue', selected)
}
watch(
  [() => props.code, () => props.modelValue, retry],
  async ([code, selected], _, onCleanup) => {
    let active = true
    onCleanup(() => {
      active = false
    })
    failed.value = false
    pending.value = true
    emit('quoted', null)
    try {
      const result = await (props.tool ? homesteadApi.toolQuote(code, selected) : homesteadApi.gearQuote(code, selected))
      if (active) {
        quote.value = result
        emit('quoted', result)
      }
    } catch {
      if (active) failed.value = true
    } finally {
      if (active) pending.value = false
    }
  },
  { immediate: true },
)
</script>
