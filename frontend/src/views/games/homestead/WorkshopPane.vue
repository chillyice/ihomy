<template>
  <section v-if="!enhancing && research" class="hs-inspector">
    <strong>{{ t('games.homestead.workshop.research', { n: research.tier }) }}</strong>
    <p v-if="research.pending" role="status">{{ research.pending }}</p>
    <template v-if="research.next">
      <p>
        {{ t('games.homestead.costCoins', { coins: research.next.coins }) }} ·
        {{ t('games.homestead.workshop.days', { n: research.next.days }) }}
      </p>
      <button v-for="m in research.next.materials" :key="m.item" type="button" class="hs-mini" @click="$emit('inspect', m.item)">
        {{ itemName(m.item) }} ×{{ m.qty }}
      </button>
      <p v-if="!research.pending && research.lackText" class="hs-short">{{ t('games.homestead.costLack', { list: research.lackText }) }}</p>
      <button v-if="!research.pending" class="hs-card-go" :disabled="busy || !research.ok" @click="researchGear(research.next.tier)">
        {{ t('games.homestead.workshop.study', { n: research.next.tier }) }}
      </button>
    </template>
  </section>
  <p v-if="!entries.length" class="hs-empty">{{ $t('games.homestead.workshop.emptyForge') }}</p>
  <template v-else>
    <div class="hs-bench">
      <ItemTiles :rows="entries" :selected="entry.key" :label="title" @select="chosen = $event.key" />
      <article class="hs-inspector">
        <h3>{{ entry.name }}</h3>
        <p>{{ entry.tool ? $t('games.homestead.workshop.autoTool', { skill: entry.row.skillName }) : entry.row.slotName }}</p>
        <p v-if="entry.row.desc">{{ entry.row.desc }}</p>
        <p v-if="entry.row.effectText">{{ entry.row.effectText }}</p>
        <p v-if="entry.row.power">{{ $t('games.homestead.gear.powerShort', { n: entry.row.power }) }}</p>
        <div v-if="cost" class="hs-recipe-line">
          <strong>{{ $t('games.homestead.workshop.inputs') }}</strong>
          <span>{{ $t('games.homestead.costCoins', { coins: cost.coins }) }}</span>
          <button v-for="m in cost.materials" :key="m.item" class="hs-mini" @click="$emit('inspect', m.item)">
            {{ itemName(m.item) }} ×{{ m.qty }}
          </button>
        </div>
        <template v-if="enhancing">
          <p>
            {{ $t('games.homestead.enhance.level', { n: entry.row.enhance, max: entry.tool ? entry.row.maxEnhance : entry.row.max }) }} ·
            {{ entry.row.rateText }}
          </p>

          <p v-if="entry.row.enhanceLackText" class="hs-short">{{ $t('games.homestead.costLack', { list: entry.row.enhanceLackText }) }}</p>
          <label v-if="entry.row.enhanceRate > 0 && entry.row.enhanceRate < 10000">
            <input type="checkbox" :checked="isCharm(charmId)" :disabled="busy || !charmQty" @change="toggleCharm(charmId)" />
            {{ $t('games.homestead.enhance.charmHint', { n: charmQty }) }}
          </label>
          <div v-if="showProtection" class="hs-qty-panel">
            <p>{{ t('games.homestead.services.protectionHint') }}</p>
            <label v-for="slot in choices.length" :key="slot">
              {{ t('games.homestead.services.protectionSlot', { n: slot }) }}
              <select v-model="choices[slot - 1]" :disabled="busy">
                <option value="">{{ t('games.homestead.services.noProtection') }}</option>
                <option v-for="row in protectionOptions" :key="row.code" :value="row.code">
                  {{ t('games.homestead.services.protectionItem', { name: row.name, tier: row.tier, qty: row.qty }) }}
                </option>
              </select>
            </label>
            <p v-if="!protectionReady" class="hs-short">{{ t('games.homestead.services.protectionShort') }}</p>
            <p v-else-if="protectionRate > 0">{{ t('games.homestead.services.protectionRate', { rate: protectionRate / 100 }) }}</p>
          </div>
          <div class="hs-recipe-line">
            <button class="hs-card-go" :disabled="busy || !entry.row.canEnhance || !protectionReady" @click="attempt">{{ title }}</button>
            <button
              v-if="entry.row.wornDown"
              class="hs-mini"
              :disabled="busy || !entry.row.canRepair"
              @click="entry.tool ? repairTool(entry.row) : repairGear(entry.row)"
            >
              {{ $t('games.homestead.enhance.repair') }} · {{ entry.row.repairHint }}
            </button>
          </div>
          <p v-if="receipt?.key === entry.key" role="status">{{ receipt.text }}</p>
        </template>
        <template v-else>
          <p v-if="entry.row.pending" role="status">{{ entry.row.pending }}</p>
          <p v-if="entry.row.days != null">{{ t('games.homestead.workshop.days', { n: entry.row.days }) }}</p>
          <p v-if="entry.row.gate">{{ entry.row.gate }}</p>
          <p v-if="entry.row.lackText" class="hs-short">{{ $t('games.homestead.costLack', { list: entry.row.lackText }) }}</p>
          <p v-if="entry.row.skillGate" :class="{ 'hs-short': !entry.row.levelOk }">{{ entry.row.skillGate }}</p>
          <button
            class="hs-card-go"
            :disabled="busy || !entry.row.ok"
            @click="entry.tool ? craftTool(entry.row.code) : craftGear(entry.row.code)"
          >
            {{
              entry.tool && entry.row.tier
                ? $t(entry.row.maxed ? 'games.homestead.toolMaxed' : 'games.homestead.toolUpgrade')
                : $t('games.homestead.gear.craft')
            }}
          </button>
          <template v-if="entry.row.alternate">
            <p>{{ entry.row.alternate.text }}</p>
            <button
              class="hs-mini"
              :disabled="busy || !entry.row.alternate.ok"
              @click="entry.tool ? craftTool(entry.row.code, true) : craftGear(entry.row.code, true)"
            >
              {{ t('games.homestead.services.useFind', { name: entry.row.alternate.name }) }}
            </button>
          </template>
        </template>
      </article>
    </div>
  </template>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import ItemTiles from './ItemTiles.vue'
const props = defineProps({
  itemName: Function,
  enhancing: Boolean,
  tools: Array,
  gear: Array,
  busy: Boolean,
  charmQty: Number,
  isCharm: Function,
  toggleCharm: Function,
  craftTool: Function,
  craftGear: Function,
  research: Object,
  researchGear: Function,
  enhanceToolRow: Function,
  enhanceGear: Function,
  repairTool: Function,
  repairGear: Function,
  protectionOptions: { type: Array, default: () => [] },
  protectionRules: Object,
})
defineEmits(['inspect'])
const { t } = useI18n()
const title = computed(() => t(props.enhancing ? 'games.homestead.gear.enhance' : 'games.homestead.gear.craft'))
const entries = computed(() => [
  ...props.tools.map((row) => ({
    key: row.code,
    name: row.name,
    badge: props.enhancing ? '+' + row.enhance : t('games.homestead.toolTier', { n: row.tier, max: row.max }),
    row,
    tool: true,
  })),
  ...props.gear.map((row) => ({
    key: row.id ?? row.code,
    name: row.name,
    badge: props.enhancing ? '+' + row.enhance : t('games.homestead.level', { n: row.requireLevel }),
    row,
    tool: false,
  })),
])
const chosen = ref(null)
const entry = computed(() => entries.value.find((r) => r.key === chosen.value) || entries.value[0])
const cost = computed(() => (props.enhancing ? entry.value?.row.enhanceCost : entry.value?.row.craftCost))
const charmId = computed(() => (entry.value?.tool ? 'TOOL:' + entry.value.row.code : entry.value?.row.id))
const receipt = ref(null)
const choices = ref(['', '', ''])
watch(charmId, () => (choices.value = ['', '', '']))
const showProtection = computed(
  () =>
    entry.value?.row.enhanceRate > 0 &&
    entry.value.row.enhanceRate < 10000 &&
    !(props.charmQty && props.isCharm(charmId.value)) &&
    !!props.protectionRules &&
    props.protectionOptions.length > 0,
)
const materials = computed(() => {
  if (!showProtection.value) return []
  const selected = new Map()
  for (const code of choices.value.filter(Boolean)) selected.set(code, (selected.get(code) || 0) + 1)
  return Array.from(selected, ([code, qty]) => ({ code, qty }))
})
const materialByCode = computed(() => new Map(props.protectionOptions.map((row) => [row.code, row])))
const protectionReady = computed(() =>
  materials.value.every(({ code, qty }) => {
    const base = (cost.value?.materials || []).filter((row) => row.item === code).reduce((sum, row) => sum + row.qty, 0)
    return (materialByCode.value.get(code)?.qty || 0) >= base + qty
  }),
)
const protectionRate = computed(() => {
  if (!materials.value.length || !protectionReady.value) return 0
  const { baseBp, stepBp, minBp, maxBp } = props.protectionRules
  const materialTier = Math.min(...materials.value.map(({ code }) => materialByCode.value.get(code).tier))
  const quantity = materials.value.reduce((sum, row) => sum + row.qty, 0)
  return Math.min(maxBp, Math.max(minBp, baseBp + stepBp * (materialTier - entry.value.row.tier + quantity - 1)))
})
async function attempt() {
  const { key, tool, row } = entry.value
  const res = await (tool ? props.enhanceToolRow(row, materials.value) : props.enhanceGear(row, materials.value))
  if (res?.enhance) {
    const { from, to, protectionUsed, protectHit } = res.enhance
    const result = t('games.homestead.workshop.enhanced', { name: row.name, from, to })
    const protectedText = Object.keys(protectionUsed || {}).length
      ? t(protectHit ? 'games.homestead.services.protectionApplied' : 'games.homestead.services.protectionMissed')
      : ''
    receipt.value = { key, text: [result, protectedText].filter(Boolean).join(' ') }
    choices.value = ['', '', '']
  }
}
</script>
