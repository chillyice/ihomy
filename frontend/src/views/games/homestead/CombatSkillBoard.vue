<template>
  <div class="cs-board">
    <p class="cs-note">{{ $t('games.homestead.battle.skillBoard.followLoadout') }}</p>
    <nav class="action-tabs cs-schools" :aria-label="$t('games.homestead.battle.tabs.skill')">
      <button
        v-for="row in rows"
        :key="row.school"
        type="button"
        :aria-pressed="row.school === school"
        :class="{ 'is-on': row.school === school }"
        @click="school = row.school"
      >
        {{ skillName(row.school) }} · {{ $t('games.homestead.level', { n: row.level }) }}
        <span v-if="row.school === activeSchool" class="cs-active">{{ $t('games.homestead.battle.skillBoard.activeWeapon') }}</span>
      </button>
    </nav>

    <section class="cs-area">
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
            draggable="true"
            @dragstart="dragStart(bar[n - 1], n - 1, $event)"
            @dragend="dragEnd"
            @click="openDetail(bar[n - 1])"
          >
            <span class="cs-slot-index">{{ n }}</span>
            <span class="cs-slot-icon" aria-hidden="true">{{ iconOf(bar[n - 1]) }}</span>
            <b class="cs-slot-name">{{ skillTitleOf(bar[n - 1]) }}</b>
            <small class="cs-slot-trigger">{{ triggerLabel(triggerFor(bar[n - 1])) }}</small>
            <small class="cs-slot-level">{{ levelText(bar[n - 1]) }}</small>
          </button>
          <span v-else class="cs-slot-empty">{{ $t('games.homestead.battle.skillBoard.emptySlot') }}</span>
        </div>
      </div>
      <p v-if="!bar.length" class="cs-note">{{ $t('games.homestead.battle.defaultOrder') }}</p>
      <p v-else class="cs-note">{{ $t('games.homestead.battle.skillBoard.hint') }}</p>
    </section>

    <section class="cs-area" @dragover.prevent @drop.prevent="dropPool">
      <header class="cs-area-head">
        <h4>{{ $t('games.homestead.battle.skillBoard.pool') }}</h4>
        <small>{{ pool.length }}</small>
      </header>
      <p v-if="!pool.length" class="cs-note">{{ $t('games.homestead.battle.skillBoard.emptyPool') }}</p>
      <template v-for="group in poolGroups" :key="group.school">
        <p class="cs-group">{{ skillName(group.school) }}</p>
        <div class="cs-pool">
          <button
            v-for="one in group.items"
            :key="one.code"
            type="button"
            class="cs-tile"
            :class="{ 'is-in': bar.includes(one.code) }"
            draggable="true"
            @dragstart="dragStart(one.code, bar.indexOf(one.code), $event)"
            @dragend="dragEnd"
            @click="openDetail(one.code)"
          >
            <span class="cs-tile-icon" aria-hidden="true">{{ iconOf(one.code) }}</span>
            <b>{{ skillTitleOf(one.code) }}</b>
            <small>{{ levelText(one.code) }}</small>
            <span v-if="bar.includes(one.code)" class="cs-tile-mark" aria-hidden="true">✓</span>
          </button>
        </div>
      </template>
    </section>

    <section v-if="books.length" class="cs-area">
      <header class="cs-area-head">
        <h4>{{ $t('games.homestead.battle.skillBoard.books') }}</h4>
        <small>{{ $t('games.homestead.battle.skillBoard.booksHint') }}</small>
      </header>
      <div class="cs-pool">
        <button v-for="one in books" :key="one.code" type="button" class="cs-tile is-book" @click="openDetail(one.code)">
          <span class="cs-tile-icon" aria-hidden="true">{{ iconOf(one.code) }}</span>
          <b>{{ skillTitleOf(one.code) }}</b>
          <small>{{ $t('games.homestead.battle.bookQty', { n: one.bookQty }) }}</small>
        </button>
      </div>
    </section>

    <section v-if="passives.length" class="cs-area">
      <header class="cs-area-head">
        <h4>{{ $t('games.homestead.battle.skillBoard.passiveTitle') }}</h4>
        <small>{{ $t('games.homestead.battle.skillBoard.passiveHint') }}</small>
      </header>
      <div class="cs-pool">
        <button
          v-for="one in passives"
          :key="one.code"
          type="button"
          class="cs-tile"
          :class="{ 'is-in': one.learned }"
          @click="openDetail(one.code)"
        >
          <span class="cs-tile-icon" aria-hidden="true">{{ iconOf(one.code) }}</span>
          <b>{{ skillTitleOf(one.code) }}</b>
          <small>{{ passiveText(one) }}</small>
          <span v-if="one.learned" class="cs-tile-mark" aria-hidden="true">✓</span>
        </button>
      </div>
    </section>

    <footer class="cs-footer">
      <button type="button" class="hs-mini" :disabled="busy || saving || (!bar.length && !savedBar.length)" @click="reset">
        {{ $t('games.homestead.battle.resetOrder') }}
      </button>
      <button type="button" class="hs-card-go" :disabled="busy || saving || !dirty" @click="save">
        {{ $t('games.homestead.battle.saveOrder') }}
      </button>
    </footer>

    <ActionDialog v-model="detailOpen" :title="$t('games.homestead.battle.skillBoard.detail')">
      <template v-if="detailSkill">
        <div class="cs-detail-head">
          <span class="cs-detail-icon" aria-hidden="true">{{ iconOf(detailCode) }}</span>
          <div>
            <b>{{ skillTitleOf(detailCode) }}</b>
            <small>
              {{ typeText }} ·
              {{
                detailSkill.learned
                  ? $t('games.homestead.battle.skillBoard.level', { n: detailSkill.level })
                  : $t('games.homestead.battle.needLevel', { n: detailSkill.reqLevel })
              }}
            </small>
          </div>
        </div>
        <p v-if="detailText" class="cs-detail-desc">{{ detailText }}</p>
        <p v-if="isPassive" class="cs-note">{{ $t('games.homestead.battle.skillBoard.passiveHint') }}</p>
        <dl v-if="detailSkill.learned && detail" class="cs-detail-stats">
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
        </dl>
        <p v-if="detailSkill.learned" class="cs-note">{{ proficiencyText }}</p>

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
                {{ $t('games.homestead.combatTime.' + kind) }}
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
          <p class="cs-note">{{ $t('games.homestead.battle.skillBoard.triggerHint') }}</p>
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
          <p class="cs-note">
            {{ $t('games.homestead.battle.needBook') }}
            <template v-if="detailSkill.bookQty"> · {{ $t('games.homestead.battle.bookQty', { n: detailSkill.bookQty }) }}</template>
          </p>
          <button
            type="button"
            class="hs-card-go"
            :disabled="busy || !!learning || !detailSkill.unlocked || !detailSkill.bookQty"
            @click="learn(detailCode)"
          >
            {{ $t('games.homestead.battle.learn') }}
          </button>
        </template>
      </template>
    </ActionDialog>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import ActionDialog from './ActionDialog.vue'
import {
  ALWAYS,
  MAX_SLOTS,
  isThresholdKind,
  learnedSkills,
  moveSkill,
  placeSkill,
  removeSkill,
  sameOrder,
  studyBooks,
  triggerAt,
  withKind,
  withThreshold,
} from '@/utils/games/combatSkillBar'

const props = defineProps({
  skills: { type: Object, default: null },
  busy: Boolean,
  skillName: { type: Function, required: true },
  skillTitleOf: { type: Function, required: true },
  battleTable: { type: Object, default: null },
  saveCombatSlots: Function,
  learnCombatSkill: Function,
})
const { t, locale } = useI18n()

const rows = computed(() => props.skills?.schools || [])
const passives = computed(() => props.skills?.passives || [])
const activeSchool = computed(() => props.skills?.activeSchool || '')
const maxSlots = computed(() => props.skills?.maxSlots || MAX_SLOTS)
const maxLevel = computed(() => props.skills?.maxLevel || 1)
const school = ref('')
const drafts = reactive({})
const saved = reactive({})
const triggers = reactive({})
const saving = ref(false)
const learning = ref('')
const dropIndex = ref(-1)
const drag = ref(null)

function loadRow(row) {
  drafts[row.school] = [...(row.order || [])]
  triggers[row.school] = {}
  ;(row.order || []).forEach((code, index) => {
    triggers[row.school][code] = triggerAt(row.triggers, index)
  })
}

watch(
  rows,
  (list) => {
    for (const row of list) {
      const incoming = [...(row.order || [])]
      const before = saved[row.school] || []
      if (!drafts[row.school]?.length || sameOrder(drafts[row.school], before)) loadRow(row)
      saved[row.school] = incoming
    }
    if (!list.some((row) => row.school === school.value)) {
      school.value = list.find((row) => row.school === activeSchool.value)?.school || list[0]?.school || ''
    }
  },
  { immediate: true },
)

const currentRow = computed(() => rows.value.find((row) => row.school === school.value) || rows.value[0] || null)
const bar = computed(() => drafts[school.value] || [])
const savedBar = computed(() => saved[school.value] || [])
// 已获得的技能按「本流派 / 防御 / 通用」分组:防御与通用可以放进任意武器流派的技能栏
const poolGroups = computed(() => {
  const row = currentRow.value
  if (!row) return []
  const learned = learnedSkills(row)
  return [row.school, 'DEFENSE', 'COMMON']
    .map((key) => ({
      school: key,
      items: learned.filter((one) => (one.school || row.school) === key),
    }))
    .filter((group) => group.items.length)
})
const pool = computed(() => poolGroups.value.flatMap((group) => group.items))
const books = computed(() => studyBooks(currentRow.value))
const triggerFor = (code) => triggers[school.value]?.[code] || ALWAYS
const iconOf = (code) => props.battleTable?.get(code)?.icon || '✦'
const levelText = (code) => {
  const one = currentRow.value?.skills?.find((row) => row.code === code)
  return t('games.homestead.battle.skillBoard.level', { n: one?.level || 0 })
}
const passiveText = (one) => {
  if (one.learned) return t('games.homestead.battle.skillBoard.passiveOn')
  if (!one.unlocked) return t('games.homestead.battle.needLevel', { n: one.reqLevel })
  return one.bookQty ? t('games.homestead.battle.learn') : t('games.homestead.battle.noBook')
}

const triggerKinds = ['ALWAYS', 'SELF_HP_BELOW', 'SELF_MP_BELOW', 'ON_CONTROL', 'FOE_BOSS']
const threshold = (kind) => isThresholdKind(kind)
function triggerLabel(trigger) {
  const kind = trigger?.kind || 'ALWAYS'
  if (!threshold(kind)) return t('games.homestead.combatTime.' + kind)
  const percent = Math.round((trigger.value_bp || 0) / 100)
  return `${t('games.homestead.combatTime.' + kind)} ${percent}%`
}

const dirty = computed(() => {
  const row = currentRow.value
  if (!row) return false
  const now = bar.value
  const before = savedBar.value
  if (!sameOrder(now, before)) return true
  return now.some((code, index) => {
    const old = triggerAt(row.triggers, index)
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
  drafts[school.value] =
    moving.from >= 0 ? moveSkill(bar.value, moving.from, index) : placeSkill(bar.value, moving.code, index, maxSlots.value)
  if (!triggers[school.value]?.[moving.code]) triggers[school.value][moving.code] = { ...ALWAYS }
}
function dropPool() {
  const moving = drag.value
  drag.value = null
  dropIndex.value = -1
  if (moving && moving.from >= 0) drafts[school.value] = removeSkill(bar.value, moving.from)
}
function assign(code) {
  drafts[school.value] = placeSkill(bar.value, code, -1, maxSlots.value)
  if (!triggers[school.value]?.[code]) triggers[school.value][code] = { ...ALWAYS }
}
function takeOut() {
  if (detailIndex.value < 0) return
  drafts[school.value] = removeSkill(bar.value, detailIndex.value)
}
function shift(step) {
  if (detailIndex.value < 0) return
  const to = detailIndex.value + step
  drafts[school.value] = moveSkill(bar.value, detailIndex.value, to)
}
function setKind(code, kind) {
  triggers[school.value][code] = withKind(triggerFor(code), kind, code)
}
function setThreshold(code, value) {
  triggers[school.value][code] = withThreshold(triggerFor(code), value)
}

const detailOpen = ref(false)
const detailCode = ref('')
const detail = computed(() => props.battleTable?.get(detailCode.value) || null)
const detailSkill = computed(() => {
  const fromBar = currentRow.value?.skills?.find((row) => row.code === detailCode.value)
  return fromBar || passives.value.find((row) => row.code === detailCode.value) || null
})
const isPassive = computed(() => detailSkill.value?.type === 'PASSIVE')
const detailIndex = computed(() => bar.value.indexOf(detailCode.value))
const detailTrigger = computed(() => triggerFor(detailCode.value))
const detailText = computed(() => {
  if (!detail.value) return ''
  return (locale.value === 'en' ? detail.value.descEn : detail.value.desc) || detail.value.desc || ''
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

async function save() {
  if (!props.saveCombatSlots || saving.value) return
  saving.value = true
  try {
    await props.saveCombatSlots(
      school.value,
      [...bar.value],
      bar.value.map((code) => triggerFor(code)),
    )
  } finally {
    saving.value = false
  }
}
// 空列表 = 交还服务端默认编排(流派专属在前,再补通用技能)
async function reset() {
  if (!props.saveCombatSlots || saving.value) return
  saving.value = true
  try {
    const result = await props.saveCombatSlots(school.value, [])
    if (result) {
      drafts[school.value] = []
      triggers[school.value] = {}
    }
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
.cs-board {
  display: grid;
  gap: 10px;
}
.cs-schools {
  display: flex;
  gap: 4px;
  padding: 3px;
  border-radius: 9px;
  background: var(--color-bg-2);
}
.cs-schools button {
  flex: 1;
  min-width: 0;
  min-height: 34px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--color-text-secondary);
  font: inherit;
  cursor: pointer;
}
.cs-schools button.is-on {
  background: var(--color-card);
  color: var(--color-text);
  font-weight: 700;
  box-shadow: var(--hs-lift);
}
.cs-active {
  margin-left: 4px;
  padding: 1px 5px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--color-brand) 18%, transparent);
  color: var(--color-brand);
  font-size: 10px;
  font-weight: 600;
}
.cs-group {
  margin: 2px 0 0;
  color: var(--color-text-secondary);
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.04em;
}
.cs-area {
  display: grid;
  gap: 6px;
  padding: 10px;
  border: 1px solid var(--hs-line);
  border-radius: 10px;
  background: var(--color-bg-2);
}
.cs-area-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}
.cs-area-head h4 {
  margin: 0;
  font-size: 14px;
  font-weight: 750;
}
.cs-area-head small,
.cs-note {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.cs-note {
  margin: 0;
}
.cs-slots {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 6px;
}
.cs-slot {
  min-height: 92px;
  display: grid;
  place-items: center;
  padding: 4px;
  border: 1px dashed var(--hs-line);
  border-radius: 9px;
  background: var(--color-card);
}
.cs-slot.is-filled {
  border-style: solid;
}
.cs-slot.is-drop {
  border-color: var(--color-brand);
  box-shadow: 0 0 0 2px color-mix(in srgb, var(--color-brand) 35%, transparent);
}
.cs-slot-empty {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.cs-slot-card {
  position: relative;
  width: 100%;
  height: 100%;
  display: grid;
  justify-items: center;
  align-content: center;
  gap: 2px;
  padding: 4px 2px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--color-text);
  font: inherit;
  cursor: grab;
}
.cs-slot-index {
  position: absolute;
  top: 2px;
  left: 5px;
  color: var(--color-text-secondary);
  font-size: 10px;
}
.cs-slot-icon,
.cs-tile-icon {
  font-size: 20px;
  line-height: 1;
}
.cs-slot-name,
.cs-tile b {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
}
.cs-slot-trigger,
.cs-slot-level,
.cs-tile small {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--color-text-secondary);
  font-size: 10px;
}
.cs-pool {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(88px, 1fr));
  gap: 6px;
}
.cs-tile {
  position: relative;
  display: grid;
  justify-items: center;
  gap: 2px;
  min-height: 74px;
  padding: 8px 4px;
  border: 1px solid var(--hs-line);
  border-radius: 8px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
  cursor: grab;
}
.cs-tile.is-in {
  border-color: color-mix(in srgb, var(--color-brand) 55%, var(--hs-line));
}
.cs-tile.is-book {
  border-style: dashed;
}
.cs-tile-mark {
  position: absolute;
  top: 3px;
  right: 5px;
  color: var(--color-brand);
  font-size: 11px;
}
.cs-footer,
.cs-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}
.cs-footer {
  justify-content: flex-end;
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
