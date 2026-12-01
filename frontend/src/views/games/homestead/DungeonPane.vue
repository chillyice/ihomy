<template>
  <section v-if="region" class="arena">
    <ProfessionSheet
      v-if="professions?.rows?.length"
      :professions="professions"
      :schools="schoolRows"
      :skill-name="skillName"
      :focus="focusProfession"
      @clear-focus="$emit('clear-focus')"
    />
    <nav class="arena-tabs">
      <button
        v-for="key in TABS"
        :key="key"
        type="button"
        class="arena-tab"
        :class="{ on: tab === key }"
        :disabled="running"
        @click="switchTab(key)"
      >
        {{ $t('games.homestead.battle.tabs.' + key.toLowerCase()) }}
      </button>
    </nav>

    <template v-if="tab === 'FIELD'">
      <header class="hs-inspector">
        <b>{{ $t('games.homestead.arena.health', { hp: campaign.hp, max: campaign.maxHp }) }}</b>
        <progress :value="campaign.hp" :max="campaign.maxHp" :aria-label="$t('games.homestead.arena.hp')" />
        <p v-if="campaign.stats">
          {{ styleName(attackStyle) }} ·
          {{
            $t('games.homestead.arena.stats', {
              attack: campaign.attack?.[region.skill],
              speed: +(campaign.stats.speedBp / 10000).toFixed(2),
              crit: (professions?.derived?.critBp ?? campaign.stats.critBp) / 100,
              hit: campaign.stats.hitBonusBp / 100,
            })
          }}
        </p>
        <p v-if="campaign.stats">
          {{
            $t('games.homestead.arena.protection', {
              evade: campaign.stats.evadeBp / 100,
              armor: campaign.stats.physicalResistBp / 100,
              ward: campaign.stats.magicResistBp / 100,
            })
          }}
        </p>
        <p v-if="remaining(campaign.reviveAt)">{{ $t('games.homestead.arena.revive', { s: remaining(campaign.reviveAt) }) }}</p>
      </header>

      <article v-if="phase === 'PREP'" class="arena-prep">
        <nav class="arena-destinations" :aria-label="$t('games.homestead.arena.chooseMap')">
          <button
            v-for="map in dungeons"
            :key="map.code"
            type="button"
            class="hs-filter-chip"
            :aria-pressed="selected === map.code"
            :class="{ 'is-on': selected === map.code }"
            @click="selectMap(map.code)"
          >
            {{ map.rank }} · {{ map.label }}
          </button>
          <button
            type="button"
            class="hs-filter-chip"
            :class="{ 'is-on': selected === 'DEEP' }"
            :aria-pressed="selected === 'DEEP'"
            @click="selectMap('DEEP')"
          >
            {{ $t('games.homestead.arena.modes.deep') }}
          </button>
        </nav>
        <div class="hs-bench">
          <ItemTiles :rows="tiles" :selected="chosen" :label="$t('games.homestead.arena.opponent')" @select="chosen = $event.code" />
          <div class="hs-inspector">
            <h3>{{ mode === 'ONE' ? monsterName(chosen) : region.label }}</h3>
            <p>{{ $t('games.homestead.arena.modeRule.' + mode.toLowerCase(), { fee }) }}</p>
            <p v-if="multipliers">{{ $t('games.homestead.preparation.multipliers', multipliers) }}</p>
            <p class="arena-note">{{ $t('games.homestead.arena.prepGear', { style: styleName(attackStyle) }) }}</p>
            <details class="arena-block">
              <summary>{{ $t('games.homestead.arena.prepCarry') }}</summary>
              <CarryDock
                v-if="carryBags.length"
                :bags="carryBags"
                :carryables="carryables"
                :auto-used-text="carryAutoText"
                :busy="busy"
                @pack="packCarry"
                @unpack="unpackCarry"
                @use="useCarry"
              />
              <p v-else class="arena-note">{{ $t('games.homestead.arena.prepCarryEmpty') }}</p>
            </details>
            <details v-if="prepRow" class="arena-block">
              <summary>{{ $t('games.homestead.arena.prepSkills', { school: skillName(region.skill) }) }}</summary>
              <CombatSlotEditor
                :row="prepRow"
                :title="skillName(region.skill)"
                :draft="draft[prepRow.school]"
                :saved="saved[prepRow.school]"
                :max-slots="combatSkills?.maxSlots || 5"
                :max-level="combatSkills?.maxLevel || 1"
                :skill-title-of="skillTitleOf"
                :busy="busy"
                @move="(i, step) => move(prepRow.school, i, step)"
                @remove="(i) => removeSlot(prepRow.school, i)"
                @toggle="(one) => toggle(prepRow, one)"
                @save="saveSlots(prepRow.school, $event)"
                @reset="resetSlots(prepRow.school)"
                @learn="(code) => learnCombatSkill?.(code)"
              />
            </details>

            <label v-if="mode !== 'ONE'"
              >{{ $t('games.homestead.preparation.opponents') }}
              <select v-model="inspectedMonster">
                <option v-for="code in routeMonsters" :key="code" :value="code">{{ monsterName(code) }}</option>
              </select>
            </label>
            <template v-if="action">
              <p>{{ $t('games.homestead.enemyMove', { style: styleName(action.battle.move) }) }}</p>
              <table class="arena-table">
                <thead>
                  <tr>
                    <th v-for="key in ['style', 'hit', 'evade', 'resist']" :key="key">{{ $t('games.homestead.defenseColumns.' + key) }}</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="row in defenses" :key="row.type">
                    <th>{{ styleName(row.type) }}{{ row.equipped ? ' ✓' : '' }}</th>
                    <td>{{ row.hitBp / 100 }}%</td>
                    <td>{{ row.dodgeBp / 100 }}%</td>
                    <td>{{ row.resistBp / 100 }}%</td>
                  </tr>
                </tbody>
              </table>
              <div class="hs-recipe-line">
                <strong>{{ $t('games.homestead.workshop.outputs') }}</strong>
                <button v-for="item in drops" :key="item" type="button" class="hs-mini" @click="$emit('inspect', item)">
                  {{ itemName(item) }}
                </button>
              </div>
            </template>

            <label
              >{{ $t('games.homestead.preparation.difficulty') }}
              <select v-model="difficulty">
                <option v-for="key in ['NORMAL', 'HARD', 'NIGHTMARE']" :key="key" :value="key">
                  {{ $t('games.homestead.preparation.' + key) }}
                </option>
              </select>
            </label>
            <label
              >{{ $t('games.homestead.queue.times') }}
              <input
                v-model="runTimes"
                type="number"
                min="1"
                max="9999"
                step="1"
                inputmode="numeric"
                :placeholder="$t('games.homestead.queue.timesHint')"
              />
            </label>
            <LoadoutSelect v-model="loadoutIndex" :loadouts="loadouts" />
            <div class="arena-start">
              <button v-if="mode === 'ONE'" type="button" class="hs-card-go" :disabled="blocked" @click="begin()">
                {{ $t('games.homestead.arena.startOne', { name: monsterName(chosen) }) }}
              </button>
              <button v-else type="button" class="hs-card-go" :disabled="blocked || coins < fee" @click="begin()">
                {{ mode === 'DEEP' ? $t('games.homestead.arena.startDeep', { fee }) : $t('games.homestead.arena.startRun', { fee }) }}
              </button>
            </div>
            <p v-if="mode !== 'ONE' && coins < fee" class="arena-note">{{ $t('games.homestead.arena.feeShort') }}</p>
            <p v-if="serviceJob" class="arena-note">{{ $t('games.homestead.arena.serviceBusy') }}</p>
            <p v-else-if="currentAction" class="arena-note">{{ $t('games.homestead.arena.idleStop') }}</p>
          </div>
        </div>
      </article>

      <!-- 开打:加载几秒 → 逐轮战斗 → 每轮间隔 1 秒 → 自动下一轮 / 随时终止 -->
      <article v-else class="hs-inspector arena-session" aria-live="polite">
        <header class="arena-session-head">
          <b>{{ $t('games.homestead.arena.roundN', { n: phase === 'END' ? session.rounds : session.rounds + 1 }) }}</b>
          <em>{{ tally }}</em>
        </header>
        <div v-if="phase === 'LOADING'" class="arena-loading" role="status">
          <div class="arena-load"><i :style="{ width: loadPct + '%' }" /></div>
          <p>{{ $t('games.homestead.arena.loading') }}</p>
        </div>
        <BattleStage
          v-else-if="phase === 'FIGHT' && lastBattle"
          :battle="lastBattle"
          :table="battleTable"
          :name-of="monsterName"
          :locale="locale"
          @done="onStageDone"
        />
        <p v-else-if="phase === 'GAP'" class="arena-gap" role="status">
          {{ $t('games.homestead.arena.nextIn', { s: gapLeft }) }}
        </p>
        <template v-else>
          <p>{{ endText }}</p>
          <div v-if="lootRows.length" class="hs-recipe-line">
            <strong>{{ $t('games.homestead.arena.loot') }}</strong>
            <button v-for="row in lootRows" :key="row.item" type="button" class="hs-mini" @click="$emit('inspect', row.item)">
              {{ row.name }} ×{{ row.qty }}
            </button>
          </div>
          <button type="button" class="hs-card-go" @click="restart">{{ $t('games.homestead.arena.again') }}</button>
        </template>
        <p v-if="appliedLoadout">{{ $t('games.homestead.preparation.changed', { n: appliedLoadout }) }}</p>
        <ProfessionGains v-if="phase === 'GAP' || phase === 'END'" :gains="roundGains" />
        <button v-if="phase !== 'END'" type="button" class="hs-mini arena-stop" @click="stop()">
          {{ $t('games.homestead.arena.stop') }}
        </button>
      </article>
    </template>

    <template v-else-if="tab === 'STAGE'">
      <BattleStage v-if="lastBattle" :battle="lastBattle" :table="battleTable" :name-of="monsterName" :locale="locale" @done="ackBattle" />
      <p v-else class="hs-inspector">{{ $t('games.homestead.battle.empty') }}</p>
      <ProfessionGains :gains="lastBattle?.professionXp" />
    </template>

    <template v-else-if="tab === 'LOG'">
      <article v-if="campaign.reports?.length" class="hs-inspector">
        <h3>{{ $t('games.homestead.arena.history') }}</h3>
        <details v-for="(report, index) in campaign.reports" :key="report.at + '-' + index" :open="index === 0">
          <summary>
            {{ report.region ? labelOf(report.region) : monsterName(report.target) }} ·
            {{ $t(report.won ? 'games.homestead.arena.win' : 'games.homestead.arena.loss') }} ·
            {{ new Date(report.at).toLocaleTimeString(locale) }}
          </summary>
          <ol>
            <li v-for="(wave, i) in report.waves" :key="i">
              {{ monsterName(wave.monster) }} · <template v-if="wave.result.attackType">{{ styleName(wave.result.attackType) }} · </template
              >{{
                $t('games.homestead.arena.wave', {
                  hp: wave.result.hp,
                  damage: wave.result.damage,
                  taken: wave.result.damageTaken ?? 0,
                  hits: wave.result.hits,
                  misses: wave.result.swings - wave.result.hits,
                  crits: wave.result.crits,
                  meals: wave.result.meals,
                })
              }}
            </li>
          </ol>
          <p>
            {{ $t('games.homestead.preparation.' + (report.difficulty || 'NORMAL')) }}
            <span v-if="report.loadoutApplied"> · {{ $t('games.homestead.preparation.changed', { n: report.loadoutApplied }) }}</span>
          </p>
          <p v-if="report.xp || report.coins">{{ $t('games.homestead.arena.reward', { xp: report.xp, coins: report.coins }) }}</p>
          <ProfessionGains :gains="report.professionXp" />
          <div class="hs-recipe-line">
            <button v-for="(qty, item) in report.loot" :key="item" class="hs-mini" @click="$emit('inspect', item)">
              {{ itemName(item) }} ×{{ qty }}
            </button>
            <b v-if="report.gear">{{ pickName(gearMap[report.gear], locale) }}</b>
          </div>
        </details>
      </article>
      <p v-else class="hs-inspector">{{ $t('games.homestead.battle.noReports') }}</p>
    </template>

    <template v-else-if="tab === 'SKILL'">
      <article v-for="row in schoolRows" :key="row.school" class="hs-inspector">
        <CombatSlotEditor
          :row="row"
          :title="skillName(row.school)"
          :draft="draft[row.school]"
          :saved="saved[row.school]"
          :max-slots="combatSkills?.maxSlots || 5"
          :max-level="combatSkills?.maxLevel || 1"
          :skill-title-of="skillTitleOf"
          :busy="busy"
          @move="(i, step) => move(row.school, i, step)"
          @remove="(i) => removeSlot(row.school, i)"
          @toggle="(one) => toggle(row, one)"
          @save="saveSlots(row.school, $event)"
          @reset="resetSlots(row.school)"
          @learn="(code) => learnCombatSkill?.(code)"
        />
      </article>
    </template>
  </section>
</template>
<script setup>
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { battleDefenses, pickName } from '@/utils/games/homestead.js'
import BattleStage from './BattleStage.vue'
import ItemTiles from './ItemTiles.vue'
import LoadoutSelect from './LoadoutSelect.vue'
import ProfessionSheet from './ProfessionSheet.vue'
import ProfessionGains from './ProfessionGains.vue'
import CarryDock from '@/components/games/CarryDock.vue'
import CombatSlotEditor from './CombatSlotEditor.vue'
const props = defineProps({
  campaign: Object,
  loadouts: Array,
  professions: Object,
  focusProfession: String,
  dungeons: Array,
  difficulties: { type: Array, default: () => [] },
  deepDungeons: { type: Array, default: () => [] },
  /** 从左侧流派点进来时,先把该流派的地图选上 */
  focusSchool: { type: String, default: '' },
  arenaClock: Number,
  runDungeon: Function,
  actionMap: Object,
  gearMap: Object,
  attackStyle: String,
  coins: Number,
  busy: Boolean,
  itemName: Function,
  serviceJob: Object,
  currentAction: Object,
  // 战斗回放与主动技能栏(useHomestead 派生)
  battle: Object,
  battleTable: Object,
  combatSkills: Object,
  skillName: Function,
  tab: { type: String, default: 'FIELD' },
  ackBattle: Function,
  saveCombatSlots: Function,
  learnCombatSkill: Function,
  // 备战用的随身行囊(与装备页同一套意图)
  carryBags: { type: Array, default: () => [] },
  carryables: { type: Array, default: () => [] },
  carryAutoText: { type: String, default: '' },
  packCarry: Function,
  unpackCarry: Function,
  useCarry: Function,
})
const emit = defineEmits(['inspect', 'update:tab', 'clear-focus'])
const { t, locale } = useI18n()
const TABS = ['FIELD', 'STAGE', 'LOG', 'SKILL']
const selected = ref(props.dungeons?.[0]?.code || 'HUNT_1')
const chosen = ref('')
const difficulty = ref('NORMAL')
const runTimes = ref('')
const loadoutIndex = ref(null)
const region = computed(() =>
  selected.value === 'DEEP'
    ? props.deepDungeons.find((r) => r.code === chosen.value) || props.deepDungeons[0]
    : props.dungeons.find((r) => r.code === selected.value) || props.dungeons[0],
)
const mode = computed(() => (selected.value === 'DEEP' ? 'DEEP' : chosen.value === 'REGION' ? 'REGION' : 'ONE'))
const tiles = computed(() =>
  selected.value === 'DEEP'
    ? props.deepDungeons.map((map) => ({ code: map.code, name: map.label, badge: map.rank }))
    : [...(region.value?.monsters || []), region.value?.boss]
        .filter(Boolean)
        .map((code) => ({
          code,
          name: monsterName(code),
          badge: code === region.value.boss ? t('games.homestead.battleKind.BOSS') : null,
        }))
        .concat([{ code: 'REGION', name: t('games.homestead.arena.regionBadge'), accent: true }]),
)
function selectMap(code) {
  selected.value = code
  chosen.value = code === 'DEEP' ? props.deepDungeons[0]?.code : region.value?.monsters[0]
}
const feeOf = (map) => (map ? Number(map.entryFee) || 15 * map.tier ** 2 * (map.deep ? 3 : 1) : 0)
/** 战报里的地图码可能是原图也可能是副本,两组都查 */
const labelOf = (code) => ([...(props.dungeons || []), ...(props.deepDungeons || [])].find((r) => r.code === code) || {}).label || code
watch(
  () => props.focusSchool,
  (school) => {
    if (!school) return
    const first = (props.dungeons || []).find((r) => r.skill === school)
    if (first) selectMap(first.code)
  },
  { immediate: true },
)
watch(
  () => region.value?.code,
  () => {
    if (!chosen.value) selectMap(selected.value)
  },
  { immediate: true },
)
const routeMonsters = computed(() => [...(region.value?.monsters || []), region.value?.boss].filter(Boolean))
const inspectedMonster = ref('')
watch(
  routeMonsters,
  (codes) => {
    if (!codes.includes(inspectedMonster.value)) inspectedMonster.value = codes[0] || ''
  },
  { immediate: true },
)
const action = computed(() => props.actionMap[mode.value === 'ONE' ? chosen.value : inspectedMonster.value])
const monsterName = (code) => pickName(props.actionMap[code]?.battle, locale.value)
const styleName = (type) => t('games.homestead.attackTypes.' + type)
const defenses = computed(() => battleDefenses(action.value?.battle, props.attackStyle, props.campaign?.stats))
const drops = computed(() => [...new Set([...(action.value?.yields || []), ...(action.value?.rares || [])].map((x) => x.item))])
const multipliers = computed(() => {
  const grade = props.difficulties.find((one) => one.code === difficulty.value)
  if (!grade || !region.value) return null
  const factor = (key, base = 10000) => +(Math.floor((grade[key] * base) / 10000) / 10000).toFixed(2)
  return {
    hp: factor('hp_bp', region.value.toughBp),
    attack: factor('atk_bp', region.value.toughBp),
    xp: factor('xp_bp'),
    coins: factor('coin_bp'),
    loot: factor('loot_bp'),
    rare: factor('rare_bp'),
  }
})
const fee = computed(() => feeOf(region.value))
const remaining = (at) => Math.max(0, Math.ceil(((at || 0) - props.arenaClock) / 1000))
const wait = computed(() => remaining(props.campaign.reviveAt))
// 服务类工作还占着唯一工作位时不另开:铁匠/兑换做完再来
const blocked = computed(
  () =>
    props.busy ||
    !!props.serviceJob ||
    !region.value ||
    wait.value > 0 ||
    (runTimes.value !== '' && (!Number.isInteger(Number(runTimes.value)) || Number(runTimes.value) < 1 || Number(runTimes.value) > 9999)),
)

// ---------- 整轮:加载 → 逐轮结算与回放 → 每轮间隔 1 秒 ----------
const LOAD_MS = 2400
const GAP_MS = 1000
const phase = ref('PREP')
// 战场只留最近一份非空日志:播完 ack 清的是服务端那份,面板里的回放还能重看
const lastBattle = ref(null)
watch(
  () => props.battle,
  (value) => {
    if (value?.id) lastBattle.value = value
  },
  { immediate: true },
)
const roundWon = ref(true)
const roundGains = ref(null)
const appliedLoadout = ref(null)
let sessionId = 0
const session = reactive({ rounds: 0, wins: 0, waves: 0, xp: 0, coins: 0, loot: {} })
const loadPct = ref(0)
const gapLeft = ref(1)
const endReason = ref('')
let stopped = false
let doneFor = ''
let tickTimer = null
let stepTimer = null
const running = computed(() => phase.value !== 'PREP' && phase.value !== 'END')
const tally = computed(() =>
  t('games.homestead.arena.tally', {
    rounds: session.rounds,
    wins: session.wins,
    waves: session.waves,
    xp: session.xp,
    coins: session.coins,
  }),
)
const lootRows = computed(() => Object.entries(session.loot).map(([item, qty]) => ({ item, qty, name: props.itemName?.(item) || item })))
const endText = computed(() => {
  if (endReason.value === 'DEFEAT') return t('games.homestead.arena.endDefeat', { s: remaining(props.campaign.reviveAt) })
  if (endReason.value === 'COINS') return t('games.homestead.arena.endCoins')
  if (endReason.value === 'LIMIT') return t('games.homestead.preparation.limit', { rounds: session.rounds })
  if (endReason.value === 'STOP') return t('games.homestead.arena.endStop', { rounds: session.rounds, waves: session.waves })
  return t('games.homestead.arena.endError')
})
function clearTimers() {
  clearInterval(tickTimer)
  clearTimeout(stepTimer)
  tickTimer = null
  stepTimer = null
}
function switchTab(key) {
  if (!running.value) emit('update:tab', key)
}
function begin() {
  if (blocked.value || running.value) return
  clearTimers()
  stopped = false
  doneFor = ''
  roundGains.value = null
  appliedLoadout.value = null
  sessionId++
  endReason.value = ''
  Object.assign(session, { rounds: 0, wins: 0, waves: 0, xp: 0, coins: 0, loot: {} })
  phase.value = 'LOADING'
  loadPct.value = 0
  const started = performance.now()
  tickTimer = setInterval(() => {
    loadPct.value = Math.min(100, Math.round(((performance.now() - started) / LOAD_MS) * 100))
  }, 60)
  stepTimer = setTimeout(() => {
    clearTimers()
    loadPct.value = 100
    playRound()
  }, LOAD_MS)
}
/** 发一轮:服务端当场结算并回本轮战报,拿不到就把这一轮记成没打起来 */
async function playRound() {
  if (stopped) return
  const id = sessionId
  const res = await props.runDungeon?.(region.value.code, mode.value === 'ONE' ? chosen.value : null, difficulty.value, loadoutIndex.value)
  const report = res?.battleReport
  if (stopped || id !== sessionId || phase.value === 'PREP') return
  if (!report) {
    finish('ERROR')
    return
  }
  session.rounds += 1
  roundGains.value = report.professionXp
  appliedLoadout.value = report.loadoutApplied
  session.waves += Number(report.waves?.length) || 0
  if (report.won) session.wins += 1
  session.xp += Number(report.xp) || 0
  session.coins += Number(report.coins) || 0
  for (const [item, qty] of Object.entries(report.loot || {})) session.loot[item] = (session.loot[item] || 0) + qty
  if (res.battle?.id) lastBattle.value = res.battle
  roundWon.value = !!report.won
  if (!res.battle?.id) {
    afterRound()
    return
  }
  phase.value = 'FIGHT'
}
function onStageDone(id) {
  if (phase.value !== 'FIGHT') return
  const key = id || lastBattle.value?.id
  if (key && key === doneFor) return
  doneFor = key || doneFor
  props.ackBattle?.(key)
  afterRound()
}
/** 一轮播完:被打倒或铜板不够就收工,否则等 1 秒自动下一轮 */
function afterRound() {
  if (stopped) return
  if (!roundWon.value) {
    finish('DEFEAT')
    return
  }
  if (Number(runTimes.value) > 0 && session.rounds >= Number(runTimes.value)) {
    finish('LIMIT')
    return
  }
  if (mode.value !== 'ONE' && props.coins < fee.value) {
    finish('COINS')
    return
  }
  phase.value = 'GAP'
  const until = performance.now() + GAP_MS
  gapLeft.value = 1
  tickTimer = setInterval(() => {
    gapLeft.value = Math.max(0, Math.ceil((until - performance.now()) / 1000))
  }, 100)
  stepTimer = setTimeout(() => {
    clearTimers()
    playRound()
  }, GAP_MS)
}
function finish(reason) {
  clearTimers()
  stopped = true
  endReason.value = reason
  phase.value = 'END'
}
function stop() {
  if (phase.value === 'END') return
  finish('STOP')
}
function restart() {
  clearTimers()
  stopped = false
  endReason.value = ''
  phase.value = 'PREP'
}
onBeforeUnmount(() => {
  stopped = true
  clearTimers()
})

// ---------- 技能栏编排:草稿 + 已保存副本,服务端顺序变了才覆盖草稿 ----------
const draft = reactive({ HUNT: [], WARD: [], EXORCISE: [] })
const saved = reactive({ HUNT: [], WARD: [], EXORCISE: [] })
watch(
  () => props.combatSkills,
  (view) => {
    for (const row of view?.schools || []) {
      const incoming = row.order || []
      const before = saved[row.school] || []
      const untouched = draft[row.school].length === before.length && draft[row.school].every((code, i) => code === before[i])
      if (untouched || !draft[row.school].length) draft[row.school] = [...incoming]
      saved[row.school] = [...incoming]
    }
  },
  { immediate: true },
)
const schoolRows = computed(() => props.combatSkills?.schools || [])
/** 备战只编当前副本那一流派;内容表里九个副本都是 HUNT/WARD/EXORCISE 三流之一 */
const prepRow = computed(() => schoolRows.value.find((row) => row.school === region.value?.skill) || null)
const skillTitleOf = (code) => pickName(props.battleTable?.get(code), locale.value) || code
const move = (school, index, step) => {
  const list = draft[school]
  const to = index + step
  if (to < 0 || to >= list.length) return
  const [code] = list.splice(index, 1)
  list.splice(to, 0, code)
}
const removeSlot = (school, index) => draft[school].splice(index, 1)
const toggle = (row, one) => {
  const list = draft[row.school]
  const at = list.indexOf(one.code)
  if (at >= 0) list.splice(at, 1)
  else if (one.unlocked && one.learned && list.length < (props.combatSkills?.maxSlots || 5)) list.push(one.code)
}
const saveSlots = (school, triggers) => props.saveCombatSlots?.(school, [...draft[school]], triggers)
// 空列表 = 交还服务端默认编排(流派专属在前,再补通用技能)
const resetSlots = (school) => props.saveCombatSlots?.(school, [])
</script>
<style scoped>
.arena-destinations {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}
.arena-prep select,
.arena-prep input {
  max-width: 100%;
  color: var(--color-text);
  background: var(--color-card);
  border: 1px solid var(--hs-line);
  padding: 0.35rem;
  border-radius: 6px;
}
.arena-prep input[type='number'] {
  width: 7em;
}
.arena {
  display: grid;
  gap: 12px;
  min-width: 0;
}
.arena .hs-inspector {
  display: grid;
  gap: 8px;
  min-width: 0;
}
.arena progress {
  display: block;
  width: 100%;
  max-width: 100%;
}
/* 血量条:粗一号的凹槽条,满格时像仪表盘 */
.hs-shell .arena progress {
  appearance: none;
  height: 15px;
  overflow: hidden;
  border: 1px solid var(--hs-line);
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.1);
  box-shadow: inset 0 2px 4px rgba(var(--color-brand-rgb), 0.2);
}
.hs-shell .arena progress::-webkit-progress-bar {
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.1);
}
.hs-shell .arena progress::-webkit-progress-value {
  border-radius: 999px;
  background: linear-gradient(90deg, color-mix(in srgb, var(--color-green) 78%, white), var(--color-green));
  box-shadow: inset 0 1px 0 rgb(255 255 255 / 45%);
}
.hs-shell .arena progress::-moz-progress-bar {
  border-radius: 999px;
  background: linear-gradient(90deg, color-mix(in srgb, var(--color-green) 78%, white), var(--color-green));
}
/* 属性那两行:嵌在木头里的读数条,数字等宽 */
.hs-shell .arena .hs-inspector > p {
  padding: 5px 10px;
  border-radius: 8px;
  background: rgba(var(--color-brand-rgb), 0.05);
  font-size: 11.5px;
  line-height: 1.6;
  font-variant-numeric: tabular-nums;
}
.hs-shell .arena .hs-inspector > b {
  font-size: 14px;
  font-weight: 800;
  letter-spacing: 0.02em;
}
.arena p,
.arena h3 {
  margin: 0;
}
/* 战斗页:木架标签条、地图木牌、分段式打法开关,与工坊皮肤同一套材质 */
.arena-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  padding: 4px;
  border: 1px solid var(--hs-line, var(--color-border));
  border-radius: 11px;
  background: linear-gradient(
    180deg,
    color-mix(in srgb, var(--color-brand) 12%, var(--color-card)),
    color-mix(in srgb, var(--color-brand) 4%, var(--color-card))
  );
  box-shadow: var(--hs-inset, inset 0 1px 0 rgb(255 255 255 / 45%));
}
.arena-tab {
  min-height: 30px;
  padding: 0 14px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: none;
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  transition:
    background 0.12s ease,
    color 0.12s ease;
}
.arena-tab:hover:not(:disabled) {
  background: rgba(var(--color-card-rgb), 0.6);
  color: var(--color-text);
}
.arena-tab.on {
  color: var(--color-text);
  font-weight: 800;
  border-color: color-mix(in srgb, var(--gs-accent) 55%, var(--color-border));
  background: linear-gradient(180deg, color-mix(in srgb, var(--color-card) 90%, var(--gs-accent)), var(--color-card));
  box-shadow:
    inset 0 2px 0 var(--gs-accent),
    0 2px 6px -4px rgba(var(--color-brand-rgb), 0.7);
}
.arena-tab:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.arena-tab:disabled.on {
  opacity: 1;
}
.arena-note {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.arena-block {
  border: 1px solid var(--hs-line-soft, var(--color-border));
  border-radius: 10px;
  padding: 9px 12px;
  background: linear-gradient(180deg, rgb(255 255 255 / 22%), rgb(255 255 255 / 0%) 60%), var(--color-card);
}
.arena-block summary {
  cursor: pointer;
  font-size: 13px;
  font-weight: 700;
  color: var(--color-text-secondary);
  list-style: none;
}
.arena-block summary::-webkit-details-marker {
  display: none;
}
.arena-block summary::before {
  content: '▸';
  display: inline-block;
  margin-inline-end: 6px;
  color: var(--gs-accent);
  transition: transform 0.12s ease;
}
.arena-block[open] > summary {
  color: var(--color-text);
}
.arena-block[open] > summary::before {
  transform: rotate(90deg);
}
.arena-block[open] > * + * {
  margin-block-start: 8px;
}
.arena-start {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.arena-session-head {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 10px;
}
.arena-session-head em {
  font-size: 12px;
  font-style: normal;
  color: var(--color-text-secondary);
}
/* 读条:嵌进木头里的凹槽,进度条带一点光 */
.arena-load {
  height: 8px;
  overflow: hidden;
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.12);
  box-shadow: inset 0 1px 2px rgba(var(--color-brand-rgb), 0.24);
}
.arena-load i {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, color-mix(in srgb, var(--gs-accent) 70%, transparent), var(--gs-accent));
  box-shadow: 0 0 8px color-mix(in srgb, var(--gs-accent) 55%, transparent);
  transition: width 0.12s linear;
}
.arena-loading,
.arena-gap {
  display: grid;
  gap: 8px;
  padding: 14px 0;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.arena-gap {
  place-items: center;
  font-variant-numeric: tabular-nums;
}
.arena-stop {
  justify-self: start;
}
.arena-table {
  width: 100%;
  font-variant-numeric: tabular-nums;
}
.arena-table td,
.arena-table th {
  text-align: end;
}
.arena-table th:first-child {
  text-align: start;
}
.arena summary {
  cursor: pointer;
}
</style>
