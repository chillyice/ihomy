<template>
  <section class="bs-stage">
    <header class="bs-head">
      <div class="bs-title">
        <b>{{ title }}</b>
        <span class="bs-chip">{{ waveLabel }}</span>
      </div>
      <div class="bs-controls">
        <button type="button" class="hs-mini" @click="toggle">
          {{ playing ? $t('games.homestead.battle.pause') : $t('games.homestead.battle.resume') }}
        </button>
        <button type="button" class="hs-mini" @click="cycleRate">{{ $t('games.homestead.battle.rate', { n: rate }) }}</button>
        <button type="button" class="hs-mini" @click="skip">{{ $t('games.homestead.battle.skip') }}</button>
      </div>
    </header>
    <div class="bs-arena">
      <BattleBar
        tone="you"
        :name="$t('games.homestead.battle.you')"
        :hp="you.hp"
        :hp-max="Number(wave?.hpMax) || 0"
        :mp="you.mp"
        :mp-max="Number(wave?.mpMax) || 0"
        :casting="casting > 0 && !!current && current.actor === 0"
        :cast-ms="casting"
        :cast-key="pulse"
        :paused="!playing"
      />
      <span class="bs-vs" aria-hidden="true">VS</span>
      <BattleBar
        tone="foe"
        :name="foeName"
        :boss="!!wave?.boss"
        :count="foeCount"
        :hp="foe.hp"
        :hp-max="Number(wave?.ehpMax) || 0"
        :mp="foe.mp"
        :mp-max="Number(wave?.empMax) || 0"
        :casting="casting > 0 && !!current && current.actor === 1"
        :cast-ms="casting"
        :cast-key="pulse"
        :paused="!playing"
      />
    </div>
    <div v-if="casts.length" class="bs-skills">
      <span
        v-for="code in casts"
        :key="code"
        class="bs-skill"
        :class="{ cast: lastCast === code, cooling: cooldown(code) > 0 }"
        :title="skillTitle(code)"
      >
        <b>{{ skillName(code) }}</b>
        <em>{{ $t('games.homestead.battle.manaNeed', { n: skillMp(code) }) }}</em>
        <i v-if="cooldown(code) > 0">{{ cooldown(code) }}</i>
      </span>
    </div>
    <p :key="pulse" class="bs-cast" :class="tone">{{ castLine }}</p>
    <ol class="bs-feed">
      <li v-for="row in feed" :key="row.key" :class="row.tone">{{ row.text }}</li>
    </ol>
    <div class="bs-waves">
      <span v-for="(one, index) in waves" :key="index" class="bs-dot" :class="dotClass(index)" :title="dotTitle(one, index)">
        {{ index + 1 }}
      </span>
    </div>
  </section>
</template>
<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { pickDesc, pickName } from '@/utils/games/homestead.js'
import { CAST_HOLD_MS, EVENT_KIND, castMs, frameDuration, waveCasts, waveCount, waveFrames } from '@/utils/games/homesteadBattle.js'
import BattleBar from './BattleBar.vue'

const props = defineProps({
  battle: Object,
  // code → 主动战斗技能定义(skillTable 的产物),日志里只有技能码
  table: Object,
  // 怪物/地点显示名(动作表里带中英名与昵称)
  nameOf: Function,
  locale: { type: String, default: 'zh-CN' },
})
const emit = defineEmits(['done'])
const { t } = useI18n()

const WAVE_GAP_MS = 720

const waves = computed(() => props.battle?.waves || [])
/** phase:cast = 正在读条(血量还是上一手的结果),settle = 读条结束、这一手已结算 */
const cursor = reactive({ wave: 0, step: -1, phase: 'settle' })
const playing = ref(false)
const rate = ref(1)
const finished = ref(false)
let timer = null
let doneId = ''

const wave = computed(() => waves.value[cursor.wave] || null)
const frames = computed(() => waveFrames(wave.value, props.table))
const current = computed(() => frames.value[cursor.step] || null)
/** 正在读条的那一手要多久;0 = 这一帧是即时结算 */
const casting = computed(() => (cursor.phase === 'cast' ? castMs(current.value, props.table) : 0))
/** 画面上已经落定的那一手(读条中显示上一条,读条结束才换成新结果) */
const shown = computed(() => (cursor.phase === 'cast' ? frames.value[cursor.step - 1] || null : current.value))
const you = computed(() => shown.value?.you || { hp: Number(wave.value?.hp0) || 0, mp: Number(wave.value?.mp0) || 0 })
const foe = computed(() => shown.value?.foe || { hp: Number(wave.value?.ehp0) || 0, mp: Number(wave.value?.emp0) || 0 })
const foeCount = computed(() => waveCount(wave.value))
const casts = computed(() => waveCasts(wave.value))
const pulse = computed(() => cursor.wave + ':' + cursor.step + ':' + cursor.phase)
const title = computed(() => {
  const def = wave.value
  const custom = def?.code ? props.nameOf?.(def.code) : ''
  return custom || def?.name || ''
})
const foeName = computed(() => title.value || t('games.homestead.battle.foe'))
const waveLabel = computed(() => t('games.homestead.battle.waveOf', { n: cursor.wave + 1, total: waves.value.length || 1 }))
const lastCast = computed(() => (current.value?.skill ? current.value.skill : ''))
const castLine = computed(() => {
  const frame = current.value
  if (!frame) return t('games.homestead.battle.ready')
  if (cursor.phase === 'cast') {
    const who = frame.actor === 1 ? t('games.homestead.battle.foe') : t('games.homestead.battle.you')
    return frame.skill
      ? t('games.homestead.battle.castingSkill', { who, name: skillName(frame.skill) })
      : t('games.homestead.battle.castingBasic', { who })
  }
  return labelOf(frame)
})
const tone = computed(() => {
  const frame = current.value
  if (!frame) return ''
  if (frame.kind === EVENT_KIND.BUFF) return 'buff'
  if (frame.kind === EVENT_KIND.END) return frame.value > 0 ? 'win' : 'loss'
  if (frame.kind === EVENT_KIND.HEAL || frame.kind === EVENT_KIND.EAT) return 'heal'
  return 'hit'
})
const feed = computed(() => {
  const rows = []
  const limit = Math.min(cursor.phase === 'cast' ? cursor.step : cursor.step + 1, frames.value.length)
  for (let i = limit - 1; i >= 0 && rows.length < 6; i--) {
    const frame = frames.value[i]
    rows.push({ key: i, text: labelOf(frame), tone: toneOf(frame) })
  }
  return rows
})

function toneOf(frame) {
  if (frame.kind === EVENT_KIND.HEAL || frame.kind === EVENT_KIND.EAT) return 'heal'
  if (frame.kind === EVENT_KIND.BUFF) return 'buff'
  if (frame.kind === EVENT_KIND.END) return frame.value > 0 ? 'win' : 'loss'
  return 'hit'
}

function skillName(code) {
  return pickName(props.table?.get(code), props.locale) || code
}

function skillTitle(code) {
  const def = props.table?.get(code)
  if (!def) return code
  const desc = pickDesc(def, props.locale)
  const cast = def.castMs ? t('games.homestead.battle.castTime', { s: (Number(def.castMs) / 1000).toFixed(1) }) : ''
  const cd = def.cdTurns ? t('games.homestead.battle.cdTurns', { n: def.cdTurns }) : ''
  return [skillName(code), cast, cd, desc].filter(Boolean).join(' · ')
}

const skillMp = (code) => Number(props.table?.get(code)?.mp) || 0
const cooldown = (code) => Number(current.value?.cds?.[code]) || 0

function labelOf(frame) {
  const who = frame.actor === 1 ? t('games.homestead.battle.foe') : t('games.homestead.battle.you')
  const name = skillName(frame.skill)
  switch (frame.kind) {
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
const dotTitle = (one, index) => (one?.code ? props.nameOf?.(one.code) || one.name : '') + ' · ' + (index + 1)

function schedule(ms) {
  clearTimer()
  timer = setTimeout(tick, Math.max(120, ms / rate.value))
}

function clearTimer() {
  if (timer) clearTimeout(timer)
  timer = null
}

/** 开始播放第 index 帧:要先读条的就停在 cast,即时结算的直接落到 settle */
function beginFrame(index) {
  cursor.step = index
  const frame = frames.value[index]
  const cast = castMs(frame, props.table)
  if (cast > 0) {
    cursor.phase = 'cast'
    schedule(cast)
    return
  }
  cursor.phase = 'settle'
  schedule(frameDuration(frame, props.table))
}

function tick() {
  timer = null
  if (!playing.value) return
  if (cursor.phase === 'cast') {
    cursor.phase = 'settle'
    schedule(CAST_HOLD_MS)
    return
  }
  if (cursor.step + 1 < frames.value.length) {
    beginFrame(cursor.step + 1)
    return
  }
  if (cursor.wave + 1 < waves.value.length) {
    cursor.wave++
    cursor.step = -1
    cursor.phase = 'settle'
    schedule(WAVE_GAP_MS)
    return
  }
  finish()
}

function finish() {
  clearTimer()
  playing.value = false
  finished.value = true
  if (props.battle?.id && props.battle.id !== doneId) {
    doneId = props.battle.id
    emit('done', props.battle.id)
  }
}

function skip() {
  clearTimer()
  playing.value = false
  finished.value = true
  cursor.wave = Math.max(0, waves.value.length - 1)
  cursor.step = Math.max(-1, (waveFrames(waves.value[cursor.wave], props.table).length || 1) - 1)
  cursor.phase = 'settle'
  finish()
}

const reduced = () => typeof window !== 'undefined' && !!window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches

function restart() {
  clearTimer()
  cursor.wave = 0
  cursor.step = -1
  cursor.phase = 'settle'
  finished.value = !waves.value.length
  playing.value = false
  if (!waves.value.length) return
  if (reduced()) {
    skip()
    return
  }
  playing.value = true
  schedule(WAVE_GAP_MS)
}

function toggle() {
  if (finished.value) {
    restart()
    return
  }
  playing.value = !playing.value
  if (playing.value) schedule(cursor.phase === 'cast' ? casting.value : CAST_HOLD_MS)
  else clearTimer()
}

function cycleRate() {
  rate.value = rate.value >= 4 ? 1 : rate.value * 2
  if (playing.value) schedule()
}

watch(
  () => props.battle?.id,
  (id, before) => {
    if (id !== before) restart()
  },
)
onMounted(restart)
onBeforeUnmount(clearTimer)
</script>
<style scoped>
.bs-stage {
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
.bs-title b {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.bs-chip {
  padding: 0 8px;
  font-size: 12px;
  color: var(--color-text-secondary);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  font-variant-numeric: tabular-nums;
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
.bs-skills {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.bs-skill {
  position: relative;
  display: inline-grid;
  gap: 1px;
  padding: 4px 10px;
  font-size: 12px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-card);
}
.bs-skill b {
  font-weight: 600;
}
.bs-skill em {
  font-style: normal;
  color: var(--color-text-tertiary);
}
.bs-skill i {
  position: absolute;
  inset: -6px -6px auto auto;
  min-width: 18px;
  padding: 0 4px;
  font-size: 11px;
  font-style: normal;
  line-height: 18px;
  color: var(--color-card);
  text-align: center;
  background: var(--color-text-secondary);
  border-radius: 9px;
}
.bs-skill.cooling {
  opacity: 0.55;
}
.bs-skill.cast {
  border-color: var(--gs-accent);
  box-shadow: 0 0 0 2px rgba(var(--color-brand-rgb), 0.18);
}
.bs-cast {
  min-height: 22px;
  margin: 0;
  font-size: 15px;
  font-weight: 600;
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
.bs-feed {
  display: grid;
  gap: 2px;
  margin: 0;
  padding: 0 0 0 18px;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.bs-feed li.heal {
  color: var(--color-green);
}
.bs-feed li.hit {
  color: var(--color-text-secondary);
}
.bs-waves {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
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
@media (max-width: 560px) {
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
</style>
