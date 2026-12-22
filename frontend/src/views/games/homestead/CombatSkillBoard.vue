<template>
  <PageHead :art="yardPageArt.SKILLS" :title="$t('games.homestead.battle.tabs.skill')" :desc="$t('games.homestead.pageDesc.SKILLS')" />
  <div class="cs-frame">
    <div class="cs-board">
      <section class="cs-area cs-equipped">
        <header class="cs-area-head">
          <h4>{{ $t('games.homestead.battle.skillBoard.slots') }}</h4>
          <small>{{ bar.length }}/{{ maxSlots }}</small>
        </header>
        <div class="cs-slots">
          <div
            v-for="n in maxSlots"
            :key="n"
            class="cs-slot"
            :class="{ 'is-filled': bar[n - 1], 'is-drop': dropIndex === n - 1 }"
            @dragover.prevent="dropIndex = n - 1"
            @dragleave="dropIndex = -1"
            @drop.prevent.stop="dropAt(n - 1)"
          >
            <button
              v-if="bar[n - 1]"
              type="button"
              class="cs-slot-card"
              :title="skillTitleOf(bar[n - 1]) + ' · ' + triggerLabel(triggerFor(bar[n - 1]))"
              draggable="true"
              @dragstart="dragStart(bar[n - 1], n - 1, $event)"
              @dragend="dragEnd"
              @click="openDetail(bar[n - 1])"
            >
              <span class="cs-slot-index">{{ n }}</span>
              <CombatSkillIcon class="cs-slot-icon" :code="bar[n - 1]" :fallback="iconOf(bar[n - 1])" />
              <b class="cs-slot-name">{{ skillTitleOf(bar[n - 1]) }}</b>
            </button>
            <span v-else class="cs-slot-empty">{{ $t('games.homestead.battle.skillBoard.emptySlot') }}</span>
          </div>
        </div>
        <footer class="cs-footer">
          <button type="button" class="hs-mini" :disabled="busy || saving || (!bar.length && !savedBar.length)" @click="reset">
            {{ $t('games.homestead.battle.resetOrder') }}
          </button>
          <button type="button" class="hs-card-go" :disabled="busy || saving || !dirty" @click="save">
            {{ $t('games.homestead.battle.saveOrder') }}
          </button>
        </footer>

        <button v-if="suggested" type="button" class="hs-mini is-main" @click="openDetail(suggested.code)">
          {{ explain(suggested.learned ? 'add' : 'read', { name: skillTitleOf(suggested.code) }) }}
        </button>
        <p v-if="dirty" role="status" class="cs-note">{{ explain('unsaved') }}</p>
        <p v-else-if="!bar.length" class="cs-note">{{ $t('games.homestead.battle.defaultOrder') }}</p>
        <p v-else class="cs-note">{{ $t('games.homestead.battle.skillBoard.hint') }}</p>
      </section>

      <section class="cs-area cs-library" @dragover.prevent @drop.prevent="dropPool">
        <div class="cs-filter">
          <button type="button" class="hs-filter-chip" :aria-pressed="!showAll" :class="{ 'is-on': !showAll }" @click="showAll = false">
            {{ $t('games.homestead.remake.mySkills') }}
          </button>
          <button type="button" class="hs-filter-chip" :aria-pressed="showAll" :class="{ 'is-on': showAll }" @click="showAll = true">
            {{ $t('games.homestead.remake.allSkills') }}
          </button>
        </div>
        <div v-if="schoolGroups.length" class="cs-school-groups">
          <section v-for="[school, entries] in schoolGroups" :key="school" class="cs-school">
            <header class="cs-area-head">
              <h4>{{ skillName(school) }}</h4>
              <small>{{ entries.length }}</small>
            </header>
            <div class="cs-pool">
              <button
                v-for="one in entries"
                :key="one.code"
                type="button"
                class="cs-tile"
                :title="skillTitleOf(one.code) + ' · ' + tileStatus(one)"
                :class="{ 'is-in': isInUse(one), 'is-book': !one.learned && one.bookQty > 0, 'is-matched': one.affinityActive }"
                :draggable="one.learned && one.type !== 'PASSIVE'"
                @dragstart="dragStart(one.code, bar.indexOf(one.code), $event)"
                @dragend="dragEnd"
                @click="openDetail(one.code)"
              >
                <CombatSkillIcon class="cs-tile-icon" :code="one.code" :fallback="iconOf(one.code)" />
                <b>{{ skillTitleOf(one.code) }}</b>
                <small>{{ tileStatus(one) }}</small>
                <span v-if="isInUse(one)" class="cs-tile-mark" aria-hidden="true">✓</span>
              </button>
            </div>
          </section>
        </div>
        <p v-else class="cs-note">{{ $t('games.homestead.battle.skillBoard.emptyPool') }}</p>
      </section>

      <ActionDialog v-model="detailOpen" :title="$t('games.homestead.battle.skillBoard.detail')">
        <template v-if="detailSkill">
          <div class="cs-detail-head">
            <CombatSkillIcon class="cs-detail-icon" :code="detailCode" :fallback="iconOf(detailCode)" />
            <div>
              <b>{{ skillTitleOf(detailCode) }}</b>
              <small>
                {{ skillName(detailSkill.school) }}
                <template v-if="typeText && typeText !== skillName(detailSkill.school)"> · {{ typeText }}</template>
                ·
                {{
                  detailSkill.learned
                    ? $t('games.homestead.battle.skillBoard.level', { n: detailSkill.level })
                    : $t('games.homestead.workCard.level', { n: detailSkill.reqLevel })
                }}
              </small>
            </div>
          </div>
          <p v-if="detailText" class="cs-detail-desc">{{ detailText }}</p>
          <p v-if="isPassive" class="cs-note">{{ $t('games.homestead.battle.skillBoard.passiveHint') }}</p>
          <p v-if="detail?.affinity" class="cs-match" :class="{ active: detailSkill.affinityActive }">
            {{
              t('games.homestead.arsenal.match', {
                name: t('games.homestead.attackTypes.' + detail.affinity),
                effect: t('games.homestead.arsenal.' + matchStat),
              })
            }}
            <b v-if="detailSkill.affinityActive">✓ {{ t('games.homestead.arsenal.active') }}</b>
          </p>
          <dl v-if="detail && !isPassive" class="cs-detail-stats">
            <div v-if="detailSkill.effectivePowerBp && detail.type !== 'DOT'">
              <dt>{{ t('games.homestead.arsenal.' + matchStat) }}</dt>
              <dd>{{ percentText(detailSkill.effectivePowerBp) }}</dd>
            </div>
            <div v-for="line in effectLines" :key="line.stat">
              <dt>{{ line.label }}</dt>
              <dd>{{ line.amount }}</dd>
            </div>
            <div>
              <dt>{{ $t('games.homestead.battle.skillBoard.mp') }}</dt>
              <dd>{{ detail.mp }}</dd>
            </div>
            <div v-if="detail.cdMs">
              <dt>{{ $t('games.homestead.battle.skillBoard.cooldown') }}</dt>
              <dd>{{ (detail.cdMs / 1000).toFixed(1) }}s</dd>
            </div>
            <div>
              <dt>{{ $t('games.homestead.battle.skillBoard.cast') }}</dt>
              <dd>{{ (detail.castMs / 1000).toFixed(1) }}s</dd>
            </div>
            <div v-if="detail.shape">
              <dt>{{ $t('games.homestead.battle.skillBoard.shape') }}</dt>
              <dd>{{ $t('games.homestead.shape.' + detail.shape) }}</dd>
            </div>
          </dl>
          <p v-if="detailSkill.learned" class="cs-note">{{ proficiencyText }}</p>
          <div v-if="detailSkill.learned && detailSkill.studyXp" class="cs-note">
            <p>{{ isPassive ? art('bookNote') : art('practice', { n: detailSkill.castsPerXp, done: detailSkill.practice }) }}</p>
            <p>{{ $t('games.homestead.battle.bookQty', { n: detailSkill.bookQty }) }}</p>
            <button
              type="button"
              class="hs-card-go"
              :disabled="busy || !!learning || !detailSkill.unlocked || !detailSkill.bookQty"
              @click="learn(detailCode)"
            >
              {{ art('study', { n: detailSkill.studyXp }) }}
            </button>
          </div>

          <template v-if="detailIndex >= 0">
            <label class="cs-trigger">
              {{ $t('games.homestead.combatTime.trigger') }}
              <select :value="detailTrigger.kind" @change="setKind(detailCode, $event.target.value)">
                <option
                  v-for="kind in triggerKinds"
                  :key="kind"
                  :value="kind"
                  :disabled="kind === 'ON_CONTROL' && detailCode !== 'COMMON_CLEANSE'"
                >
                  {{ triggerLabel({ kind }) }}
                </option>
              </select>
              <template v-if="threshold(detailTrigger.kind)">
                <input
                  type="number"
                  min="1"
                  max="99"
                  step="1"
                  :aria-label="$t('games.homestead.combatTime.threshold')"
                  :value="(detailTrigger.value_bp || 5000) / 100"
                  @input="setThreshold(detailCode, $event.target.value)"
                />
                %
              </template>
            </label>
            <p class="cs-note">{{ art('autoHint') }}</p>
            <div class="cs-actions">
              <button type="button" class="hs-mini" :disabled="detailIndex === 0" @click="shift(-1)">
                {{ $t('games.homestead.battle.moveUp') }}
              </button>
              <button type="button" class="hs-mini" :disabled="detailIndex === bar.length - 1" @click="shift(1)">
                {{ $t('games.homestead.battle.moveDown') }}
              </button>
              <button type="button" class="hs-mini" @click="takeOut">
                {{ $t('games.homestead.battle.removeSlot') }}
              </button>
            </div>
          </template>
          <template v-else-if="detailSkill.learned && !isPassive">
            <button type="button" class="hs-card-go" :disabled="bar.length >= maxSlots" @click="assign(detailCode)">
              {{ bar.length >= maxSlots ? $t('games.homestead.battle.skillBoard.full') : $t('games.homestead.battle.skillBoard.assign') }}
            </button>
          </template>
          <template v-else-if="isPassive && detailSkill.learned">
            <p class="cs-note">{{ $t('games.homestead.battle.skillBoard.passiveOn') }}</p>
          </template>
          <template v-else>
            <template v-if="detailSkill.bookQty">
              <p class="cs-note">{{ $t('games.homestead.battle.bookQty', { n: detailSkill.bookQty }) }}</p>
              <button type="button" class="hs-card-go" :disabled="busy || !!learning || !detailSkill.unlocked" @click="learn(detailCode)">
                {{ $t('games.homestead.battle.learn') }}
              </button>
            </template>
            <template v-else>
              <p class="cs-note">{{ dirty ? explain('unsaved') : $t('games.homestead.battle.needBook') }}</p>
              <button
                v-for="source in bookSources[detailSkill.book]"
                :key="source.text"
                type="button"
                class="hs-mini book-source"
                :disabled="busy || saving || dirty"
                @click="
                  $emit('locate', source.target, { pane: 'SKILLS', name: skillTitleOf(detailCode), focus: detailCode, inputs: [], runs: 1 })
                "
              >
                <ReferenceIcon
                  :monster="source.target.monster || (source.target.type === 'wild' ? 'WILD_' + source.target.enemy : '')"
                  :code="source.target.focus"
                />
                {{ source.text }} ↗
              </button>
            </template>
          </template>
        </template>
      </ActionDialog>
    </div>
  </div>
</template>

<script setup>
import PageHead from './PageHead.vue'
import ReferenceIcon from './ReferenceIcon.vue'
import { yardPageArt } from './yardPageArt'
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useBattleGuide } from './battleGuide'
import { percentText } from '@/utils/games/homesteadStats'
import ActionDialog from './ActionDialog.vue'
import CombatSkillIcon from './CombatSkillIcon.vue'
import { artMessages } from './artMessages'
import {
  ALWAYS,
  MAX_SLOTS,
  isThresholdKind,
  skillLibrary,
  moveSkill,
  placeSkill,
  removeSkill,
  sameOrder,
  triggerAt,
  withKind,
  withThreshold,
} from '@/utils/games/combatSkillBar'

const props = defineProps({
  bookSources: { type: Object, default: () => ({}) },
  initialSkill: String,
  skills: { type: Object, default: null },
  busy: Boolean,
  skillName: { type: Function, required: true },
  skillTitleOf: { type: Function, required: true },
  battleTable: { type: Object, default: null },
  saveCombatSlots: Function,
  learnCombatSkill: Function,
})
defineEmits(['locate'])
const { t, locale } = useI18n()

const showAll = ref(false)
const fullLibrary = computed(() => skillLibrary(props.skills, true))
const schoolGroups = computed(() => (showAll.value ? fullLibrary.value : skillLibrary(props.skills)))
const explain = useBattleGuide(artMessages)
const art = (key, ...args) => explain('arts.' + key, ...args)
const suggested = computed(() => {
  const entries = schoolGroups.value.flatMap(([, list]) => list)
  const readable = entries.filter((skill) => !skill.learned && skill.unlocked && skill.bookQty > 0)
  if (readable.length) return readable.find((row) => row.code === 'COMMON_STRIKE') || readable[0]
  if (!bar.value.length) return entries.find((skill) => skill.learned && skill.type !== 'PASSIVE')
  return null
})
const isInUse = (one) => (one.type === 'PASSIVE' ? one.learned : bar.value.includes(one.code))
const maxSlots = computed(() => props.skills?.maxSlots || MAX_SLOTS)
const maxLevel = computed(() => props.skills?.maxLevel || 1)
const bar = ref([])
const triggers = ref({})
const savedBar = computed(() => props.skills?.order || [])
const saving = ref(false)
const learning = ref('')
const drag = ref(null)
const dropIndex = ref(-1)

function loadBar(state) {
  bar.value = [...(state?.order || [])]
  triggers.value = Object.fromEntries(bar.value.map((code, index) => [code, triggerAt(state?.triggers, index)]))
}
// 服务端编排变化才重载；普通状态轮询保留正在编辑的顺序和条件。
watch(
  () => JSON.stringify([props.skills?.order, props.skills?.triggers]),
  () => loadBar(props.skills),
  { immediate: true },
)
const triggerFor = (code) => triggers.value[code] || ALWAYS
const iconOf = (code) => props.battleTable?.get(code)?.icon || '✦'
const tileStatus = (one) => {
  if (one.learned)
    return one.type === 'PASSIVE'
      ? t('games.homestead.battle.skillBoard.passiveOn')
      : t('games.homestead.battle.skillBoard.level', { n: one.level })
  if (!one.unlocked) return t('games.homestead.workCard.level', { n: one.reqLevel })
  return one.bookQty ? t('games.homestead.battle.learn') : t('games.homestead.battle.noBook')
}

const triggerKinds = ['ALWAYS', 'SELF_HP_BELOW', 'SELF_MP_BELOW', 'ON_CONTROL', 'FOE_BOSS', 'FOE_GROUP', 'FOE_SINGLE']
const threshold = (kind) => isThresholdKind(kind)
function triggerLabel(trigger) {
  const kind = trigger?.kind || 'ALWAYS'
  if (kind === 'FOE_GROUP' || kind === 'FOE_SINGLE') return art(kind)
  if (!threshold(kind)) return t('games.homestead.combatTime.' + kind)
  const percent = Math.round((trigger.value_bp || 0) / 100)
  return `${t('games.homestead.combatTime.' + kind)} ${percent}%`
}

const dirty = computed(() => {
  const now = bar.value
  const before = savedBar.value
  if (!sameOrder(now, before)) return true
  return now.some((code, index) => {
    const old = triggerAt(props.skills?.triggers, index)
    const mine = triggerFor(code)
    return mine.kind !== old.kind || (mine.value_bp ?? null) !== (old.value_bp ?? null)
  })
})

function dragStart(code, from, event) {
  drag.value = { code, from }
  dropIndex.value = -1
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = 'move'
    event.dataTransfer.setData('text/plain', code)
  }
}
function dragEnd() {
  drag.value = null
  dropIndex.value = -1
}
function dropAt(index) {
  const moving = drag.value
  drag.value = null
  dropIndex.value = -1
  if (!moving) return
  bar.value = moving.from >= 0 ? moveSkill(bar.value, moving.from, index) : placeSkill(bar.value, moving.code, index, maxSlots.value)
  if (!triggers.value?.[moving.code]) triggers.value[moving.code] = { ...ALWAYS }
}
function dropPool() {
  const moving = drag.value
  drag.value = null
  dropIndex.value = -1
  if (moving && moving.from >= 0) bar.value = removeSkill(bar.value, moving.from)
}
function assign(code) {
  bar.value = placeSkill(bar.value, code, -1, maxSlots.value)
  if (!triggers.value?.[code]) triggers.value[code] = { ...ALWAYS }
}
function takeOut() {
  if (detailIndex.value < 0) return
  bar.value = removeSkill(bar.value, detailIndex.value)
}
function shift(step) {
  if (detailIndex.value < 0) return
  const to = detailIndex.value + step
  bar.value = moveSkill(bar.value, detailIndex.value, to)
}
function setKind(code, kind) {
  triggers.value[code] = withKind(triggerFor(code), kind, code)
}
function setThreshold(code, value) {
  triggers.value[code] = withThreshold(triggerFor(code), value)
}

const detailOpen = ref(false)
const detailCode = ref('')
const detail = computed(() => props.battleTable?.get(detailCode.value) || null)
const detailSkill = computed(() => fullLibrary.value.flatMap(([, entries]) => entries).find((row) => row.code === detailCode.value))
const isPassive = computed(() => detailSkill.value?.type === 'PASSIVE')
const detailIndex = computed(() => bar.value.indexOf(detailCode.value))
const detailTrigger = computed(() => triggerFor(detailCode.value))
const detailText = computed(() => {
  if (!detail.value) return ''
  return (locale.value === 'en' ? detail.value.descEn : detail.value.desc) || detail.value.desc || ''
})
const matchStat = computed(() => (detail.value?.type === 'RESTORE' ? 'mana' : detail.value?.type === 'BUFF' ? 'duration' : 'power'))
const effectLines = computed(() => {
  if (!detail.value?.affinity && !detailSkill.value?.effectMs?.some((ms, i) => ms !== detail.value?.effects?.[i]?.durationMs)) return []
  return (detail.value?.effects || []).flatMap((effect, index) => {
    const stat = effect.stat
    const instant = ['LIFESTEAL', 'CRIT', 'HIT', 'PIERCE'].includes(stat)
    const control = ['STUN', 'BLIND', 'SILENCE'].includes(stat)
    const label =
      instant || control
        ? t('games.homestead.combatTime.' + stat)
        : ['DEFENSE', 'GUARD', 'EXPOSE', 'WEAKEN'].includes(stat)
          ? t('games.homestead.arsenal.' + stat)
          : stat === 'REFLECT'
            ? t('games.homestead.combatTime.REFLECT')
            : t('games.homestead.arsenal.duration')
    const ms = detailSkill.value.effectMs?.[index] ?? effect.durationMs
    const amount = [!control && detail.value.affinity ? percentText(effect.valueBp) : '', !instant && ms ? ms / 1000 + 's' : '']
      .filter(Boolean)
      .join(' · ')
    return amount ? [{ stat, label, amount }] : []
  })
})
const typeText = computed(() => (detail.value ? t('games.homestead.battle.skillType.' + detail.value.type) : ''))
const proficiencyText = computed(() => {
  if (!detailSkill.value?.learned) return ''
  if (!detailSkill.value.xpToNext) return t('games.homestead.battle.proficiencyMax', { n: maxLevel.value })
  return `${t('games.homestead.battle.proficiency', { level: detailSkill.value.level })} · ${detailSkill.value.xp}/${detailSkill.value.xpToNext}`
})
function openDetail(code) {
  detailCode.value = code
  detailOpen.value = true
}
watch(
  () => props.initialSkill,
  (code) => {
    if (!code || !fullLibrary.value.some(([, rows]) => rows.some((row) => row.code === code))) return
    if (!schoolGroups.value.some(([, rows]) => rows.some((row) => row.code === code))) showAll.value = true
    openDetail(code)
  },
  { immediate: true },
)

async function save() {
  if (!props.saveCombatSlots || saving.value) return
  saving.value = true
  try {
    const result = await props.saveCombatSlots(
      [...bar.value],
      bar.value.map((code) => triggerFor(code)),
    )
    if (result) loadBar(result.combatSkills)
  } finally {
    saving.value = false
  }
}
// 清空自定义编排后显示服务端返回的默认栏。
async function reset() {
  if (!props.saveCombatSlots || saving.value) return
  saving.value = true
  try {
    const result = await props.saveCombatSlots([])
    if (result) loadBar(result.combatSkills)
  } finally {
    saving.value = false
  }
}
async function learn(code) {
  if (!props.learnCombatSkill || learning.value) return
  learning.value = code
  try {
    await props.learnCombatSkill(code)
  } finally {
    learning.value = ''
  }
}
</script>

<style scoped>
.cs-frame {
  width: 100%;
}
.cs-board {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
}
.cs-area {
  min-width: 0;
  display: grid;
  gap: 5px;
  align-content: start;
}
.cs-equipped {
  justify-items: start;
  text-align: start;
}
.cs-filter {
  display: flex;
  gap: 6px;
  margin-bottom: 12px;
}
.cs-area-head,
.cs-footer,
.cs-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}
.cs-area-head h4 {
  margin: 0;
  font-size: 13px;
}
.cs-note,
.cs-area-head small {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 11px;
}
.cs-slots {
  width: min(100%, 360px);
  display: grid;
  gap: 4px;
  grid-template-columns: repeat(5, minmax(0, 1fr));
}
.cs-school-groups {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 10px;
}
.cs-pool {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-start;
  gap: 4px;
}
.cs-school .cs-area-head {
  margin-bottom: 4px;
}
.cs-school .cs-area-head::after {
  content: '';
  flex: 1;
  border-top: 1px solid var(--hs-line-soft);
}
.cs-tile {
  width: 58px;
}
.cs-slot,
.cs-tile {
  box-sizing: border-box;
  position: relative;
  aspect-ratio: 1;
  min-width: 0;
  overflow: hidden;
  border: 1px solid var(--hs-line);
  border-radius: 5px;
  background: var(--color-card);
  color: var(--color-text);
}
.cs-slot {
  display: grid;
  place-items: center;
}
.cs-slot:not(.is-filled),
.cs-tile.is-book {
  border-style: dashed;
}
.cs-slot-empty {
  font-size: 10px;
  color: var(--color-text-secondary);
}
.cs-slot.is-drop,
.cs-tile.is-in {
  border-color: var(--gs-accent);
  background: color-mix(in srgb, var(--gs-accent) 9%, var(--color-card));
}
.cs-slot-card,
.cs-tile {
  display: grid;
  align-content: center;
  justify-items: center;
  gap: 1px;
  font: inherit;
  padding: 3px;
  cursor: pointer;
}
.cs-slot-card {
  width: 100%;
  height: 100%;
  border: 0;
  color: inherit;
  background: transparent;
}
.cs-slot-card[draggable],
.cs-tile[draggable='true'] {
  cursor: grab;
}
.cs-slot:focus-within,
.cs-tile:focus-visible {
  outline: 2px solid var(--gs-accent);
  outline-offset: 1px;
}
.cs-slot-index,
.cs-tile-mark {
  position: absolute;
  top: 1px;
  font-size: 10px;
}
.cs-slot-index {
  left: 3px;
  color: var(--color-text-secondary);
}
.cs-tile-mark {
  right: 3px;
  color: var(--gs-accent);
}
.cs-tile-icon,
.cs-slot-icon {
  font-size: 18px;
  line-height: 1;
}
.cs-slot-name,
.cs-tile b,
.cs-tile small {
  max-width: 100%;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  font-size: 11px;
}
.cs-tile small {
  color: var(--color-text-secondary);
  font-size: 9px;
}
.cs-footer {
  justify-content: flex-start;
}
.cs-trigger {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin: 10px 0 0;
  font-size: 13px;
}
.cs-trigger select,
.cs-trigger input {
  min-width: 0;
  max-width: 100%;
  padding: 5px 8px;
  border: 1px solid var(--hs-line);
  border-radius: 7px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
}
.cs-trigger input {
  width: 4em;
}
.book-source {
  display: block;
  white-space: normal;
  text-align: start;
  margin-top: 6px;
  line-height: 1.55;
}
.cs-detail-head {
  display: flex;
  align-items: center;
  gap: 10px;
}
.cs-detail-head b {
  display: block;
  font-size: 16px;
}
.cs-detail-head small {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.cs-detail-icon {
  font-size: 30px;
  line-height: 1;
}
.cs-match {
  margin: 6px 0;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.cs-match.active {
  color: var(--gs-accent, var(--color-brand));
}
.cs-match b {
  margin-inline-start: 6px;
}
.cs-tile.is-matched {
  border-color: var(--gs-accent, var(--color-brand));
}
.cs-detail-desc {
  margin: 10px 0;
  font-size: 13px;
  line-height: 1.6;
}
.cs-detail-stats {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin: 8px 0;
}
.cs-detail-stats dt {
  color: var(--color-text-secondary);
  font-size: 11px;
}
.cs-detail-stats dd {
  margin: 2px 0 0;
  font-weight: 700;
}
</style>
