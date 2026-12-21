<template>
  <section ref="pane" class="wild" :aria-busy="pending" :data-zone="mapId">
    <h2 class="hs-pane-title row">
      <span>{{ t('title') }}</span>
      <em v-if="campaign">{{ t('yourHp', { n: campaign.hp, max: campaign.maxHp }) }}</em>
      <button v-if="last" type="button" class="hs-mini" @click="$emit('report', last.report)">{{ t('recap') }} ↗</button>
    </h2>
    <div v-if="failed" class="row note" role="alert">
      {{ t('failed') }}
      <button type="button" class="hs-mini" :disabled="pending" @click="load">{{ t('retry') }}</button>
    </div>
    <p v-else-if="!wild" class="hs-empty">{{ t('loading') }}</p>
    <template v-if="wild">
      <nav class="tabs" :aria-label="t('title')">
        <button
          v-for="name in ['routes', 'style', 'forge']"
          :key="name"
          type="button"
          :disabled="pending"
          :aria-pressed="tab === name"
          @click="pickTab(name)"
        >
          {{ t(name) }}
        </button>
      </nav>
      <nav v-if="tab !== 'style'" class="choices" :aria-label="t('maps')">
        <button
          v-for="map in wild.maps"
          :key="map.id"
          type="button"
          :disabled="pending"
          :aria-pressed="mapId === map.id"
          @click="openMap(map)"
        >
          <b>{{ local(map) }}</b>
          <small>{{ t('mapClears', { n: Number(map.clearsA > 0) + Number(map.clearsB > 0) }) }}</small>
        </button>
      </nav>
      <p v-if="receipt && tab !== 'forge'" role="status" class="note">{{ receipt.stale ? t('stale') : local(receipt, 'message') }}</p>
      <template v-if="tab === 'routes'">
        <div class="vista" :class="{ plain: textMode }">
          <div v-if="!textMode" class="landscape" :style="wildScene(mapId)" aria-hidden="true"></div>
          <div class="legend">
            <h3>{{ local(region) }}</h3>
            <p>{{ local(region, 'story') }}</p>
          </div>
          <div v-if="!textMode" class="guardian sprite" :style="wildPortrait(region.foes[3].id)" aria-hidden="true"></div>
        </div>
        <div v-if="region.clearsA || region.clearsB" class="ending">
          <b>{{ t('ending') }}</b> {{ local(region, 'cleared') }}
        </div>
        <div v-if="region.trek" class="trek">
          <div class="row">
            <b>{{ t('trek') }} · {{ t('trekCount', { n: region.trek.completed }) }}</b>
            <button type="button" class="hs-mini" :aria-pressed="trekking" :disabled="pending || !region.trek.open" @click="toggleTrek">
              {{ t(!region.trek.open ? 'trekLock' : trekking ? 'normalRun' : 'trekStart', { n: region.trek.stage + 1 }) }}
            </button>
          </div>
          <template v-if="trekking">
            <ol>
              <li v-for="i in 5" :key="i" :aria-current="region.trek.stage === i - 1 ? 'step' : undefined">
                {{ i <= region.trek.stage ? '✓ ' : '' }}{{ t('station' + i) }}
              </li>
            </ol>
            <p>{{ t('trekPlan', { n: region.trek.risks, supply: itemName(region.trek.care) }) }}</p>
            <div class="routes-two">
              <button
                v-for="(row, i) in legs"
                :key="i"
                type="button"
                :aria-pressed="branch === row.side"
                :disabled="pending"
                @click="pickPath(i)"
              >
                <strong>{{ t(i ? 'brave' : 'shelter') }} · {{ local(row.foe) }}</strong>
                <span>{{ t('scale', { n: row.strength, drop: i ? 2 : 1 }) }}</span>
                <span v-if="row.rate" class="ok">{{ t('planRate', { n: row.rate }) }}</span>
                <span v-for="(qty, code) in row.cost" :key="code" :class="{ warning: !enough(row.cost) }" :data-hs-item="code"
                  >{{ itemName(code) }} {{ inventory[code] || 0 }} / {{ qty }}</span
                >
              </button>
            </div>
            <RiverCargo :label="t('cost')" :items="leg.cost" :inventory="inventory" :item-name="itemName" @inspect="openCost" />
            <small>{{ t('trekSpent') }}</small>
          </template>
        </div>
        <p v-if="!trekking">{{ t('choice') }}</p>
        <div v-if="!trekking" class="path">
          <button
            v-for="(row, index) in paths"
            :key="row.side"
            type="button"
            class="fork"
            :disabled="pending"
            :aria-pressed="branch === row.side"
            :class="{ on: branch === row.side }"
            @click="pickPath(index)"
          >
            <span v-if="!textMode" class="sprite" :style="wildPortrait(row.foe.id)" aria-hidden="true"></span>
            <span class="copy">
              <small>{{ row.side }} · {{ row.name }} · {{ row.clears ? t('cleared', { n: row.clears }) : t('fresh') }}</small>
              <b>{{ local(row.foe) }} {{ branch === row.side ? '✓' : '' }}</b>
              <span>{{ t(index ? 'bold' : 'quiet') }}</span>
            </span>
          </button>
          <button
            v-for="i in [2, 3]"
            :key="i"
            type="button"
            class="keep"
            :class="{ selected: focus === i }"
            :disabled="pending"
            :aria-pressed="focus === i"
            @click="focus = i"
          >
            <small>{{ t(i === 2 ? 'elite' : 'boss') }}</small>
            <span v-if="!textMode" class="sprite" :style="wildPortrait(region.foes[i].id)" aria-hidden="true"></span>
            <b>{{ local(region.foes[i]) }}</b>
          </button>
        </div>
        <div class="intel">
          <div class="row">
            <b>{{ local(foe) }}</b>
            <small
              >{{ t(trekking ? 'baseHp' : 'hp', { n: foe.hp }) }} · {{ t('power', { n: foe.power }) }} ·
              {{ t('slain', { n: foe.defeats }) }}</small
            >
          </div>
          <p>{{ local(foe, 'mechanic') }}</p>
          <EnemyProfile :battle="wildBattles?.['WILD_' + foe.id]" />
          <div class="row">
            <button type="button" class="hs-mini loot" :data-hs-item="foe.drop" @click="showSource(foe.drop)">
              <MaterialIcon v-if="!textMode" :code="foe.drop" />{{ t('drop') }} · {{ itemName(foe.drop) }} ×{{
                branch === 'B' && (trekking || focus === 3) ? 2 : 1
              }}
              ↗
            </button>
            <button type="button" class="hs-mini" @click="pickTab('forge')">{{ t('refineLink') }} ↗</button>
            <MonsterDrops
              v-if="manuals.length"
              :rows="manuals"
              compact
              :item-name="itemName"
              :inventory="inventory"
              :learned="campaign?.learnedBooks"
              @inspect="showSource"
            />
          </div>
        </div>
      </template>
      <template v-else-if="tab === 'style'">
        <nav class="choices" :aria-label="t('selectStyle')">
          <button
            v-for="entry in wild.styles"
            :key="entry.code"
            type="button"
            :disabled="pending"
            :aria-pressed="school === entry.code"
            @click="pickStyle(entry)"
          >
            <b>{{ local(entry) }}</b>
            <small>{{ t('styles.' + entry.code) }}</small>
          </button>
        </nav>
        <p>{{ t('scoreInfo') }}</p>
        <div class="requirements">
          <button
            v-for="name in ['gear', 'art']"
            :key="name"
            type="button"
            class="requirement"
            :class="{ ok: style[name + 'Ready'] }"
            @click="visit(name === 'gear' ? 'gear' : 'skills')"
          >
            <small>{{ style[name + 'Ready'] ? '✓' : '○' }} {{ t(name === 'gear' ? 'equipment' : 'skills') }} ↗</small>
            <b>{{ local(style, name) }}</b>
          </button>
          <div class="requirement" :class="{ ok: style.supplyReady }">
            <small>{{ style.supplyReady ? '✓' : '○' }} {{ t('trail') }} · {{ t('needs') }}</small>
            <div class="row">
              <button v-for="code in style.supplySkills" :key="code" type="button" class="hs-mini" @click="visit('trail', code)">
                {{ skillName(code) }} ↗
              </button>
            </div>
          </div>
          <div class="requirement" :class="{ ok: meal }">
            <small>{{ meal ? '✓' : '○' }} {{ t('meal') }} · {{ t('stored', { n: style.stock }) }}</small>
            <b>{{ local(style, 'food') }}</b>
            <p>{{ local(style, 'foodEffect') }}</p>
          </div>
        </div>
        <div class="sheet">
          <div class="row">
            <h3>{{ local(style, 'food') }}</h3>
            <small>{{ t('oneMeal') }}</small>
          </div>
          <RiverCargo :label="t('cost')" :items="style.cost" :inventory="inventory" :item-name="itemName" @inspect="openCost" />
          <details v-if="steps.length && !textMode">
            <summary>{{ $t('games.homestead.materialsPlan.mealPrep', { n: steps.length }) }}</summary>
            <MaterialSteps :steps="steps" :busy="pending" @inspect="showSource" @trace="emit('trace', origin, $event)" />
          </details>
          <div class="row">
            <button class="hs-mini is-main" type="button" :disabled="pending || failed || !enough(style.cost)" @click="act('COOK')">
              {{ t('cook', { n: style.yieldCount }) }}
            </button>
            <small v-if="!enough(style.cost)">{{ t('enough') }}</small>
          </div>
        </div>
      </template>
      <template v-else>
        <nav class="choices bestiary" :aria-label="t('recipes')">
          <button
            v-for="(enemy, i) in region.foes"
            :key="enemy.id"
            type="button"
            :disabled="pending"
            :data-hs-item="enemy.drop"
            :aria-pressed="focus === i"
            @click="pickRecipe(i)"
          >
            <span v-if="!textMode" class="sprite" :style="wildPortrait(enemy.id)" aria-hidden="true"></span>
            <b>{{ local(enemy) }}</b>
            <small>{{ itemName(enemy.drop) }} ×{{ inventory[enemy.drop] || 0 }}</small>
          </button>
        </nav>
        <div class="sheet">
          <div class="row">
            <h3 :data-hs-item="foe.drop">{{ itemName(foe.drop) }} · {{ t('refine') }}</h3>
            <button type="button" class="hs-mini" @click="visit('work', foe.refine.skill)">{{ skillName(foe.refine.skill) }} ↗</button>
          </div>
          <div v-if="wild.refineXp" class="row">
            <label>
              {{ t('batches') }}
              <input
                v-model.number="quantity"
                type="number"
                min="1"
                max="99"
                inputmode="numeric"
                class="refine-count"
                :disabled="pending"
                :aria-invalid="!batch.valid"
                @input="receipt = null"
              />
            </label>
            <button type="button" class="hs-mini" :disabled="pending || !batch.max" @click="fillBatch">
              {{ t('fill', { n: batch.max }) }}
            </button>
          </div>
          <RiverCargo :label="t('cost')" :items="batch.cost" :inventory="inventory" :item-name="itemName" @inspect="openCost" />
          <RiverCargo :label="t('reward')" :items="batch.reward" :item-name="itemName" @inspect="showSource" />
          <div class="row">
            <button class="hs-mini is-main" type="button" :disabled="pending || failed || !batch.ready" @click="act('REFINE')">
              {{ t('refine') }}<template v-if="batch.valid"> ×{{ batch.quantity }}</template>
            </button>
            <small v-if="batch.xp">{{ t('batchXp', { skill: skillName(foe.refine.skill), n: batch.xp }) }}</small>
          </div>
          <small class="refine-status" role="status" :class="{ ok: receipt && !receipt.stale }">
            <template v-if="receipt">{{ receipt.stale ? t('stale') : local(receipt, 'message') }}</template>
            <template v-else-if="!batch.ready">{{ t(batch.valid ? 'enough' : 'batchRange') }}</template>
          </small>
          <details v-if="batch.valid && !batch.ready && steps.length && !textMode">
            <summary>{{ t('prep', { n: steps.length }) }}</summary>
            <MaterialSteps :steps="steps" :busy="pending" @inspect="showSource" @trace="emit('trace', origin, $event)" />
          </details>
        </div>
        <h3>{{ t('patterns') }}</h3>
        <div class="patterns">
          <button
            v-for="bp in patterns"
            :key="bp.code"
            type="button"
            class="pattern"
            :data-hs-item="bp.gear"
            :class="{ ok: bp.learned }"
            @click="visit('blueprint', bp.code)"
          >
            <GearIcon v-if="!textMode" :code="bp.gear" />
            <span class="copy">
              <b>{{ gearName(bp.gear) }} ↗</b>
              <small>{{ bp.learned ? '✓ ' + t('learn') : bp.goal }}</small>
            </span>
          </button>
        </div>
      </template>
      <div v-if="tab !== 'forge'" class="sheet lineup">
        <div class="row">
          <h3>{{ local(style) }}</h3>
          <span v-for="gate in gates" :key="gate.name" class="gate" :class="{ ok: gate.ready }">
            {{ gate.ready ? '✓' : '○' }} {{ t(gate.name) }}
          </span>
          <button v-if="tab === 'routes'" class="hs-mini" type="button" @click="pickTab('style')">{{ t('switch') }} ↗</button>
        </div>
        <div class="row">
          <label>
            <input v-model="packed" type="checkbox" :disabled="pending || !style.stock" />
            {{ t('serving', { food: local(style, 'food') }) }}
          </label>
          <button v-if="!style.stock && tab === 'routes'" class="hs-mini" type="button" @click="pickTab('style')">
            {{ $t('games.homestead.materialsPlan.makeMeal', { food: local(style, 'food') }) }} ↗
          </button>
          <small v-else>{{ style.stock ? t('stored', { n: style.stock }) : t('noMeal') }}</small>
          <small v-if="meal && tab === 'routes'">{{ local(style, 'foodEffect') }}</small>
        </div>
        <div class="row">
          <button type="button" class="hs-mini" @click="visit('trail', supply?.skill || style.supplySkills[0])">
            <template v-if="supply"
              >{{ skillName(supply.skill) }} · {{ t(supply.bossOnly ? 'bossOnly' : 'all') }} ·
              {{ t('stored', { n: supply.charges }) }}</template
            >
            <template v-else>{{ t('noSupply') }}</template> ↗
          </button>
          <small v-if="supply?.charges">
            {{ t(trekking ? 'legSpending' : 'spending', { n: forecast.cost }) }}
            <template v-if="wild.recovery">{{ t('refund') }}</template>
            <template v-if="!style.supplyReady">{{ t('unmatched') }}</template>
          </small>
        </div>
        <div class="predictions">
          <div v-for="wave in forecast.waves" :key="wave.name">
            <b>{{ t(wave.name) }} · {{ t('ready', { n: wave.count }) }}</b>
            <p>{{ local(style.effects[wave.count], 'text') }}</p>
          </div>
        </div>
        <details v-if="tab === 'style'">
          <summary>{{ t('preview') }}</summary>
          <p v-for="(effect, i) in style.effects" :key="i">{{ t('count', { n: i }) }} · {{ local(effect, 'text') }}</p>
        </details>
      </div>
      <template v-if="tab === 'routes'">
        <div class="travel">
          <p>
            <b>{{ t('travel', { n: region.scouts }) }}</b> · {{ t(region.scouts ? 'noteUse' : 'noteAbsent') }}
          </p>
          <div class="row">
            <small>{{ t('travelMore') }}</small>
            <button v-for="spot in region.regions" :key="spot.code" type="button" class="hs-mini" @click="visit('explore', spot.code)">
              {{ local(spot) }} ↗
            </button>
          </div>
        </div>
        <div class="depart row">
          <button
            type="button"
            class="hs-card-go enter"
            :disabled="pending || failed || !!blocked"
            @click="act(trekking ? 'TREK' : 'FIGHT')"
          >
            {{ trekking ? t('advance', { n: region.trek.stage + 1 }) : t('enter', { path: pathName(region, branch) }) }}
          </button>
          <b>{{ t('fee', { n: fee }) }}</b>
          <small v-if="blocked" class="warning">{{ blocked }}</small>
          <small v-if="last">{{
            t('report', {
              map: local(last.map),
              path: last.station
                ? t('station' + last.station) + ' · ' + t(last.side === 'B' ? 'brave' : 'shelter')
                : pathName(last.map, last.side),
            })
          }}</small>
        </div>
      </template>
      <div v-else class="row">
        <button type="button" class="hs-mini" @click="pickTab('routes')">← {{ t('use') }}</button>
      </div>
    </template>
  </section>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import MonsterDrops from './MonsterDrops.vue'
import EnemyProfile from './EnemyProfile.vue'
import { wildDrops } from './monsterDrops'
import MaterialIcon from './MaterialIcon.vue'
import GearIcon from './GearIcon.vue'
import { supplyGoal } from '@/utils/games/homesteadPlan'
import MaterialSteps from './MaterialSteps.vue'
import RiverCargo from './RiverCargo.vue'
import { wildPortrait, wildScene } from './wildArt'
import messages from './wildMessages'
import { trekBlueprintRate, wildRefinePlan } from './wildRefine'

const props = defineProps({
  busy: Boolean,
  findRates: Object,
  index: Array,
  wildBattles: Object,
  inventory: { type: Object, required: true },
  itemName: { type: Function, required: true },
  gearName: { type: Function, required: true },
  skillName: { type: Function, required: true },
  textMode: Boolean,
  initialMap: Number,
  initialEnemy: Number,
  initialStyle: String,
  resume: Object,
  planMaterials: Function,
  coins: Number,
  campaign: { type: Object, required: true },
  resting: Boolean,
  revision: Number,
  trailRevision: Number,
  visitWild: { type: Function, required: true },
})
const emit = defineEmits(['gear', 'skills', 'trail', 'chain', 'blueprint', 'work', 'explore', 'report', 'supply', 'remember', 'trace'])
const { t, locale } = useI18n({ useScope: 'local', messages })
const { t: gameText } = useI18n({ useScope: 'global' })
const local = (row, key = 'name') => (locale.value.startsWith('en') && row[key + 'En']) || row[key]
const enough = (items) => Object.entries(items).every(([code, n]) => (props.inventory[code] || 0) >= n)
const pane = ref(null)
const wild = ref(null)
const loading = ref(false)
const failed = ref(false)
const pending = computed(() => props.busy || loading.value)
const tab = ref('routes')
const mapId = ref(0)
const branch = ref('A')
const focus = ref(0)
const school = ref('')
const packed = ref(false)
const receipt = ref(null)
const quantity = ref(1)
const last = ref(props.resume?.last || null)
const region = computed(() => wild.value.maps.find((m) => m.id === mapId.value))
const trekking = ref(false)
const legs = computed(() =>
  [region.value.trek.safe, region.value.trek.bold].map((l, i) => ({
    ...l,
    side: i ? 'B' : 'A',
    foe: region.value.foes.find((entry) => entry.id === l.foe),
    rate: trekBlueprintRate(l, region.value.blueprints),
  })),
)
const leg = computed(() => (trekking.value ? legs.value[branch.value === 'B' ? 1 : 0] : null))
const fee = computed(() => leg.value?.fee ?? region.value.fee)
const manuals = computed(() => wildDrops(props.index, 'WILD_' + foe.value?.id).slice(1))
const foe = computed(() => (tab.value === 'routes' && leg.value ? leg.value.foe : region.value.foes[focus.value]))
const batch = computed(() => wildRefinePlan(foe.value.refine, props.inventory, quantity.value, wild.value.refineXp?.[foe.value.id]))
function fillBatch() {
  quantity.value = batch.value.max
  receipt.value = null
}
function pickRecipe(index) {
  // 浏览战利品不能改变正在走的稳路、险路或三连战支路。
  focus.value = index
  quantity.value = 1
  receipt.value = null
}
function toggleTrek() {
  trekking.value = !trekking.value
  pickPath(0)
}
const style = computed(() => wild.value.styles.find((s) => s.code === school.value))
const pathName = (map, side) => local(map, side === 'A' ? 'intro' : 'risk')
const paths = computed(() =>
  ['A', 'B'].map((side, i) => ({
    side,
    foe: region.value.foes[i],
    name: pathName(region.value, side),
    clears: region.value['clears' + side],
  })),
)
const meal = computed(() => packed.value && style.value.stock > 0)
const supply = computed(() => wild.value.supply)
// 预估三战连胜时的可用波次。仅战报中的实际消耗入账。
const forecast = computed(() => {
  const pack = supply.value
  let left = pack?.charges || 0
  let wins = pack?.carryWins || 0
  const waves = (trekking.value ? ['thisLeg'] : ['first', 'mid', 'last']).map((name, i) => {
    const used = left > 0 && (!pack.bossOnly || (trekking.value ? region.value.trek.stage === 4 : i === 2))
    if (used) {
      wins++
      if (!wild.value.recovery || wins % 5 !== 0) left--
    }
    const count =
      Number(style.value.gearReady) + Number(style.value.artReady) + Number(meal.value) + Number(used && style.value.supplyReady)
    return { name, count }
  })
  const all = !trekking.value && waves.every((w) => w.count === waves[0].count)
  return { cost: (pack?.charges || 0) - left, waves: all ? [{ name: 'allWaves', count: waves[0].count }] : waves }
})
const gates = computed(() => [
  { name: 'equipment', ready: style.value.gearReady },
  { name: 'skills', ready: style.value.artReady },
  { name: 'meal', ready: meal.value },
  { name: 'trail', ready: style.value.supplyReady },
])
const patterns = computed(() =>
  region.value.blueprints.map((entry, i) => ({
    ...entry,
    goal: [
      i === 3 ? t('both') : t('beat', { foe: local(region.value.foes[i === 2 ? 3 : i]) }),
      props.findRates && t('planRate', { n: (i < 2 ? props.findRates.pattern : props.findRates.special) / 10000 }),
      i === 2 && props.findRates && t('viaElite', { n: props.findRates.pattern / 10000 }),
    ]
      .filter(Boolean)
      .join(' · '),
  })),
)
const blocked = computed(() => {
  if (props.resting) return t('resting')
  if (leg.value && !enough(leg.value.cost)) return t('trekShort')
  if (props.coins < fee.value) return t('short', { n: fee.value - props.coins })
  return ''
})
// 备料、调整配装和补战备都要能回到原路线。只记录界面选择，食盒与战备余量始终读取最新存档。
const origin = computed(() => {
  const focus = {
    tab: tab.value,
    map: mapId.value,
    enemy: foe.value.id,
    quantity: tab.value === 'forge' ? batch.value.quantity : 1,
    branch: branch.value,
    style: school.value,
    trek: trekking.value,
    packed: packed.value,
    last: last.value,
  }
  const name =
    tab.value === 'style'
      ? gameText('games.homestead.materialsPlan.craftMeal', { food: local(style.value, 'food') })
      : gameText('games.homestead.materialsPlan.wildGoal', {
          map: local(region.value),
          route: tab.value === 'forge' ? local(foe.value) : gameText('games.homestead.materialsPlan.path' + branch.value),
        })
  const cost = tab.value === 'style' ? style.value.cost : tab.value === 'forge' ? batch.value.cost : leg.value?.cost
  return supplyGoal('WILD', name, cost, focus)
})
const steps = computed(() => props.planMaterials?.(origin.value.inputs, 1)?.steps || [])
const openCost = (item) => emit('supply', item, origin.value)
const showSource = (item) => emit('chain', item, origin.value)
// 战报和路线共享同一个返程位置。重新进入时仍按最新地图和背包重算所有消耗。
function reportOrigin() {
  const prior = wild.value ? origin.value : null
  return prior && { ...prior, focus: { ...prior.focus, review: true } }
}
defineExpose({ reportOrigin })
function visit(event, value) {
  emit('remember', origin.value)
  emit(event, value)
}
function openMap(map, enemy) {
  trekking.value = !!(map.trek?.open && map.trek.stage && enemy == null)
  mapId.value = map.id
  quantity.value = 1
  const index = map.foes.findIndex((entry) => entry.id === enemy)
  branch.value = (index < 0 && map.clearsA && !map.clearsB) || index === 1 ? 'B' : 'A'
  focus.value = index >= 0 ? index : branch.value === 'B' ? 1 : 0
  receipt.value = null
}
function returnTop() {
  const container = pane.value?.closest('.hs-main')
  if (container) container.scrollTop = 0
}
function pickTab(next) {
  if (next === 'forge' && leg.value) pickRecipe(region.value.foes.indexOf(leg.value.foe))
  if (next === 'routes' && tab.value === 'forge') focus.value = branch.value === 'B' ? 1 : 0
  tab.value = next
  receipt.value = null
  returnTop()
}
function pickStyle(entry) {
  if (entry.code === school.value) return
  school.value = entry.code
  packed.value = false
  receipt.value = null
}
function pickPath(index) {
  focus.value = index
  branch.value = paths.value[index].side
  receipt.value = null
}
function sync(data) {
  const first = !wild.value
  wild.value = data
  if (first) {
    const initial =
      data.maps.find((m) => m.foes.some((entry) => entry.id === props.initialEnemy)) ||
      data.maps.find((m) => m.id === props.initialMap) ||
      data.maps[0]
    openMap(initial, props.initialEnemy)
    const fit = (s) => Number(s.gearReady) + Number(s.artReady) + Number(s.supplyReady)
    const requested = data.styles.find((s) => s.code === props.initialStyle)
    if (requested) tab.value = 'style'
    const resume = props.resume
    if (resume?.map === initial.id && requested) {
      branch.value = resume.branch === 'B' ? 'B' : 'A'
      trekking.value = !!(resume.trek && initial.trek?.open)
      packed.value = !!(resume.packed && requested.stock)
      if (['routes', 'style', 'forge'].includes(resume.tab)) tab.value = resume.tab
      if (tab.value === 'forge' && data.refineXp) quantity.value = resume.quantity ?? 1
    }
    school.value = requested?.code ?? data.styles.reduce((best, row) => (fit(row) > fit(best) ? row : best)).code
  }
  if (!style.value.stock) packed.value = false
}
async function load() {
  if (loading.value) return
  const revision = props.revision
  const trailRevision = props.trailRevision
  loading.value = true
  failed.value = false
  try {
    const data = await props.visitWild()
    if (data) sync(data)
    else failed.value = true
  } catch {
    failed.value = true
  } finally {
    loading.value = false
    if (!failed.value && ((props.revision !== revision && props.revision > wild.value.version) || props.trailRevision !== trailRevision))
      load()
  }
}
onMounted(load)
watch([() => props.revision, () => props.trailRevision], ([revision, trail], [, oldTrail]) => {
  if (wild.value && (revision > wild.value.version || trail !== oldTrail)) load()
})
async function act(action) {
  if (pending.value || failed.value || (action === 'REFINE' && !batch.value.ready)) return
  loading.value = true
  receipt.value = null
  const station = action === 'TREK' ? region.value.trek.stage + 1 : 0
  const request = {
    action,
    target: ['FIGHT', 'TREK'].includes(action) ? String(mapId.value) : action === 'COOK' ? school.value : String(foe.value.id),
    style: school.value,
    branch: branch.value,
    meal: meal.value,
    version: wild.value.version,
    sequence: props.campaign.seq,
    ...(action === 'REFINE' && wild.value.refineXp ? { quantity: batch.value.quantity } : {}),
  }
  try {
    const res = await props.visitWild(request)
    if (!res?.wild) {
      failed.value = true
      return
    }
    sync(res.wild)
    if (['FIGHT', 'TREK'].includes(action) && res.battleReport) {
      last.value = { report: res.battleReport, map: region.value, side: request.branch, station }
    }
    receipt.value = res.wildReceipt || (!res.battleReport ? { stale: true } : null)
  } catch {
    failed.value = true
  } finally {
    loading.value = false
    if (action !== 'REFINE') returnTop()
    if (!failed.value && props.revision > wild.value.version) load()
  }
}
</script>

<style scoped>
.refine-count {
  width: 5em;
  min-height: 32px;
  padding: 4px 8px;
  color: var(--color-text);
  background: var(--color-card);
  border: 1px solid var(--hs-line);
  border-radius: 6px;
  font: inherit;
}
.refine-status {
  min-height: 1.55em;
}
.sheet summary {
  padding-block: 5px;
  color: var(--gs-accent);
  cursor: pointer;
}
.trek {
  background: var(--hs-paper);
  border: 1px solid var(--hs-line);
  border-radius: var(--hs-radius);
  padding: 10px 12px;
  display: grid;
  gap: 8px;
  overflow-wrap: anywhere;
}
.trek ol,
.routes-two {
  display: grid;
  list-style: none;
  padding: 0;
  gap: 6px;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  margin: 0;
  text-align: center;
}
.trek li {
  padding: 6px 1px;
  font-size: 12px;
  border-bottom: 2px solid var(--hs-line);
}
.trek li[aria-current] {
  background: var(--ink);
  color: var(--color-card);
  border-radius: 4px;
}
.routes-two {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.routes-two button {
  cursor: pointer;
  display: grid;
  gap: 4px;
  padding: 8px;
  text-align: left;
  background: transparent;
  color: inherit;
  font: inherit;
  border: 1px solid var(--hs-line);
  border-radius: 6px;
}
.routes-two [aria-pressed='true'] {
  border-color: var(--hue);
  box-shadow: inset 0 0 0 1px var(--hue);
}

.wild {
  --hue: var(--tier-3);
  --ink: color-mix(in srgb, var(--hue) 45%, var(--color-text));
  --wash: color-mix(in srgb, var(--hue) 13%, var(--color-card));
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  flex: none;
  container-type: inline-size;
  min-width: 0;
  gap: 12px;
  color: var(--color-text);
  font-size: 13px;
  line-height: 1.55;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
.wild[data-zone='1'] {
  --hue: var(--tier-7);
}
.wild[data-zone='2'] {
  --hue: var(--tier-4);
}
.wild[data-zone='3'] {
  --hue: var(--tier-5);
}
.wild p,
.wild h3 {
  margin: 0;
}
.wild h3 {
  font-size: 16px;
  color: var(--hs-wood-ink);
}
.wild .hs-pane-title {
  justify-content: flex-start;
  margin-bottom: 0;
}
.wild .hs-pane-title em {
  margin-left: auto;
}
.wild small {
  font-size: 12px;
  color: var(--color-text-secondary);
}
:where(.wild) button {
  min-width: 0;
  max-width: 100%;
  cursor: pointer;
  background: none;
  border: none;
  color: inherit;
  font: inherit;
}
.wild button:disabled {
  cursor: default;
}
.wild :is(.hs-mini, .hs-card-go) {
  min-height: 32px;
  height: auto;
  padding: 6px 12px;
  white-space: normal;
}
.wild :is(.hs-mini, .hs-card-go):disabled {
  opacity: 0.52;
}
.wild .hs-card-go {
  min-height: 36px;
}
.wild .ok,
.wild .ok small {
  color: var(--color-income);
}
.wild .warning {
  color: var(--color-expense);
}
.row,
.tabs,
.loot,
.wild label,
.pattern,
.fork,
.keep {
  display: flex;
  align-items: center;
  gap: 8px;
}
.row,
.tabs,
.loot {
  flex-wrap: wrap;
}
.tabs {
  gap: 4px 14px;
  border-bottom: 1px solid var(--hs-line);
}
.tabs button {
  padding: 3px 4px 9px;
  border-bottom: 3px solid transparent;
  color: var(--color-text-secondary);
}
.tabs button[aria-pressed='true'] {
  font-weight: 700;
  color: var(--ink);
  border-color: var(--hue);
}
.choices,
.requirements,
.patterns,
.predictions {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}
.choices button,
.fork,
.keep,
.requirement,
.pattern,
.sheet,
.intel {
  border-radius: var(--hs-radius);
  border: 1px solid var(--hs-line);
  background: var(--hs-grain), var(--hs-paper);
  box-shadow: var(--hs-inset);
  padding: 10px 12px;
}
.choices button {
  padding: 7px;
  display: grid;
  place-items: center;
  gap: 2px;
  align-content: center;
}
.choices button[aria-pressed='true'],
.fork.on,
.keep.selected {
  color: var(--ink);
  background: var(--hs-grain), var(--wash);
  border-color: var(--hue);
  box-shadow:
    var(--hs-inset),
    inset 0 -3px var(--hue);
}
.choices button:hover:enabled,
.fork:hover:enabled,
.keep:hover:enabled,
.pattern:hover,
.requirement:is(button):hover {
  border-color: var(--hue);
  color: var(--ink);
}
.vista {
  position: relative;
  border-radius: var(--hs-radius);
  border: 1px solid var(--hs-line);
  overflow: hidden;
  box-shadow: var(--hs-lift);
  background: var(--hs-paper);
}
.landscape {
  aspect-ratio: 4/1;
  background-repeat: no-repeat;
}
.legend {
  padding: 14px;
  text-wrap: balance;
}
.legend h3 {
  font-size: 21px;
  letter-spacing: 0.04em;
}
.vista:not(.plain) .legend {
  position: absolute;
  inset: 0;
  display: flex;
  justify-content: center;
  flex-direction: column;
  background: linear-gradient(90deg, var(--overlay-scrim-strong) 0%, var(--overlay-scrim) 55%, transparent 80%);
  color: white;
  padding-inline: 4% 45%;
  text-shadow: 0 1px 3px var(--overlay-scrim-strong);
}
.vista:not(.plain) h3 {
  color: inherit;
  font-size: clamp(20px, 3.8cqi, 32px);
  margin-bottom: 5px;
}
.sprite {
  display: block;
  flex: none;
  width: clamp(50px, 8cqi, 93px);
  aspect-ratio: 1;
  background-repeat: no-repeat;
  filter: drop-shadow(0 4px 4px rgba(var(--color-brand-rgb), 0.2));
}
.guardian {
  position: absolute;
  right: 4%;
  bottom: 2%;
  width: 24%;
  filter: drop-shadow(0 5px 8px var(--overlay-scrim));
}
.note,
.ending,
.travel {
  padding: 10px 12px;
  border-left: 3px solid var(--hue);
  background: var(--wash);
  color: var(--ink);
}
.ending b {
  margin-right: 8px;
}
.path {
  display: grid;
  grid-template-columns: minmax(0, 1.8fr) repeat(2, minmax(0, 1fr));
  column-gap: clamp(14px, 3cqi, 34px);
  row-gap: 8px;
}
.fork {
  grid-column: 1;
  position: relative;
  text-align: left;
}
.copy,
.requirement,
.intel,
.sheet,
.travel {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 5px;
  min-width: 0;
}
.copy b,
.keep b {
  font-size: 15px;
}
.copy span {
  font-size: 12px;
}
.keep {
  position: relative;
  flex-direction: column;
  justify-content: center;
  grid-row: 1/3;
}
.keep:nth-child(3) {
  grid-column: 2;
}
.keep:nth-child(4) {
  grid-column: 3;
}
.keep .sprite {
  width: min(86%, 120px);
}
.fork::after,
.keep::before {
  content: '';
  position: absolute;
  pointer-events: none;
  top: 50%;
  border-top: 2px dotted var(--hs-line);
  width: calc(clamp(14px, 3cqi, 34px) / 2);
}
.fork::after {
  left: 100%;
  height: calc(50% + 5px);
  border-right: 2px dotted var(--hs-line);
  border-top-right-radius: 12px;
}
.fork:nth-child(2)::after {
  transform: scaleY(-1);
  top: auto;
  bottom: 50%;
}
.fork.on::after,
.keep::before {
  border-color: var(--hue);
}
.keep::before {
  right: 100%;
}
.keep:last-child::before {
  width: clamp(14px, 3cqi, 34px);
}
.intel,
.sheet {
  gap: 10px;
  padding: 14px;
}
.intel {
  margin-top: -4px;
}
.requirements,
.patterns {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.requirement {
  text-align: left;
  align-content: start;
}
.requirement.ok,
.pattern.ok {
  background: var(--leaf-wash);
}
.pattern .gear-icon {
  font-size: 29px;
}
.predictions {
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 160px), 1fr));
  background: var(--wash);
  padding: 10px 12px;
  color: var(--ink);
  border-radius: 9px;
}
.gate {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.wild label,
.wild summary {
  cursor: pointer;
}
.wild input {
  accent-color: var(--hue);
  width: 16px;
  height: 16px;
  flex: none;
}
.lineup details p {
  margin: 5px 0;
}
.depart {
  border: 1px solid var(--hs-line);
  border-radius: var(--hs-radius);
  padding: 10px;
  background: var(--hs-grain), var(--hs-wood);
  box-shadow: var(--hs-lift);
}
@media (min-height: 580px) {
  .depart {
    position: sticky;
    bottom: 0;
  }
}
@container (max-width:680px) {
  .choices {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 5px;
  }
  .choices:not(.bestiary) button {
    display: flex;
    justify-content: center;
    flex-wrap: wrap;
    gap: 4px 8px;
    padding: 6px;
  }
  .vista:not(.plain) .legend {
    position: static;
    background: none;
    text-shadow: none;
    color: var(--color-text);
    padding: 10px 12px;
  }
  .vista:not(.plain) .legend h3 {
    font-size: 16px;
    margin-bottom: 2px;
    color: var(--ink);
  }
  .guardian {
    top: 0;
    bottom: auto;
  }
  .path {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 8px;
  }
  .fork,
  .keep {
    grid-column: auto;
    grid-row: auto;
    flex-direction: column;
    justify-content: flex-start;
    align-items: center;
    text-align: center;
    padding: 8px 6px;
  }
  .keep:nth-child(3),
  .keep:nth-child(4) {
    grid-column: auto;
  }
  .fork::after,
  .keep::before {
    display: none;
  }
  .path .sprite {
    width: 68px;
  }
  .keep small {
    order: 1;
  }
  .keep b {
    order: 2;
  }
  .copy {
    gap: 2px;
  }
  .copy b,
  .keep b {
    font-size: 13px;
  }
  .tabs {
    gap: 2px 6px;
  }
  .tabs button {
    padding: 4px 2px 7px;
    font-size: 12px;
  }
}
@container (max-width:430px) {
  .requirements,
  .patterns {
    grid-template-columns: minmax(0, 1fr);
  }
  .path .sprite {
    width: 54px;
  }
  .intel,
  .sheet,
  .travel,
  .requirement {
    padding: 10px;
  }
  .row {
    gap: 6px;
  }
}
</style>
