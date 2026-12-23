<template>
  <section class="bs-stage">
    <header class="bs-head">
      <div class="bs-title">
        <button type="button" class="bs-chip" aria-haspopup="dialog" @click="showDetails('WAVES')">{{ waveLabel }}</button>
        <span>{{ $t('games.homestead.combatTime.seconds', { s: ((current?.atMs || 0) / 1000).toFixed(1) }) }}</span>
      </div>
      <div class="bs-controls">
        <button type="button" class="hs-mini" aria-haspopup="dialog" @click="showDetails('LOG')">
          {{ $t('games.homestead.textMode.log') }}
        </button>
      </div>
    </header>
    <small v-if="wave?.supply">
      {{ $t('games.homestead.trailLink.used', { name: $t('games.homestead.trailLink.kits.' + wave.supply.skill), n: wave.supply.left }) }}
      <strong v-if="wave.supply.resonance"> · {{ $t('games.homestead.trailLink.resonance') }}</strong>
    </small>
    <div
      class="bs-arena"
      :class="{ 'bs-wild': wild, 'bs-illustrated': wild && !textMode, 'bs-duel': duel, 'bs-group': multiFoes, 'bs-text': textMode }"
    >
      <template v-if="!textMode">
        <div v-if="!wild" class="bs-landscape" :style="landscape" aria-hidden="true"></div>
        <div class="bs-track" aria-hidden="true"><i :style="{ width: progress + '%' }"></i></div>
        <Transition name="rise"
          ><strong
            v-if="impact"
            :key="pulse"
            class="bs-impact"
            :class="{ recovery: impact.recovery, enemy: impact.enemy }"
            aria-hidden="true"
          >
            <small v-if="impact.name">{{ impact.name }}</small
            >{{ impact.amount }}
          </strong></Transition
        >
      </template>
      <div v-if="wild && !textMode" class="bs-scene" aria-hidden="true">
        <i :style="wildScene(Math.floor(wild.id / 4))"></i>
      </div>
      <div class="bs-player">
        <div v-if="!textMode" :key="strike" class="bs-character" :data-motion="motion?.name">
          <PaintedActor
            battle
            class="bs-figure"
            :skill="stance"
            :active="attacking"
            :paused="motionPaused"
            :duration="motion?.duration || 650"
          />
          <i v-if="attacking && stance === 'duel'" class="shot" :class="{ paused: motionPaused }" aria-hidden="true" />
          <CombatCueArt v-if="motion && motion.name !== 'ATTACK'" :motion="motion" :near-lead="nearLead" :paused="motionPaused" />
        </div>
        <BattleBar
          tone="you"
          :name="$t('games.homestead.battle.you')"
          :hp="you.hp"
          :hp-max="Number(wave?.hpMax) || 0"
          :mp="you.mp"
          :mp-max="Number(wave?.mpMax) || 0"
          :casting="!!current?.casting[0]"
          :bar="barFor(0)"
          :paused="!playing"
        />
      </div>
      <span class="bs-vs" aria-hidden="true">VS</span>
      <button
        v-if="wild && !textMode"
        type="button"
        class="bs-opponent bs-inspect"
        aria-haspopup="dialog"
        :aria-label="inspectLabel"
        :title="inspectLabel"
        @click="emit('inspect-monster', wild.code)"
      >
        <span
          :key="pulse"
          class="bs-beast"
          :class="{ hurt: current?.foes?.[0]?.hit > 0, beaten: foe.hp <= 0, charged: wildMask & 1 }"
          :style="wildPortrait(wild.id)"
        ></span>
      </button>
      <button
        v-if="duel"
        type="button"
        class="bs-foe-portrait bs-inspect"
        aria-haspopup="dialog"
        :aria-label="inspectLabel"
        :title="inspectLabel"
        @click="emit('inspect-monster', foeCode)"
      >
        <BestiaryPortrait :code="foeCode" :class="{ beaten: foe.hp <= 0 }" />
      </button>
      <!-- 多只怪上九宫格;1v1 与旧战报(没有 foes)仍用单列敌方条 -->
      <BattleFormation
        v-if="multiFoes"
        :key="cursor.wave"
        :individual="wave?.playerReadyAtMs > 0"
        :foes="formationFoes"
        @inspect-monster="(code, companion) => emit('inspect-monster', code, companion)"
        :title="foeName"
        :name-of="nameOf"
        :mp="foe.mp"
        :mp-max="Number(wave?.empMax) || 0"
        :casting="!!current?.casting[1]"
        :bar="barFor(1)"
        :paused="!playing"
      />
      <BattleBar
        v-else
        tone="foe"
        :name="foeName"
        :boss="!!wave?.boss"
        :count="foeCount"
        :hp="foe.hp"
        :hp-max="Number(wave?.ehpMax) || 0"
        :mp="foe.mp"
        :mp-max="Number(wave?.empMax) || 0"
        :casting="!!current?.casting[1]"
        :bar="barFor(1)"
        :paused="!playing"
      >
        <template v-if="textMode && foeCode" #portrait>
          <button
            type="button"
            class="bs-inline-foe bs-inspect"
            aria-haspopup="dialog"
            :aria-label="inspectLabel"
            :title="inspectLabel"
            @click="emit('inspect-monster', foeCode)"
          >
            <BestiaryPortrait :code="foeCode" />
          </button>
        </template>
      </BattleBar>
      <div v-if="wild" class="bs-wild-line">
        <span>
          <strong>{{ wild.style }}</strong>
          <small>{{ wild.links }}</small>
          <strong v-if="current?.kind === EVENT_KIND.END || wave.wild.links < 2">{{ wild.player }}</strong>
          <b v-else :key="pulse" :class="{ active: wildMask & 2 }">{{ wild.effect }}</b>
        </span>
        <span>
          <strong v-if="wave.wild.ward || current?.kind === EVENT_KIND.END">{{ wild.enemy }}</strong>
          <b v-else :key="pulse" class="bs-mechanic" :class="{ active: wildMask & 1 }">{{ wild.mechanic }}</b>
        </span>
      </div>
    </div>
    <p :key="pulse" class="bs-cast" :class="tone">{{ castLine }}</p>
    <ActionDialog :model-value="detailOpen" :title="foeName" @update:model-value="closeDetails">
      <template v-if="detailOpen">
        <div class="action-tabs" role="group" :aria-label="foeName">
          <button v-for="tab in detailTabs" :key="tab.key" type="button" :aria-pressed="detail === tab.key" @click="chooseDetail(tab.key)">
            {{ tab.name }}
          </button>
        </div>
        <template v-if="detail === 'LOG'">
          <ol v-if="history.length" class="bs-history">
            <li v-for="row in visibleHistory" :key="row.key" :class="row.tone">
              <small>{{ row.time }}</small> {{ row.text }}
            </li>
          </ol>
          <p v-else class="bs-note">{{ $t('games.homestead.battle.ready') }}</p>
        </template>
        <div v-else-if="detail === 'SKILLS' && detailSkill" class="bs-skill-detail">
          <b
            ><CombatSkillIcon :code="detailSkill" /> {{ skillName(detailSkill)
            }}<small v-if="current?.skill === detailSkill"> · {{ $t('games.homestead.current') }}</small></b
          >
          <span
            >{{ $t('games.homestead.battle.manaNeed', { n: skillMp(detailSkill) }) }}
            <template v-if="cooldown(detailSkill) > 0"> · {{ $t('games.homestead.remaining', { s: cooldown(detailSkill) }) }}</template>
          </span>
          <p>{{ skillTitle(detailSkill) }}</p>
        </div>
        <div v-else class="bs-wave-list">
          <div v-for="{ one, index, info, recovery } in visibleWaves" :key="index">
            <span class="bs-dot" :class="dotClass(index)">{{ index + 1 }}</span>
            <button
              v-if="info?.code || one.code"
              type="button"
              class="bs-inline-foe bs-inspect"
              aria-haspopup="dialog"
              :aria-label="(nameOf?.(info?.code || one.code) || one.name) + ' · ' + $t('games.homestead.preparation.drops')"
              @click="inspectWave(info?.code || one.code)"
            >
              <BestiaryPortrait :code="info?.code || one.code" />
            </button>
            <span class="bs-wave-wild">
              <strong v-if="info">{{ nameOf?.(info.code) || one.name }}</strong>
              <span v-else>{{ nameOf?.(one.code) || one.name }}</span>
              <small v-if="info">{{ info.player }} · {{ info.enemy }}</small>
              <small v-if="recovery">{{ recovery }}</small>
            </span>
            <small v-if="dotClass(index) === 'now'">{{ $t('games.homestead.current') }}</small>
            <small v-else-if="dotClass(index) !== 'todo'">{{
              $t(dotClass(index) === 'won' ? 'games.homestead.arena.win' : 'games.homestead.arena.loss')
            }}</small>
          </div>
        </div>
      </template>
      <template v-if="detailOpen && pageCount > 1" #footer>
        <el-pagination
          size="small"
          layout="prev, slot, next"
          v-model:current-page="detailPage"
          :page-size="1"
          :total="pageCount"
          class="bs-pages"
        >
          <span>{{ detailPage }} / {{ pageCount }}</span>
        </el-pagination>
      </template>
    </ActionDialog>
  </section>
</template>
<script setup>
import { computed, inject, onBeforeUnmount, onMounted, reactive, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useArtText } from './artMessages'
import { pickDesc, pickName } from '@/utils/games/homestead.js'
import {
  EVENT_KIND,
  frameDuration,
  hitSide,
  replayPosition,
  waveCasts,
  waveCount,
  waveFoes,
  waveFrames,
  waveRecovery,
  waveStartBars,
} from '@/utils/games/homesteadBattle.js'
import { battleTerrain } from './sceneAtlas'
import PaintedActor from './PaintedActor.vue'
import { characterKey } from './characterProfile'
import CombatCueArt from './CombatCueArt.vue'
import { combatCues } from './characterCombatTimeline'
import BattleBar from './BattleBar.vue'
import BestiaryPortrait from './BestiaryPortrait.vue'
import CombatSkillIcon from './CombatSkillIcon.vue'
import BattleFormation from './BattleFormation.vue'
import ActionDialog from './ActionDialog.vue'
import { wildPortrait, wildScene } from './wildArt'
import { useWildBattle } from './wildBattleMessages'
import { useBattleAudio } from './useHomesteadAudio'

const props = defineProps({
  battle: Object,
  elapsed: Number,
  // code → 主动战斗技能定义(skillTable 的产物),日志里只有技能码
  table: Object,
  // 怪物/地点显示名(动作表里带中英名与昵称)
  nameOf: Function,
  locale: { type: String, default: 'zh-CN' },
  textMode: Boolean,
})
const emit = defineEmits(['done', 'vitals', 'inspect-monster'])
const { t } = useI18n()
const art = useArtText()
const { describe } = useWildBattle()

let remainingMs = 0
let startedAt = 0

const waves = computed(() => props.battle?.waves || [])
const cursor = reactive({ wave: 0, step: -1 })
const playing = ref(false)
const finished = ref(false)
let timer = null
let doneId = ''

const wave = computed(() => waves.value[cursor.wave] || null)
const audio = useBattleAudio(wave, finished)
const wild = computed(() => describe(wave.value))
const wildMask = computed(() => wave.value?.wild?.pulses?.[cursor.step] || 0)
const frames = computed(() => waveFrames(wave.value, props.table))
const current = computed(() => frames.value[cursor.step] || null)
const shared = inject(characterKey, null)
const battleTiles = computed(() => {
  const live = shared?.tiles.value || []
  if (!props.battle?.attackType) return live
  const armor = live.filter((tile) => tile.code !== 'WEAPON' && tile.code !== 'OFF_HAND')
  if (props.battle.weaponCode)
    armor.push({ code: props.battle.attackHand || 'WEAPON', active: true, item: true, artCode: props.battle.weaponCode })
  return armor
})
const weapon = computed(() => {
  if (props.battle?.attackType) return props.battle.attackType
  const tiles = shared?.tiles.value || []
  const hand = tiles.find((tile) => tile.active) || tiles.find((tile) => tile.code === 'WEAPON')
  return hand?.attackType || 'UNARMED'
})
const strike = ref(0)
const motion = shallowRef()
const attacking = computed(() => ['ATTACK', 'GALE', 'EMBER', 'COUNTER', 'SPELL'].includes(motion.value?.name))
const stance = computed(() => {
  if (motion.value?.name === 'SPELL' || ['METAL', 'WOOD', 'WATER', 'FIRE', 'EARTH', 'MAGIC'].includes(weapon.value)) return 'spell'
  return ['BOW', 'CROSSBOW', 'RANGED', 'THROW'].includes(weapon.value) ? 'duel' : 'melee'
})
const nearLead = computed(() => battleTiles.value.some((tile) => tile.code === 'OFF_HAND' && tile.active))
const cues = computed(() =>
  combatCues(frames.value, props.table, weapon.value, wave.value?.wild, cursor.wave === waves.value.length - 1, nearLead.value),
)
let finishTimer = null
const shown = current
// 双方各自连续读条:段由回放帧给出(施法开始 → 动作完成 → 下一个触发),开场从 0 读起
const bars = computed(() => current.value?.bars || waveStartBars(wave.value))
function barFor(side) {
  const bar = bars.value?.[side]
  return bar ? resumedBar(bar) : null
}
const you = computed(() => shown.value?.you || { hp: Number(wave.value?.hp0) || 0, mp: Number(wave.value?.mp0) || 0 })
// 战场中工作栏与角色使用同一帧；退出或收工后显示服务端战后数值。
watch([you, playing], ([value, active]) => {
  if (active && wave.value && !finished.value)
    emit('vitals', { id: props.battle.id, hp: value.hp, mp: value.mp, maxHp: wave.value.hpMax, maxMp: wave.value.mpMax, reviveAt: 0 })
})
const foe = computed(() => shown.value?.foe || { hp: Number(wave.value?.ehp0) || 0, mp: Number(wave.value?.emp0) || 0 })
/** 九宫格只在这波真的有多只怪时启用(服务端 foes 名单为准;旧战报没有 foes 就还是一条合计血条) */
const multiFoes = computed(() => (wave.value?.foes?.length || 0) > 1)
const foeCode = computed(() => wild.value?.code || wave.value?.foes?.[0]?.code || wave.value?.code || wave.value?.monster)
const duel = computed(() => !props.textMode && !wild.value && !multiFoes.value && !!foeCode.value)
const seek = ref(0)
function resumedBar(bar) {
  const elapsed = seek.value - bar.start
  const key = cursor.wave + ':' + bar.key
  if (!seek.value || bar.start == null) return { ...bar, key }
  if (elapsed < 0) return { ...bar, key, delay: Math.min(bar.delay || 0, -elapsed) }
  const from = (bar.from || 0) + (1 - (bar.from || 0)) * Math.min(1, elapsed / bar.ms)
  return { ...bar, key, from, ms: Math.max(1, bar.end - seek.value), delay: 0 }
}
const formationFoes = computed(() =>
  (shown.value?.foes || waveFoes(wave.value)).map((foe) => (foe.bar ? { ...foe, bar: resumedBar(foe.bar) } : foe)),
)
const foeCount = computed(() => waveCount(wave.value))
const casts = computed(() => waveCasts(wave.value))
const landscape = computed(() => battleTerrain(props.battle?.region))
const progress = computed(
  () => (100 * (cursor.wave + (cursor.step + 1) / Math.max(1, frames.value.length))) / Math.max(1, waves.value.length),
)
const impact = computed(() => {
  let f = current.value
  if (f?.kind === EVENT_KIND.END) {
    const prior = frames.value[cursor.step - 1]
    if (prior?.atMs !== f.atMs) return null
    f = prior
  }
  if (!f || !(f.value > 0) || f.skill === 'ART_GUARD') return null
  const type = props.table?.get(f.skill)?.type
  const recovery =
    [EVENT_KIND.HEAL, EVENT_KIND.EAT, EVENT_KIND.RESTORE_MP].includes(f.kind) || (f.kind === EVENT_KIND.SKILL && type === 'RESTORE')
  const side = hitSide(f, props.table?.get(f.skill))
  if (!recovery && !side) return null
  return {
    enemy: recovery ? f.actor === 1 : side === 'foe',
    recovery,
    name: f.kind === EVENT_KIND.SKILL ? skillName(f.skill) : '',
    amount: (recovery ? '+' : '−') + f.value,
  }
})
const pulse = computed(() => cursor.wave + ':' + cursor.step)
const title = computed(() => {
  const def = wave.value
  const code = multiFoes.value ? def?.code : foeCode.value
  const custom = code ? props.nameOf?.(code) : ''
  return custom || def?.name || ''
})
const foeName = computed(() => title.value || t('games.homestead.battle.foe'))
const inspectLabel = computed(() => foeName.value + ' · ' + t('games.homestead.preparation.drops'))
const waveLabel = computed(() => t('games.homestead.battle.waveOf', { n: cursor.wave + 1, total: waves.value.length || 1 }))
const castLine = computed(() => {
  const frame = current.value
  if (!frame) return t('games.homestead.battle.ready')
  return labelOf(frame)
})
const tone = computed(() => (current.value ? toneOf(current.value) : ''))
const detailOpen = ref(false)
const motionPaused = computed(() => detailOpen.value || (!playing.value && !finished.value))
const detail = ref('LOG')
const detailPage = ref(1)
let resumeAfterDetails = false
const detailTabs = computed(() => [
  { key: 'LOG', name: t('games.homestead.textMode.log') },
  ...(casts.value.length ? [{ key: 'SKILLS', name: t('games.homestead.battle.tabs.skill') }] : []),
  { key: 'WAVES', name: t('games.homestead.arena.waves') },
])
// 日志给整场战报:所有波次、每一帧都列出来,不随回放进度截断
const history = computed(() => {
  if (!detailOpen.value || detail.value !== 'LOG') return []
  const rows = []
  waves.value.forEach((one, w) => {
    const info = describe(one)
    waveFrames(one, props.table).forEach((frame, i) => rows.push({ key: w + ':' + i, waveIndex: w, frame, effect: info?.pulse(i) }))
  })
  return rows
})
const rowsPerPage = 3
const firstRow = computed(() => (detailPage.value - 1) * rowsPerPage)
const visibleHistory = computed(() =>
  history.value.map(({ key, waveIndex, frame, effect }) => {
    const waveText = t('games.homestead.battle.waveOf', { n: waveIndex + 1, total: waves.value.length })
    const time = t('games.homestead.combatTime.seconds', { s: (frame.atMs / 1000).toFixed(1) })
    return { key, time: waveText + ' · ' + time, text: [labelOf(frame), effect].filter(Boolean).join(' · '), tone: toneOf(frame) }
  }),
)
const visibleWaves = computed(() =>
  waves.value
    .slice(firstRow.value, firstRow.value + rowsPerPage)
    .map((one, i) => ({ one, index: firstRow.value + i, info: describe(one), recovery: waveRecovery(one, t) })),
)
const detailSkill = computed(() => casts.value[detailPage.value - 1])
const pageCount = computed(() => {
  if (detail.value === 'LOG') return 1
  return detail.value === 'SKILLS' ? casts.value.length : Math.ceil(waves.value.length / rowsPerPage)
})
function chooseDetail(key) {
  detail.value = key
  detailPage.value = key === 'WAVES' ? Math.floor(cursor.wave / rowsPerPage) + 1 : 1
}
function showDetails(key) {
  resumeAfterDetails = playing.value
  if (playing.value) toggle()
  chooseDetail(key)
  detailOpen.value = true
}
function closeDetails() {
  detailOpen.value = false
  if (resumeAfterDetails && !playing.value && !finished.value) toggle()
  resumeAfterDetails = false
}

function inspectWave(code) {
  closeDetails()
  emit('inspect-monster', code)
}

function toneOf(frame) {
  if ([EVENT_KIND.HEAL, EVENT_KIND.EAT, EVENT_KIND.RESTORE_MP].includes(frame.kind)) return 'heal'
  if (frame.kind === EVENT_KIND.BUFF) return 'buff'
  if (frame.kind === EVENT_KIND.END) return frame.value > 0 ? 'win' : 'loss'
  return 'hit'
}

function skillName(code) {
  if (code?.startsWith('ART_')) return art(code.slice(4) + '.n')
  return pickName(props.table?.get(code), props.locale) || code
}

function skillTitle(code) {
  const def = props.table?.get(code)
  if (!def) return code
  const desc = pickDesc(def, props.locale)
  const shape = def.shape ? t('games.homestead.shape.' + def.shape) : ''
  const cast = def.castMs ? t('games.homestead.battle.castTime', { s: (Number(def.castMs) / 1000).toFixed(1) }) : ''
  const cd = def.cdMs ? t('games.homestead.combatTime.cd', { s: def.cdMs / 1000 }) : ''
  return [shape, cast, cd, desc].filter(Boolean).join(' · ')
}

const skillMp = (code) => Number(props.table?.get(code)?.mp) || 0
const cooldown = (code) => Number(current.value?.cds?.[code]) || 0

function labelOf(frame) {
  if (frame.skill === 'ART_GUARD') return art('absorb', { n: frame.value })
  const source = frame.actor === 1 ? frame.foes?.find((one) => one.slot === frame.actorSlot) : null
  const who =
    frame.actor === 1
      ? (source?.code && props.nameOf?.(source.code)) || source?.name || t('games.homestead.battle.foe')
      : t('games.homestead.battle.you')
  const name = skillName(frame.skill)
  switch (frame.kind) {
    case EVENT_KIND.CAST:
      return t('games.homestead.battle.castingSkill', { who, name })
    case EVENT_KIND.CONTROL:
      return t('games.homestead.combatTime.control', { who, status: t('games.homestead.combatTime.' + frame.skill), s: frame.value / 1000 })
    case EVENT_KIND.INTERRUPT:
      return t('games.homestead.combatTime.interrupted', { who, name })
    case EVENT_KIND.BASIC:
      return frame.value > 0 ? t('games.homestead.battle.basic', { who, n: frame.value }) : t('games.homestead.battle.basicMiss', { who })
    case EVENT_KIND.SKILL: {
      const def = props.table?.get(frame.skill)
      if (def?.type === 'RESTORE') return t('games.homestead.battle.restore', { who, n: frame.value })
      if (def?.type === 'ATTACK' || !def)
        return frame.value > 0
          ? t('games.homestead.battle.skillHit', { who, name, n: frame.value })
          : t('games.homestead.battle.skillMiss', { who, name })
      return t('games.homestead.battle.buff', { who, name })
    }
    case EVENT_KIND.RESTORE_MP:
      return t('games.homestead.meal.mana', { who, n: frame.value })
    case EVENT_KIND.HEAL:
      return t('games.homestead.battle.heal', { who, n: frame.value })
    case EVENT_KIND.BUFF:
      return t('games.homestead.battle.buff', { who, name })
    case EVENT_KIND.DOT:
      return t('games.homestead.battle.dot', { name, n: frame.value })
    case EVENT_KIND.EAT:
      return t('games.homestead.battle.eat', { who, n: frame.value })
    case EVENT_KIND.REFLECT:
      return t('games.homestead.battle.reflect', { n: frame.value })
    case EVENT_KIND.END:
      return frame.value > 0 ? t('games.homestead.battle.win') : t('games.homestead.battle.loss')
    default:
      return ''
  }
}

const dotClass = (index) => {
  if (index > cursor.wave) return 'todo'
  if (index < cursor.wave) return waves.value[index]?.won ? 'won' : 'lost'
  return current.value?.kind === EVENT_KIND.END ? (current.value.value > 0 ? 'won' : 'lost') : 'now'
}

function schedule(ms) {
  clearTimer()
  remainingMs = Math.max(0, ms)
  startedAt = performance.now()
  timer = setTimeout(tick, remainingMs)
}

function clearTimer() {
  if (timer) clearTimeout(timer)
  timer = null
}

function pose(cue) {
  motion.value = cue
  strike.value++
}

function resetMotion() {
  clearTimeout(finishTimer)
  finishTimer = null
  motion.value = undefined
  strike.value = 0
}

// 同刻的出手、反伤、控制一起播放。一次计时只走到下一个不同的时间点。
function beginFrame(index) {
  const atMs = frames.value[index].atMs
  do {
    const frame = frames.value[index]
    audio?.combat(frame, props.table?.get(frame.skill), wave.value?.wild?.pulses?.[index] || 0, weapon.value, wave.value?.wild?.style)
    if (!props.textMode && cues.value[index]) pose(cues.value[index])
  } while (frames.value[++index]?.atMs === atMs)
  cursor.step = index - 1
  schedule(frameDuration(current.value, frames.value[index]))
}

function tick() {
  timer = null
  if (!playing.value) return

  if (cursor.step + 1 < frames.value.length) {
    beginFrame(cursor.step + 1)
    return
  }
  if (cursor.wave + 1 < waves.value.length) {
    resetMotion()
    cursor.wave++
    seek.value = 0
    cursor.step = -1
    schedule(frames.value[0]?.atMs || 0)
    return
  }
  finish()
}

function finish() {
  clearTimer()
  playing.value = false
  finished.value = true
  // 最后一击和结局可能同刻到达。收势只接在角色动作后，不推迟结算、下一轮或 done。
  const last = motion.value
  if (last?.finish) finishTimer = setTimeout(() => pose(last.finish), last.duration)
  if (props.battle?.id && props.battle.id !== doneId) {
    doneId = props.battle.id
    emit('done', props.battle.id)
  }
}

/** 减少动效偏好下不逐帧播,直接落到最后一帧 */
function jumpToEnd() {
  clearTimer()
  playing.value = false
  finished.value = true
  cursor.wave = Math.max(0, waves.value.length - 1)
  cursor.step = Math.max(-1, (waveFrames(waves.value[cursor.wave], props.table).length || 1) - 1)
  finish()
}

const reduced = () => typeof window !== 'undefined' && !!window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches

function restart() {
  clearTimer()
  detailOpen.value = false
  resumeAfterDetails = false
  resetMotion()
  cursor.wave = 0
  cursor.step = -1
  finished.value = !waves.value.length
  playing.value = false
  if (!waves.value.length) return
  if (reduced()) {
    jumpToEnd()
    return
  }
  playing.value = true
  const { wave, offset } = replayPosition(waves.value, props.elapsed)
  cursor.wave = wave
  seek.value = offset
  if (offset > 0) cursor.step = frames.value.findLastIndex((row) => row.atMs <= offset)
  if (cursor.step >= 0 && cursor.step === frames.value.length - 1) {
    tick()
    return
  }
  schedule(Math.max(0, (frames.value[cursor.step + 1]?.atMs || 0) - offset))
}

/** 只用于「打开详情弹窗时暂停、关掉继续」,不做加速/跳过 */
function toggle() {
  if (playing.value) {
    remainingMs = Math.max(0, remainingMs - (performance.now() - startedAt))
    clearTimer()
    playing.value = false
  } else {
    playing.value = true
    schedule(remainingMs)
  }
}

watch(
  () => props.battle?.id,
  (id, before) => {
    if (id !== before) restart()
  },
)
defineExpose({ jumpToEnd })
onMounted(restart)
onBeforeUnmount(() => {
  clearTimer()
  resetMotion()
})
</script>
<style scoped>
.bs-player {
  min-width: 0;
}
.bs-character {
  position: relative;
  width: min(100%, 158px);
  aspect-ratio: 1;
  margin-inline: auto;
}
.bs-character .bs-figure {
  width: 100%;
  height: 100%;
}
.bs-stage {
  container: combat-stage / inline-size;
  --bs-mp: #5b7fb9;
  display: grid;
  gap: 10px;
  min-width: 0;
}
.bs-head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
}
.bs-title {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: baseline;
  min-width: 0;
}
.bs-chip {
  padding: 0 8px;
  font-size: 12px;
  color: var(--color-text-secondary);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  font-variant-numeric: tabular-nums;
  min-height: 28px;
  background: var(--color-card);
  cursor: pointer;
}
.bs-controls {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.bs-arena {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr);
  gap: 10px;
  align-items: center;
  padding: 12px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgba(var(--color-brand-rgb), 0.04);
  container-type: inline-size;
}
/* 窄容器(手机竖屏)把九宫格挪到玩家条下面,不再挤在右半边 */
@container (max-width: 520px) {
  .bs-arena {
    grid-template-columns: minmax(0, 1fr);
  }
  .bs-vs {
    justify-self: center;
  }
}
.bs-arena > .bs-side:last-child {
  text-align: end;
}
.bs-vs {
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.08em;
  color: var(--color-text-tertiary);
}
.bs-cast {
  height: 22px;
  margin: 0;
  overflow: hidden;
  font-size: 15px;
  font-weight: 600;
  line-height: 22px;
  white-space: nowrap;
  text-overflow: ellipsis;
  animation: bs-pop 0.3s ease-out;
}
.bs-cast.hit {
  color: var(--color-danger);
}
.bs-cast.heal {
  color: var(--color-green);
}
.bs-cast.buff {
  color: var(--color-warning);
}
.bs-cast.win {
  color: var(--color-green);
}
.bs-cast.loss {
  color: var(--color-danger);
}
.bs-history {
  display: grid;
  gap: 7px;
  margin: 10px 0 0;
  padding: 0;
  list-style: none;
  font-size: 13px;
  line-height: 1.4;
}
.bs-history small,
.bs-wave-list small,
.bs-skill-detail span {
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.bs-history small {
  display: block;
}
.bs-history li.heal,
.bs-history li.win {
  color: var(--color-green);
}
.bs-history li.loss {
  color: var(--color-danger);
}
.bs-wave-list,
.bs-skill-detail {
  display: grid;
  gap: 6px;
  margin-top: 10px;
}
.bs-wave-list > div,
.bs-pages {
  display: flex;
  align-items: center;
  gap: 8px;
}
.bs-pages {
  justify-content: center;
}
.bs-note,
.bs-skill-detail p {
  margin: 6px 0 0;
}
.bs-wave-list small {
  margin-inline-start: auto;
}
@media (max-height: 530px) and (orientation: landscape) {
  .bs-stage {
    gap: 4px;
  }
  .bs-character {
    width: min(100%, 104px);
  }
  .bs-arena {
    grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr);
    gap: 6px;
    padding: 4px 8px;
  }
  .bs-title,
  .bs-head,
  .bs-controls {
    gap: 4px;
  }
  .bs-chip,
  .bs-controls .hs-mini {
    min-height: 26px;
    padding: 2px 6px;
    font-size: 12px;
  }
  .bs-cast {
    height: 18px;
    font-size: 13px;
    line-height: 18px;
  }
}
.bs-dot {
  min-width: 20px;
  padding: 0 4px;
  font-size: 11px;
  line-height: 20px;
  text-align: center;
  color: var(--color-text-secondary);
  border: 1px solid var(--color-border);
  border-radius: 10px;
  font-variant-numeric: tabular-nums;
}
.bs-dot.won {
  color: var(--color-green);
  border-color: currentColor;
}
.bs-dot.lost {
  color: var(--color-danger);
  border-color: currentColor;
}
.bs-dot.now {
  color: var(--color-text);
  border-color: var(--gs-accent);
}
.bs-dot.todo {
  opacity: 0.5;
}
@keyframes bs-pop {
  from {
    opacity: 0;
    transform: translateY(4px);
  }
  to {
    opacity: 1;
    transform: none;
  }
}
@media (prefers-reduced-motion: reduce) {
  .bs-cast {
    animation: none;
  }
}
@media (max-width: 560px) and (orientation: portrait) {
  .bs-arena {
    grid-template-columns: minmax(0, 1fr);
  }
  .bs-vs {
    display: none;
  }
  .bs-arena > .bs-side:last-child {
    text-align: start;
  }
}
/* 多怪时给阵列更宽的右栏。竖屏把角色和状态并排放在阵列上方。 */
@container combat-stage (min-width: 521px) {
  .bs-arena.bs-group {
    grid-template-columns: minmax(0, 0.8fr) auto minmax(0, 1.2fr);
  }
}
@container combat-stage (max-width: 520px) {
  .bs-arena.bs-group {
    grid-template-columns: minmax(0, 1fr);
    gap: 6px;
    padding: 6px;
  }
  .bs-group .bs-vs {
    display: none;
  }
  .bs-group:not(.bs-text) .bs-player {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 2fr);
    align-items: center;
    gap: 6px;
  }
}
/* 单挑即便在窄屏也按同一基线比较双方。多怪阵形与山海奇境保留各自布局。 */
.bs-arena.bs-duel {
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px 12px;
}
.bs-duel .bs-player {
  display: contents;
}
.bs-duel .bs-character {
  grid-area: 1 / 1;
  width: min(94%, 144px);
}
.bs-arena .bs-foe-portrait {
  grid-area: 1 / 2;
  place-self: center;
  width: min(72%, 106px);
  height: auto;
  aspect-ratio: 1;
}
.bs-inspect {
  display: grid;
  padding: 0;
  border: 0;
  border-radius: 8px;
  background: transparent;
  cursor: pointer;
}
.bs-inspect:is(:focus-visible, :hover) {
  outline: 2px solid var(--gs-accent, var(--color-brand));
}
.bs-foe-portrait .bestiary-portrait {
  width: 100%;
  height: 100%;
}
.bs-inline-foe .bestiary-portrait {
  width: 28px;
  height: 28px;
  flex: none;
}
.bs-duel .bs-foe-portrait .beaten {
  opacity: 0.65;
  filter: grayscale(1);
}
.bs-duel .bs-vs {
  display: block;
  grid-area: 1 / 1 / 2 / -1;
  place-self: center;
  color: var(--color-text-secondary);
}
.bs-duel .bs-side {
  grid-row: 2;
  align-self: stretch;
  grid-template-rows: 1fr repeat(3, auto);
}
.bs-duel .bs-player .bs-side {
  grid-column: 1;
}
.bs-duel > .bs-side:last-child {
  grid-column: 2;
  text-align: end;
}
@media (max-height: 530px) and (orientation: landscape) {
  .bs-duel .bs-character {
    width: min(100%, 90px);
  }
  .bs-arena .bs-foe-portrait {
    width: min(70%, 65px);
  }
}
/* 奇境单挑共用一幅场景。背景保持 4:1 裁中，血条独立占行，窄屏也能并排比较。 */
.bs-arena.bs-illustrated {
  --wild-h: clamp(100px, 25cqi, 162px);
  grid-template-columns: repeat(2, minmax(0, 1fr));
  align-items: start;
  gap: 8px 14px;
  padding: 8px;
}
.bs-scene {
  grid-area: 1 / 1 / 2 / -1;
  position: relative;
  height: var(--wild-h);
  border-radius: 6px;
  overflow: hidden;
}
.bs-scene i {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  width: max(100%, calc(var(--wild-h) * 4));
  aspect-ratio: 4;
}
.bs-illustrated .bs-player {
  display: contents;
}
.bs-illustrated .bs-character,
.bs-opponent {
  grid-area: 1 / 1;
  justify-self: center;
  align-self: center;
  position: relative;
  height: var(--wild-h);
  max-width: 100%;
}
.bs-illustrated .bs-character {
  width: 100%;
  aspect-ratio: auto;
  filter: drop-shadow(0 2px 2px var(--color-card));
}
.bs-opponent {
  grid-column: 2;
  display: grid;
  place-items: center;
  aspect-ratio: 1;
}
.bs-beast {
  width: 86%;
  aspect-ratio: 1;
  border-radius: 40%;
  background-color: color-mix(in srgb, var(--color-card) 64%, transparent);
  box-shadow: 0 0 0 3px var(--hs-line, var(--color-border));
}
.bs-beast.charged {
  box-shadow:
    0 0 0 3px var(--color-warning),
    0 0 18px var(--color-warning);
}
.bs-beast.beaten {
  opacity: 0.65;
  filter: grayscale(1);
}
.bs-illustrated .bs-vs {
  display: block;
  grid-area: 1 / 1 / 2 / -1;
  place-self: center;
  position: relative;
  padding: 4px 8px;
  border-radius: 12px;
  background: var(--hs-paper, var(--color-card));
  color: var(--color-text);
}
.bs-illustrated .bs-side {
  grid-row: 2;
  align-self: stretch;
  grid-template-rows: 1fr repeat(3, auto);
}
.bs-wild-line,
.bs-wild-line > span {
  display: flex;
  align-items: center;
  gap: 4px 8px;
  flex-wrap: wrap;
}
.bs-wild-line {
  grid-column: 1 / -1;
  justify-content: space-between;
  font-size: 13px;
  line-height: 1.5;
  font-variant-numeric: tabular-nums;
}
.bs-wild-line b {
  padding: 2px 8px;
  color: var(--color-text-secondary);
  background: var(--color-card);
  border-radius: 6px;
}
.bs-wild-line .active {
  color: var(--color-green);
  box-shadow: inset 0 0 0 1px currentColor;
}
.bs-wild-line .bs-mechanic.active {
  color: var(--color-danger);
}
.bs-wave-wild {
  display: grid;
  gap: 2px;
}
.bs-wave-wild small {
  margin: 0;
}
@media (prefers-reduced-motion: no-preference) {
  .bs-beast.hurt {
    animation: bs-recoil 0.28s ease-out;
  }
  .bs-wild-line .active {
    animation: bs-pop 0.24s ease-out;
  }
}
@keyframes bs-recoil {
  35% {
    transform: translateX(6%) rotate(5deg);
  }
}
@media (max-height: 530px) and (orientation: landscape) {
  .bs-arena.bs-illustrated {
    --wild-h: 76px;
    gap: 5px 10px;
    padding: 4px;
  }
}
</style>

<style scoped>
.bs-arena:not(.bs-text) {
  position: relative;
  isolation: isolate;
  overflow: hidden;
  border-radius: 16px;
}

.shot {
  display: none;
}
@media (prefers-reduced-motion: no-preference) {
  .bs-duel .shot {
    display: block;
    position: absolute;
    left: 77%;
    top: 32%;
    width: 26%;
    height: 3px;
    box-shadow: 0 0 6px #ffcd66;
    background: linear-gradient(to right, transparent, #fffadf);
    animation: flight 0.25s ease-in 0.39s both;
  }
  .shot:after {
    content: '';
    position: absolute;
    right: -5px;
    top: -3px;
    border: 5px solid transparent;
    border-left: 10px solid #fff9db;
  }
  .bs-duel .shot.paused {
    animation-play-state: paused;
  }
  @keyframes flight {
    0% {
      opacity: 0;
    }
    10%,
    80% {
      opacity: 1;
    }
    100% {
      opacity: 0;
      transform: translateX(min(39cqw, 38vw));
    }
  }
}
.bs-landscape {
  position: absolute;
  inset: 0;
  z-index: -1;
  background: url('../../../assets/games/homestead/atlas/set-battle.webp') no-repeat;
  background-size: 303% 303%;
  box-shadow: inset 0 -45px 60px #241c1740;
}
.bs-arena.bs-duel {
  grid-template-rows: auto clamp(186px, 39vh, 450px);
}
.bs-duel .bs-character,
.bs-duel .bs-foe-portrait {
  grid-row: 2;
  align-self: end;
  margin-bottom: 3%;
  filter: drop-shadow(0 6px 5px #34231670);
}
.bs-duel .bs-character {
  width: min(95%, 335px, 38vh);
}
.bs-duel .bs-foe-portrait {
  width: min(85%, 220px, 32vh);
}
.bs-duel .bs-side {
  grid-row: 1;
}
.bs-arena:not(.bs-text, .bs-wild) .bs-side,
.bs-group:not(.bs-text) .bs-player {
  background: color-mix(in srgb, var(--color-bg) 91%, transparent);
  padding: 8px;
  border-radius: 10px;
}
.bs-duel .bs-vs {
  display: none;
}
.bs-impact,
.bs-track {
  position: absolute;
  pointer-events: none;
  z-index: var(--z-content);
}
.bs-track {
  inset: auto 0 0;
  height: 5px;
  background: #1a2222a6;
}
.bs-track i {
  display: block;
  height: 100%;
  background: #ffcf77;
  transition: width 0.2s;
}
.bs-impact {
  bottom: 42%;
  left: 25%;
  transform: translateX(-50%);
  text-align: center;
  color: #ffb5a2;
  font-size: clamp(23px, 5cqw, 42px);
  line-height: 1.15;
  text-shadow:
    0 2px 3px #311b0c,
    0 0 6px #311b0c;
  animation: hit-rise 1s both;
}
.bs-impact.enemy {
  left: 75%;
  color: #ffe49e;
}
.bs-impact.recovery {
  color: #acfdb8;
}
.bs-impact small {
  display: block;
  font-size: 15px;
}
.rise-leave-active {
  transition: opacity 0.24s;
}
.rise-leave-to {
  opacity: 0;
}
@keyframes hit-rise {
  0% {
    transform: translate(-50%, 10px) scale(0.8);
  }
  20% {
    transform: translate(-50%, -6px) scale(1.12);
  }
  65% {
    opacity: 1;
  }
  100% {
    opacity: 0;
    transform: translate(-50%, -50px);
  }
}
@media (prefers-reduced-motion: reduce) {
  .bs-impact {
    animation: none;
  }
  .bs-track i {
    transition: none;
  }
}
</style>
