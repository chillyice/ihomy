<template>
  <section v-if="!enhancing && research" class="hs-inspector">
    <strong>{{ t('games.homestead.workshop.research', { n: research.tier, name: bandName(research.tier) }) }}</strong>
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
        {{ t('games.homestead.workshop.study', { n: research.next.tier, name: bandName(research.next.tier) }) }}
      </button>
    </template>
  </section>
  <p v-if="!entries.length" class="hs-empty">
    {{ $t(enhancing ? 'games.homestead.workshop.enhanceEmpty' : 'games.homestead.workshop.emptyForge') }}
  </p>
  <template v-else>
    <div :class="enhancing ? 'hs-service' : 'hs-bench'">
      <div v-if="!enhancing" class="hs-bench-list">
        <section v-if="toolEntries.length" class="hs-bench-group">
          <h3 class="hs-sub">{{ $t('games.homestead.category.TOOL') }}</h3>
          <ItemTiles
            :rows="toolEntries"
            :selected="entry?.key"
            :label="$t('games.homestead.category.TOOL')"
            @select="chosen = $event.key"
          />
        </section>
        <section v-if="gearEntries.length" class="hs-bench-group">
          <h3 class="hs-sub">{{ $t('games.homestead.category.GEAR') }}</h3>
          <ItemTiles
            :rows="gearEntries"
            :selected="entry?.key"
            :label="$t('games.homestead.category.GEAR')"
            @select="chosen = $event.key"
          />
        </section>
      </div>
      <!-- 强化 / 修复:先在选择框里挑出能动手的工具或装备,选中后才展开强化面板 -->
      <ItemPicker
        v-else
        v-model="chosen"
        :label="$t('games.homestead.picker.enhanceItem')"
        :placeholder="$t('games.homestead.picker.choose', { n: entries.length })"
        :groups="pickerGroups"
      />
      <article v-if="entry" class="hs-inspector">
        <h3>{{ entry.name }}</h3>
        <p>{{ entry.tool ? $t('games.homestead.workshop.autoTool', { skill: entry.row.skillName }) : entry.row.slotName }}</p>
        <p v-if="entry.row.desc">{{ entry.row.desc }}</p>
        <CarryTiers
          v-if="entry.row.bagTiers?.length"
          :tiers="entry.row.bagTiers"
          :family="entry.row.family"
          :instance="enhancing ? entry.row : undefined"
        />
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

          <p v-if="entry.row.bagTiers && entry.row.wornText">{{ entry.row.wornText }}</p>
          <p v-if="!entry.row.bagTiers && cost && entry.row.nextMultiplierBp != null">
            {{
              $t('games.homestead.enhance.target', {
                n: entry.row.enhance + 1,
                from: entry.row.multiplierBp / 10000,
                to: entry.row.nextMultiplierBp / 10000,
              })
            }}
          </p>
          <p v-if="entry.row.enhanceLackText" class="hs-short">{{ $t('games.homestead.costLack', { list: entry.row.enhanceLackText }) }}</p>
          <label v-if="entry.row.enhanceRate > 0 && entry.row.enhanceRate < 10000">
            <input type="checkbox" :checked="isCharm(charmId)" :disabled="busy || !charmQty" @change="toggleCharm(charmId)" />
            {{ $t('games.homestead.enhance.charmHint', { n: charmQty }) }}
          </label>
          <label v-if="isCharm(charmId) && cost">
            {{ $t('games.homestead.enhance.protectFrom') }}
            <select v-model="minProtectLevel" :disabled="busy">
              <option v-for="n in (entry.tool ? entry.row.maxEnhance : entry.row.max) + 1" :key="n" :value="n - 1">+{{ n - 1 }}</option>
            </select>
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
            <button class="hs-card-go" :disabled="busy || !entry.row.canEnhance || !protectionReady" @click="attempt">
              {{ $t('games.homestead.serviceJob.enhanceStart', { eta: serviceEtaText('ENHANCE', entry.row.tier, 1) }) }}
            </button>
            <button
              v-if="entry.row.wornDown"
              class="hs-mini"
              :disabled="busy || !entry.row.canRepair"
              @click="entry.tool ? repairTool(entry.row) : repairGear(entry.row)"
            >
              {{ $t('games.homestead.enhance.repair') }} · {{ entry.row.repairHint }}
            </button>
          </div>
        </template>
        <template v-else>
          <p v-if="entry.row.pending" role="status">{{ entry.row.pending }}</p>
          <p v-if="entry.row.eta">{{ t('games.homestead.workshop.perItem', { eta: entry.row.eta }) }}</p>
          <p v-if="entry.row.gate">{{ entry.row.gate }}</p>
          <p v-if="entry.row.lackText" class="hs-short">{{ t('games.homestead.costLack', { list: entry.row.lackText }) }}</p>
          <p v-if="entry.row.skillGate" :class="{ 'hs-short': !entry.row.levelOk }">{{ entry.row.skillGate }}</p>
          <label v-if="!entry.tool && !entry.row.pending && entry.row.maxQty > 1">
            {{ t('games.homestead.workshop.qtyLabel') }}
            <input v-model.number="craftQty" type="number" min="1" :max="entry.row.maxQty" :disabled="busy" />
          </label>
          <p v-if="!entry.tool && entry.row.perMs && craftCount > 1">
            {{ t('games.homestead.workshop.batchEta', { n: craftCount, eta: etaText(entry.row.perMs * craftCount) }) }}
          </p>
          <button
            class="hs-card-go"
            :disabled="busy || !entry.row.ok"
            @click="entry.tool ? craftTool(entry.row.code) : craftGear(entry.row.code, false, craftCount)"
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
              @click="entry.tool ? craftTool(entry.row.code, true) : craftGear(entry.row.code, true, craftCount)"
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
import ItemPicker from './ItemPicker.vue'
import CarryTiers from './CarryTiers.vue'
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
  serviceEtaText: Function,
  etaText: Function,
  // 强化页预选实例(任务装备条跳过来时带的那件)
  focus: { type: [Number, String], default: 0 },
})
defineEmits(['inspect'])
const { t, te } = useI18n()
/** 装备工艺档位名(T1 学徒…T9 宗师),档位只可能是 1/3/5/7/9 */
const bandName = (tier) => {
  const key = 'games.homestead.workshop.gearBand.T' + tier
  return te(key) ? t(key) : ''
}
// 工具与装备分开列,同一门手艺里两样都可能造;分组后按组各自成网格
// 强化页只给「还能动手」的:没到顶或磨损失修
const canEnhance = (row, tool) => (tool ? row.enhance < row.maxEnhance : row.enhance < row.max) || row.wornDown > 0
const toolEntries = computed(() =>
  props.tools
    .filter((row) => !props.enhancing || canEnhance(row, true))
    .map((row) => ({
      key: row.code,
      name: row.name,
      badge: props.enhancing ? '+' + row.enhance : t('games.homestead.toolTier', { n: row.tier, max: row.max }),
      row,
      tool: true,
    })),
)
const gearEntries = computed(() =>
  props.gear
    .filter((row) => !props.enhancing || canEnhance(row, false))
    .map((row) => ({
      key: row.id ?? row.code,
      name: row.name,
      badge: props.enhancing ? '+' + row.enhance : t('games.homestead.level', { n: row.requireLevel }),
      row,
      tool: false,
    })),
)
const entries = computed(() => [...toolEntries.value, ...gearEntries.value])
const chosen = ref(null)
// 任务装备条点「强化」过来时预选那件(列表里没有就保持原状)
watch(
  () => props.focus,
  (id) => {
    if (id && entries.value.some((r) => String(r.key) === String(id))) chosen.value = id
  },
  { immediate: true },
)
const entry = computed(
  () => entries.value.find((r) => String(r.key) === String(chosen.value)) || (props.enhancing ? null : entries.value[0]),
)
// 装备打造可一次排多件:件数默认 1,切换蓝本时归位;上限由铜板与材料共同封顶
const craftQty = ref(1)
const craftCount = computed(() => {
  const max = Number(entry.value?.row?.maxQty) || 1
  const n = Math.floor(Number(craftQty.value) || 1)
  return Math.min(max, Math.max(1, n))
})
watch(
  () => entry.value?.key,
  () => {
    craftQty.value = 1
  },
)
const pickerGroups = computed(() =>
  [
    {
      key: 'TOOL',
      name: t('games.homestead.category.TOOL'),
      rows: toolEntries.value.map((row) => ({ key: String(row.key), label: `${row.name} · +${row.row.enhance}` })),
    },
    {
      key: 'GEAR',
      name: t('games.homestead.category.GEAR'),
      rows: gearEntries.value.map((row) => ({ key: String(row.key), label: `${row.name} · +${row.row.enhance}` })),
    },
  ].filter((group) => group.rows.length),
)
const cost = computed(() => (props.enhancing ? entry.value?.row.enhanceCost : entry.value?.row.craftCost))
const charmId = computed(() => (entry.value?.tool ? 'TOOL:' + entry.value.row.code : entry.value?.row.id))
const minProtectLevel = ref(0)
const choices = ref(['', '', ''])
watch(charmId, () => (choices.value = ['', '', '']))
const showProtection = computed(
  () =>
    entry.value?.row.enhanceRate > 0 &&
    entry.value.row.enhanceRate < 10000 &&
    !(props.charmQty && props.isCharm(charmId.value) && entry.value.row.enhance >= minProtectLevel.value) &&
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
// 强化现在是一趟计时工作:点下去只是开工,结果由完成回执统一提示,这里只管把保护料选完清掉
async function attempt() {
  const { tool, row } = entry.value
  const selected = materials.value
  await (tool ? props.enhanceToolRow(row, selected, minProtectLevel.value) : props.enhanceGear(row, selected, minProtectLevel.value))
  choices.value = ['', '', '']
}
</script>
