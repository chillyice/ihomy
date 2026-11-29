<template>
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
          <div class="hs-recipe-line">
            <button class="hs-card-go" :disabled="busy || !entry.row.canEnhance" @click="attempt">{{ title }}</button>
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
          <p v-if="entry.row.lackText" class="hs-short">{{ $t('games.homestead.costLack', { list: entry.row.lackText }) }}</p>
          <p v-if="!entry.row.levelOk">{{ $t('games.homestead.gear.requireLevel', { n: entry.row.requireLevel }) }}</p>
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
        </template>
      </article>
    </div>
  </template>
</template>
<script setup>
import { computed, ref } from 'vue'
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
  enhanceToolRow: Function,
  enhanceGear: Function,
  repairTool: Function,
  repairGear: Function,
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
async function attempt() {
  const { key, tool, row } = entry.value
  const res = await (tool ? props.enhanceToolRow(row) : props.enhanceGear(row))
  if (res?.enhance)
    receipt.value = { key, text: t('games.homestead.workshop.enhanced', { name: row.name, from: res.enhance.from, to: res.enhance.to }) }
}
</script>
