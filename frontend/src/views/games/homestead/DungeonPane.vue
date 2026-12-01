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

      <!-- 备战:选地图 → 选玩法(单挑一只 / 区域十波 / 更难的副本) → 调装补、排技能 -->
      <article v-if="phase === 'PREP'" class="hs-inspector arena-prep">
        <h3 class="arena-block-title">{{ $t('games.homestead.arena.chooseMap') }}</h3>
        <div class="arena-maps">
          <section v-for="group in mapGroups" :key="group.skill" class="arena-map-group">
            <h4 class="arena-map-school">{{ group.name }}</h4>
            <div class="arena-map-grid">
              <button
                v-for="map in group.maps"
                :key="map.code"
                type="button"
                class="arena-map"
                :class="{ on: map.code === selected, locked: !map.open }"
                :disabled="running"
                @click="selected = map.code"
              >
                <b>{{ map.label }}</b>
                <em>{{ $t('games.homestead.arena.mapLevel', { level: map.level }) }}</em>
              </button>
            </div>
          </section>
        </div>

        <!-- 打法:同一处地图的几种打法是这块地的子项,区域十波排最后(扫这一整片) -->
        <h3 class="arena-block-title">{{ $t('games.homestead.arena.chooseMode') }}</h3>
        <div class="arena-ways" role="group" :aria-label="$t('games.homestead.arena.chooseMode')">
          <button
            v-for="way in ways"
            :key="way.key"
            type="button"
            class="arena-way"
            :class="{ on: mode === way.key, 'is-region': way.key === 'REGION' }"
            :disabled="running"
            @click="mode = way.key"
          >
            <b>
              {{ $t('games.homestead.arena.modes.' + way.key.toLowerCase()) }}
              <span v-if="way.key === 'REGION'" class="arena-way-badge">{{ $t('games.homestead.arena.regionBadge') }}</span>
            </b>
            <em>{{ $t('games.homestead.arena.wayHint.' + way.key.toLowerCase(), { fee: way.fee }) }}</em>
          </button>
        </div>
        <p class="arena-rule">{{ $t('games.homestead.arena.modeRule.' + mode.toLowerCase(), { fee }) }}</p>
        <p>{{ $t('games.homestead.arena.entry', { skill: region.skillName, level: region.level, fee }) }}</p>
        <p v-if="!region.open" class="arena-warn">
          {{ $t('games.homestead.arena.locked', { skill: region.skillName, level: region.level }) }}
        </p>

        <h3 class="arena-block-title">{{ $t('games.homestead.arena.prep') }}</h3>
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
            @save="saveSlots(prepRow.school)"
            @reset="resetSlots(prepRow.school)"
            @learn="(code) => learnCombatSkill?.(code)"
          />
        </details>

        <template v-if="mode === 'ONE'">
          <p class="arena-note">{{ $t('games.homestead.arena.opponent') }}</p>
          <div class="arena-foes" role="group" :aria-label="$t('games.homestead.arena.opponent')">
            <button
              v-for="code in pool"
              :key="code"
              type="button"
              class="hs-filter-chip arena-foe"
              :class="{ 'is-on': code === chosen }"
              :aria-pressed="code === chosen"
              :disabled="running"
              @click="chosen = code"
            >
              {{ monsterName(code) }}
              <small v-if="code === region.boss">{{ $t('games.homestead.battleKind.BOSS') }}</small>
            </button>
          </div>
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
        </template>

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
          @save="saveSlots(row.school)"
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
import ProfessionSheet from './ProfessionSheet.vue'
import ProfessionGains from './ProfessionGains.vue'
import CarryDock from '@/components/games/CarryDock.vue'
import CombatSlotEditor from './CombatSlotEditor.vue'
const props = defineProps({
  campaign: Object,
  professions: Object,
  focusProfession: String,
  dungeons: Array,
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
/** 三种打法:单挑一只循环打、副本(同一张图的精英版)、区域一轮十波 */
const mode = ref('REGION')
const selected = ref(props.dungeons?.[0]?.code || 'HUNT_1')
const chosen = ref('')
const base = computed(() => (props.dungeons || []).find((r) => r.code === selected.value) || props.dungeons?.[0])
const deepOf = (map) => (props.deepDungeons || []).find((r) => r.code === map?.code + '_DEEP')
/** 门票价:后端给 entryFee 就用它,否则按 15×阶²(副本 ×3)兜底 */
const feeOf = (map) => (map ? Number(map.entryFee) || 15 * (map.tier || 1) ** 2 * (map.deep ? 3 : 1) : 0)
/** 副本按「原图 + _DEEP」取精英版,怪物与首领相同、门槛与强度更高 */
const region = computed(() => {
  const map = base.value
  if (!map) return undefined
  if (mode.value !== 'DEEP') return map
  return deepOf(map) || map
})
/** 这处地图的打法子项:单挑 → 副本(有精英版才列) → 区域十波(扫整片,排最后) */
const ways = computed(() => {
  const map = base.value
  const list = [{ key: 'ONE', fee: 0 }]
  if (deepOf(map)) list.push({ key: 'DEEP', fee: feeOf(deepOf(map)) })
  list.push({ key: 'REGION', fee: feeOf(map) })
  return list
})
/** 地图卡片按流派分组(与采集的地区分栏同一口径) */
const mapGroups = computed(() => {
  const order = []
  const bySchool = new Map()
  for (const map of props.dungeons || []) {
    if (!bySchool.has(map.skill)) {
      bySchool.set(map.skill, { skill: map.skill, name: props.skillName?.(map.skill) || map.skill, maps: [] })
      order.push(map.skill)
    }
    bySchool.get(map.skill).maps.push(map)
  }
  return order.map((skill) => bySchool.get(skill))
})
/** 战报里的地图码可能是原图也可能是副本,两组都查 */
const labelOf = (code) => ([...(props.dungeons || []), ...(props.deepDungeons || [])].find((r) => r.code === code) || {}).label || code
watch(
  () => props.focusSchool,
  (school) => {
    if (!school) return
    const first = (props.dungeons || []).find((r) => r.skill === school)
    if (first) selected.value = first.code
  },
  { immediate: true },
)
// 换到没有精英版的地图时,副本打法自动退回区域十波
watch(selected, () => {
  if (mode.value === 'DEEP' && !deepOf(base.value)) mode.value = 'REGION'
})
const pool = computed(() => (region.value ? [...region.value.monsters, region.value.boss] : []))
watch(
  pool,
  (list) => {
    if (!list.includes(chosen.value)) chosen.value = list[0]
  },
  { immediate: true },
)
const action = computed(() => props.actionMap[chosen.value])
const monsterName = (code) => pickName(props.actionMap[code]?.battle, locale.value)
const styleName = (type) => t('games.homestead.attackTypes.' + type)
const defenses = computed(() => battleDefenses(action.value?.battle, props.attackStyle, props.campaign?.stats))
const drops = computed(() => [...new Set([...(action.value?.yields || []), ...(action.value?.rares || [])].map((x) => x.item))])
const fee = computed(() => feeOf(region.value))
const remaining = (at) => Math.max(0, Math.ceil(((at || 0) - props.arenaClock) / 1000))
const wait = computed(() => remaining(props.campaign.reviveAt))
// 服务类工作还占着唯一工作位时不另开:铁匠/兑换做完再来
const blocked = computed(() => props.busy || !!props.serviceJob || !region.value?.open || wait.value > 0)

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
  const res = await props.runDungeon?.(region.value.code, mode.value === 'ONE' ? chosen.value : null)
  const report = res?.battleReport
  if (stopped) return
  if (!report) {
    finish('ERROR')
    return
  }
  session.rounds += 1
  roundGains.value = report.professionXp
  session.waves += Number(report.waves?.length) || 0
  if (report.won) session.wins += 1
  session.xp += Number(report.xp) || 0
  session.coins += Number(report.coins) || 0
  for (const [item, qty] of Object.entries(report.loot || {})) session.loot[item] = (session.loot[item] || 0) + qty
  if (res.battle?.id) lastBattle.value = res.battle
  roundWon.value = !!report.won
  if (!lastBattle.value) {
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
const saveSlots = (school) => props.saveCombatSlots?.(school, [...draft[school]])
// 空列表 = 交还服务端默认编排(流派专属在前,再补通用技能)
const resetSlots = (school) => props.saveCombatSlots?.(school, [])
</script>
<style scoped>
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
.arena-rule {
  padding: 7px 10px;
  border-inline-start: 3px solid color-mix(in srgb, var(--gs-accent) 60%, transparent);
  border-radius: 0 8px 8px 0;
  background: rgba(var(--color-brand-rgb), 0.07);
  font-size: 12px;
  color: var(--color-text-secondary);
}
.arena-warn {
  color: var(--color-warning, var(--color-text-secondary));
}
/* 内部分区标题比栏头(木牌)小一档,左缘一根色条当书签 */
.hs-shell .arena .arena-block-title {
  position: relative;
  padding-inline-start: 12px;
  font-size: 13.5px;
  font-weight: 800;
  letter-spacing: 0.02em;
}
.hs-shell .arena .arena-block-title::before {
  content: '';
  position: absolute;
  inset-block: 2px;
  inset-inline-start: 0;
  width: 3px;
  border-radius: 2px;
  background: var(--gs-accent);
}
.arena-maps {
  display: grid;
  gap: 10px;
}
.arena-map-school {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0 0 6px;
  font-size: 11.5px;
  font-weight: 700;
  letter-spacing: 0.08em;
  color: var(--color-text-secondary);
}
.arena-map-school::after {
  content: '';
  flex: 1 1 auto;
  height: 1px;
  background: linear-gradient(90deg, color-mix(in srgb, var(--gs-accent) 28%, transparent), transparent);
}
.arena-map-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(140px, 1fr));
  gap: 8px;
}
.arena-map,
.arena-way {
  position: relative;
  display: grid;
  gap: 3px;
  padding: 10px 12px 10px 15px;
  text-align: start;
  color: var(--color-text);
  background: linear-gradient(170deg, rgb(255 255 255 / 34%), rgb(255 255 255 / 0%) 42%), var(--color-card);
  border: 1px solid var(--hs-line-soft, var(--color-border));
  border-radius: 11px;
  box-shadow: var(--hs-inset, inset 0 1px 0 rgb(255 255 255 / 45%));
  cursor: pointer;
  transition:
    transform 0.12s ease,
    box-shadow 0.12s ease,
    border-color 0.12s ease;
}
/* 左缘色条:选中的木牌是钉死的那块 */
.arena-map::before,
.arena-way::before {
  content: '';
  position: absolute;
  inset-block: 9px;
  inset-inline-start: 0;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: color-mix(in srgb, var(--gs-accent) 40%, var(--color-border));
}
.arena-map:hover:not(.locked):not(:disabled),
.arena-way:hover:not(.locked):not(:disabled) {
  transform: translateY(-1px);
  border-color: color-mix(in srgb, var(--gs-accent) 45%, var(--color-border));
  box-shadow: var(--hs-lift, 0 2px 4px rgba(var(--color-brand-rgb), 0.1));
}
.arena-map b,
.arena-way b {
  font-size: 13.5px;
}
.arena-map em,
.arena-way em {
  font-size: 11px;
  font-style: normal;
  color: var(--color-text-secondary);
}
.arena-map.on,
.arena-way.on {
  border-color: color-mix(in srgb, var(--gs-accent) 60%, var(--color-border));
  background: linear-gradient(180deg, color-mix(in srgb, var(--gs-accent) 16%, var(--color-card)), var(--color-card));
  box-shadow:
    inset 0 0 0 1px color-mix(in srgb, var(--gs-accent) 28%, transparent),
    0 2px 10px -6px rgba(var(--color-brand-rgb), 0.8);
}
.arena-map.on::before,
.arena-way.on::before {
  background: var(--gs-accent);
}
.arena-map.on::after,
.arena-way.on::after {
  content: '';
  position: absolute;
  inset-block-start: 8px;
  inset-inline-end: 8px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--gs-accent);
  box-shadow: 0 0 0 2px color-mix(in srgb, var(--gs-accent) 24%, transparent);
}
.arena-map.locked,
.arena-way.locked {
  opacity: 0.55;
}
.arena-ways {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  gap: 8px;
}
/* 区域十波 = 把这整片扫一遍的收尾动作:底色偏暖、带角标,排在最后 */
.arena-way.is-region:not(.on) {
  border-color: color-mix(in srgb, var(--gs-accent) 38%, var(--color-border));
  background: linear-gradient(180deg, color-mix(in srgb, var(--gs-accent) 9%, var(--color-card)), var(--color-card));
}
.arena-way-badge {
  display: inline-block;
  margin-inline-start: 6px;
  padding: 0 6px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 700;
  line-height: 1.6;
  color: var(--color-brand-text, var(--color-card));
  background: color-mix(in srgb, var(--gs-accent) 78%, transparent);
  vertical-align: 1px;
}
.arena-way:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
/* 单挑的对手:一排名字牌,首领带小角标 */
.arena-foes {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.arena-foe small {
  margin-inline-start: 4px;
  font-size: 10px;
  opacity: 0.8;
}
.arena-foe:disabled {
  opacity: 0.45;
  cursor: not-allowed;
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
