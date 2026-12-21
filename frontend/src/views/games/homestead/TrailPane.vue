<template>
  <section class="trail" :aria-busy="pending">
    <h2 class="hs-pane-title">
      <span>{{ t('title') }}</span>
      <em v-if="trail">{{ t('pages', { n: totalDone, total }) }}</em>
    </h2>
    <div v-if="error" class="row notice" role="alert">
      {{ t(error) }}
      <button type="button" class="hs-mini" :disabled="pending" @click="load">{{ t('retry') }}</button>
    </div>
    <p v-else-if="!trail" class="hs-empty">{{ t('loading') }}</p>
    <template v-if="trail">
      <nav class="tabs" :aria-label="t('title')">
        <button v-for="name in tabs" :key="name" type="button" :aria-pressed="tab === name" :disabled="pending" @click="showTab(name)">
          {{ t(name) }}
        </button>
        <button class="status" type="button" :disabled="pending" @click="showTab('pack', trail.active)">
          <template v-if="equipped">
            {{ local(equipped) }} · {{ t(trail.bossOnly ? 'boss' : 'all') }} ·
            {{ equipped.charges ? t('reserve', { n: equipped.charges }) : t('paused') }}
          </template>
          <template v-else>{{ t('idle') }}</template> ↗
        </button>
      </nav>
      <div v-if="tab === 'book'" class="cover">
        <img v-if="!textMode" :src="banner" alt="" width="1560" height="520" />
        <div v-if="nextChapter" class="next-step">
          <b>{{ t('stepHint', { name: skillName(line.skill), n: stage.level }) }}{{ locked ? t('preview') : '' }}</b>
          <button type="button" class="hs-mini is-main" :disabled="pending || !!error" @click="nextChapter.action()">
            {{ nextChapter.text }} →
          </button>
        </div>
        <p>{{ t('hint') }}</p>
      </div>
      <div v-if="tab !== 'camp'" class="lines" role="group" :aria-label="t('lines')">
        <button
          v-for="route in trail.lines"
          :key="route.skill"
          type="button"
          :aria-pressed="skill === route.skill"
          :disabled="pending"
          @click="selectSkill(route.skill)"
        >
          <template v-if="!textMode">
            <img v-if="tab === 'book'" :src="skillArt[route.skill]" alt="" width="34" height="34" />
            <i v-else class="kit-art" :class="route.skill" aria-hidden="true"></i>
          </template>
          <span>
            <b>{{ skillName(route.skill) }}</b>
            <small v-if="tab === 'book'" :class="{ complete: ready(route) }">{{
              ready(route) ? t('ready') : route.level + '/' + route.stages.length
            }}</small>
            <small v-else-if="tab === 'pack'">{{ t('reserve', { n: kits[route.skill].charges }) }}</small>
            <small v-else>{{ kits[route.skill].rank ? t('rank', { n: kits[route.skill].rank }) : t('novice') }}</small>
          </span>
        </button>
      </div>
      <div v-if="receipt" role="status" class="notice">
        <RiverCargo
          v-if="Object.keys(receipt.reward || {}).length"
          :label="t('received')"
          :items="receipt.reward"
          :item-name="itemName"
          @inspect="$emit('inspect', $event)"
        />
        <template v-else>{{ receipt.stale ? t('stale') : local(receipt, 'message') }}</template>
      </div>
      <section v-if="tab === 'camp'" class="camp">
        <p>{{ t('campHint') }}</p>
        <article v-for="site in sites" :key="site.code" class="page-sheet">
          <div class="row split">
            <h3 class="row">
              <span
                v-if="!textMode"
                class="site-icon"
                aria-hidden="true"
                :style="{ backgroundImage: `url('${siteSheet}')`, backgroundPosition: siteArt[site.code] }"
              />
              {{ local(site) }}
            </h3>
            <button type="button" class="hs-mini" @click="leaveSite(site, 'work', site.code)">{{ skillName(site.code) }} ↗</button>
          </div>
          <p>{{ local(site, 'description') }}</p>
          <div v-if="site.built" class="row split">
            <b class="complete">✓ {{ t('built') }}</b>
            <button type="button" class="hs-mini" @click="showTab(site.code === 'STARGAZING' ? 'book' : 'pack')">
              {{ t(site.code === 'STARGAZING' ? 'book' : 'pack') }} →
            </button>
          </div>
          <template v-else>
            <div class="meter">
              <b>{{ t('gate', { current: totalDone, goal: site.required }) }}</b>
              <progress :max="site.required" :value="totalDone" :aria-label="local(site)"></progress>
            </div>
            <RiverCargo
              :label="t('materials')"
              :items="site.cost"
              :inventory="inventory"
              :item-name="itemName"
              @inspect="$emit('supply', $event, supplyGoal('TRAIL', local(site), site.cost, { tab: 'camp', skill: site.code }))"
            />
            <div class="row">
              <button
                type="button"
                class="hs-mini is-main build"
                :disabled="pending || !!error || totalDone < site.required || !enough(site.cost)"
                @click="act('TRAIL_BUILD', site.code, 1)"
              >
                {{ t('build') }}
              </button>
              <button v-if="totalDone < site.required" type="button" class="hs-mini" @click="readOpenChapter">
                {{ t('missingPages', { n: site.required - totalDone }) }} ↗
              </button>
              <small v-else-if="!enough(site.cost)">{{ t('short') }}</small>
            </div>
          </template>
        </article>
      </section>
      <article v-else class="page-sheet">
        <template v-if="tab === 'book'">
          <div class="row split">
            <h3>{{ local(line) }}</h3>
            <div class="chapters" role="group" :aria-label="t('chapters')">
              <button
                v-for="entry in line.stages"
                :key="entry.level"
                type="button"
                :aria-pressed="stage.level === entry.level"
                :disabled="pending"
                @click="selectChapter(entry.level)"
              >
                {{ entry.level <= line.level ? '✓ ' : '' }}{{ t('chapter', { n: entry.level }) }}
              </button>
            </div>
          </div>
          <p v-if="locked" class="unlock-note">{{ t('locked', { n: stage.level - 1 }) }}</p>
          <div class="story">
            <div>
              <b>{{ local(stage) }}</b>
              <p>{{ local(stage, done ? 'reply' : 'request') }}</p>
            </div>
            <button type="button" class="pattern" :data-hs-item="gearCode" @click="$emit('blueprint', stage.blueprint)">
              <GearIcon v-if="!textMode" :code="gearCode" />
              <span>
                <small>{{ learned ? t('earned') : t('chance', { n: patternPpm / 10000 }) }}</small>
                <b>{{ gearName(gearCode) }} ↗</b>
              </span>
            </button>
          </div>
          <div v-if="!done" class="targets">
            <button type="button" class="target" :disabled="locked || pending" @click="workChapter">
              <img v-if="!textMode && skillArt[stage.workSkill]" :src="skillArt[stage.workSkill]" alt="" width="42" height="42" />
              <span class="meter">
                <b>{{ t('work', { name: skillName(stage.workSkill) }) }}{{ locked ? '' : ' ↗' }}</b>
                <progress :max="stage.workNeed" :value="stage.workHave" :aria-label="skillName(stage.workSkill)"></progress>
                <small>{{ stage.workHave }}/{{ stage.workNeed }}{{ stage.workHave >= stage.workNeed ? ' ✓' : '' }}</small>
              </span>
            </button>
            <button type="button" class="target" :disabled="locked || pending" @click="$emit('hunt', stage.monster, supply)">
              <BestiaryPortrait v-if="!textMode" :code="stage.monster" />
              <span class="meter">
                <b>{{ t('battle', { name: monsterName(stage.monster) }) }}{{ locked ? '' : ' ↗' }}</b>
                <progress :max="stage.battleNeed" :value="stage.battleHave" :aria-label="monsterName(stage.monster)"></progress>
                <small
                  >{{ stage.battleHave }}/{{ stage.battleNeed }}{{ stage.battleHave >= stage.battleNeed ? ' ✓' : '' }} ·
                  {{ local(stage, 'battle') }}</small
                >
                <small v-if="built.STARGAZING" class="complete">{{ local(built.STARGAZING, 'description') }}</small>
              </span>
            </button>
          </div>
          <div v-else class="row">
            <button type="button" class="hs-mini" v-if="!learned" :disabled="pending" @click="$emit('hunt', stage.monster, supply)">
              {{ t('retryPlan', { name: monsterName(stage.monster) }) }} ↗
            </button>
            <button v-if="stage.level < line.stages.length" type="button" class="hs-mini is-main" @click="selectChapter(stage.level + 1)">
              {{ t('next') }} →
            </button>
            <button type="button" class="hs-mini" @click="showTab('pack')">{{ t('pack') }}</button>
          </div>
        </template>
        <template v-else>
          <div class="row split">
            <h3>{{ local(kit) }} · {{ kit.rank ? t('rank', { n: kit.rank }) : t('novice') }}</h3>
            <small>{{ t('record', { n: kit.spent, wins: kit.wins }) }}</small>
          </div>
          <p>{{ local(kit, 'description') }}</p>
          <div class="effects">
            <div>
              <small>{{ t('effect') }}</small>
              <b v-for="key in effectKeys" :key="key">
                <StatIcon :code="key" :size="16" /> {{ statName(key) }} {{ pct(kit.stats[key] || 0) }}
                <strong v-if="tab === 'study' && !maxed && kit.stats[key] !== kit.nextStats[key]"> → {{ pct(kit.nextStats[key]) }}</strong>
              </b>
            </div>
            <div v-if="tab === 'pack'" :class="{ muted: !kit.resonance }">
              <small>{{ t(kit.resonance ? 'resonating' : 'resonance') }}</small>
              <b v-for="(bp, key) in kit.bonus" :key="key"><StatIcon :code="key" :size="16" /> {{ statName(key) }} {{ pct(bp) }}</b>
              <small v-if="built.GEMCUTTING">{{ t('included', { name: local(built.GEMCUTTING) }) }}</small>
            </div>
            <div v-else>
              <small>{{ t('permanent', { skill: skillName(skill) }) }}</small>
              <b
                >{{ pct(kit.lifeBp) }} <strong v-if="!maxed">→ {{ pct(kit.lifeBp + 50) }}</strong></b
              >
            </div>
          </div>
          <template v-if="tab === 'pack'">
            <div class="tactic" :class="{ 'is-on': kit.resonance }">
              <i v-if="!textMode" class="kit-art" :class="skill" aria-hidden="true"></i>
              <div>
                <b>{{ $t('games.homestead.trailLink.tacticNames.' + skill) }}</b> ·
                <small>{{ $t('games.homestead.trailLink.tactic') }}</small>
                <p>{{ $t('games.homestead.trailLink.tactics.' + skill) }}</p>
              </div>
            </div>
            <div class="row">
              <small>{{ t(kit.resonance ? 'gearHintOn' : 'gearHint', { skill: skillName(skill) }) }}</small>
              <button class="hs-mini" type="button" @click="$emit('gear')">{{ t('gear') }} ↗</button>
              <button class="hs-mini" type="button" @click="showTab('book')">{{ t('book') }} ↗</button>
            </div>
            <div class="row recipe">
              <label
                >{{ t('recipe') }}
                <select v-model.number="tier" :disabled="pending" @change="batches = 1">
                  <option v-for="row in recipes" :key="row.tier" :value="row.tier">
                    {{ t('tier', { tier: row.tier, n: row.output }) }} · {{ t('room', { n: available(row) }) }}
                  </option>
                </select>
              </label>
              <label
                >{{ t('batches') }}
                <input v-model.number="batches" type="number" min="1" :max="Math.max(1, fits(recipe))" step="1" :disabled="pending" />
              </label>
              <button type="button" class="hs-mini" :disabled="pending || !max" @click="batches = max">{{ t('fill') }}</button>
            </div>
            <small
              >{{ t('rate') }} <template v-if="built.TRADE">{{ t('included', { name: local(built.TRADE) }) }}</template></small
            >
          </template>
          <template v-else>
            <small>{{ t('levelHint') }}</small>
            <div v-if="!maxed" class="row study">
              <div class="meter">
                <b>{{ t('winGoal') }} · {{ kit.wins }}/{{ kit.requiredWins }}</b>
                <progress :value="kit.wins" :max="kit.requiredWins" :aria-label="t('winGoal')"></progress>
              </div>
              <button v-if="studyPrep" type="button" class="hs-mini is-main study-prepare" :disabled="pending" @click="showTab('pack')">
                {{ studyPrep }} →
              </button>
              <button v-else-if="kit.wins < kit.requiredWins" type="button" class="hs-mini" @click="$emit('hunt', kit.monster, supply)">
                {{ t('hunt', { monster: monsterName(kit.monster) }) }} ↗
              </button>
            </div>
            <b v-else class="complete">{{ t('maxed') }} ✓</b>
          </template>
        </template>
        <template v-if="Object.keys(cost).length">
          <RiverCargo
            :label="t(tab === 'book' ? 'materials' : tab === 'pack' ? 'makeCost' : 'studyCost')"
            :items="cost"
            :item-name="itemName"
            :inventory="inventory"
            @inspect="$emit('supply', $event, supply)"
          />
          <RiverCargo
            v-if="tab === 'book'"
            :label="t('reward')"
            :items="stage.reward"
            :item-name="itemName"
            @inspect="$emit('inspect', $event)"
          />
          <div class="row">
            <button
              type="button"
              class="hs-mini is-main submit"
              ref="submitButton"
              :disabled="pending || !!error || !!reason"
              @click="act(submit.action, submit.target, submit.qty)"
            >
              {{ submit.text }}
            </button>
            <small v-if="reason">{{ reason }}</small>
          </div>
        </template>
        <div v-if="tab === 'pack'" class="usage">
          <div class="row">
            <b>{{ t('set') }} · {{ t('reserve', { n: kit.charges }) }}</b>
            <button
              v-for="(mode, index) in ['all', 'boss']"
              :key="mode"
              type="button"
              class="hs-mini"
              :class="{ 'is-main': isActive && trail.bossOnly === !!index }"
              :aria-pressed="isActive && trail.bossOnly === !!index"
              :disabled="pending || !!error || !kit.charges || (isActive && trail.bossOnly === !!index)"
              @click="act('TRAIL_EQUIP', skill, index + 1)"
            >
              {{ isActive && trail.bossOnly === !!index ? '✓ ' : '' }}{{ t(mode) }}
            </button>
            <button v-if="isActive" type="button" class="hs-mini" :disabled="pending || !!error" @click="act('TRAIL_EQUIP', 'NONE', 1)">
              {{ t('putAway') }}
            </button>
          </div>
          <small>{{ t('modeInfo') }}</small>
          <small v-if="built.ENHANCE" class="complete">{{ local(built.ENHANCE, 'description') }}</small>
          <small v-if="!kit.charges">{{ t(isActive ? 'restock' : 'noPack') }}</small>
          <small v-else-if="equipped && !isActive">{{ t('swap', { kit: local(equipped) }) }}</small>
        </div>
      </article>
    </template>
  </section>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { homesteadApi } from '@/api'
import { chancePercent } from '@/utils/games/homestead'
import { supplyGoal } from '@/utils/games/homesteadPlan'
import banner from '@/assets/games/homestead/trail-camp.webp'
import siteSheet from '@/assets/games/homestead/materials-trail-supplies.webp'
import { skillArt } from './skillArt'
import BestiaryPortrait from './BestiaryPortrait.vue'
import GearIcon from './GearIcon.vue'
import StatIcon from './StatIcon.vue'
import RiverCargo from './RiverCargo.vue'
import messages from './trailMessages'

const props = defineProps({
  inventory: { type: Object, required: true },
  itemName: { type: Function, required: true },
  skillName: { type: Function, required: true },
  monsterName: { type: Function, required: true },
  gearName: { type: Function, required: true },
  statName: { type: Function, required: true },
  visitTrail: { type: Function, required: true },
  trailRevision: Number,
  patterns: { type: Array, default: () => [] },
  patternPpm: Number,
  initialTab: String,
  initialSkill: String,
  initialTier: Number,
  initialChapter: Number,
  initialBatches: Number,
  busy: Boolean,
  textMode: Boolean,
})
const emit = defineEmits(['supply', 'inspect', 'work', 'hunt', 'blueprint', 'gear', 'remember'])
const { t, locale } = useI18n({ useScope: 'local', messages })
const local = (obj, key = 'name') => (locale.value.startsWith('en') && obj[key + 'En']) || obj[key]
const pct = (bp) => '+' + chancePercent(bp) + '%'
const trail = ref(null)
const initialSite = props.initialTab === 'camp' ? props.initialSkill : undefined
const sites = computed(() => {
  const all = trail.value?.facilities ?? []
  const target = all.find((site) => site.code === initialSite)
  return target ? [target, ...all.filter((site) => site !== target)] : all
})
const siteArt = { TRADE: '0% 100%', ENHANCE: '33.333% 100%', STARGAZING: '66.667% 100%', GEMCUTTING: '100% 100%' }
const built = computed(() =>
  Object.fromEntries((trail.value?.facilities || []).filter((site) => site.built).map((site) => [site.code, site])),
)
const tabs = computed(() => (trail.value?.facilities?.length ? ['book', 'pack', 'study', 'camp'] : ['book', 'pack', 'study']))
const tab = ref('book')
const skill = ref('')
const chapter = ref(0)
const tier = ref(1)
const batches = ref(1)
const error = ref('')
const sending = ref(false)
const loading = ref(false)
const pending = computed(() => props.busy || sending.value || loading.value)
const receipt = ref(null)
const kits = computed(() => Object.fromEntries(trail.value.kits.map((entry) => [entry.skill, entry])))
const kit = computed(() => kits.value[skill.value])
const equipped = computed(() => kits.value[trail.value.active])
const isActive = computed(() => equipped.value === kit.value)
const maxed = computed(() => !Object.keys(kit.value.study).length)
const effectKeys = computed(() => Object.keys(tab.value === 'study' && !maxed.value ? kit.value.nextStats : kit.value.stats))
const line = computed(() => trail.value.lines.find((entry) => entry.skill === skill.value))
const stage = computed(
  () => line.value.stages[chapter.value ? chapter.value - 1 : Math.min(line.value.level, line.value.stages.length - 1)],
)
const done = computed(() => stage.value.level <= line.value.level)
const learned = computed(() => props.patterns.includes(stage.value.blueprint))
const locked = computed(() => stage.value.level > line.value.level + 1)
const gearCode = computed(() => stage.value.blueprint.replace(/^BP_/, ''))
const totalDone = computed(() => trail.value.lines.reduce((sum, entry) => sum + entry.level, 0))
const total = computed(() => trail.value.lines.reduce((sum, entry) => sum + entry.stages.length, 0))
const enough = (cost) => Object.entries(cost).every(([code, n]) => (props.inventory[code] || 0) >= n)
const achieved = (row) => row.workHave >= row.workNeed && row.battleHave >= row.battleNeed
function ready(entry) {
  const next = entry.stages[entry.level]
  return next && achieved(next) && enough(next.cost)
}
const nextChapter = computed(() => {
  if (tab.value !== 'book') return null
  const row = stage.value
  const next = line.value.level + 1
  if (row.level !== next) {
    if (next <= line.value.stages.length) return { text: t('readChapter', { n: next }), action: () => selectChapter(next) }
    const other = trail.value.lines.find(ready) || trail.value.lines.find((r) => r.level < r.stages.length)
    return other ? { text: t('readLine', { name: props.skillName(other.skill) }), action: () => selectSkill(other.skill) } : null
  }
  if (row.workHave < row.workNeed) {
    return {
      text: t('workLeft', { name: props.skillName(row.workSkill), count: row.workNeed - row.workHave }),
      action: workChapter,
    }
  }
  if (row.battleHave < row.battleNeed) {
    return {
      text: t('battleLeft', { name: props.monsterName(row.monster), count: row.battleNeed - row.battleHave }),
      action: () => emit('hunt', row.monster, supply.value),
    }
  }
  const shortage = Object.entries(row.cost).find(([code, n]) => (props.inventory[code] || 0) < n)
  if (shortage) {
    const [item, n] = shortage
    return {
      text: t('findItem', { name: props.itemName(item), count: n - (props.inventory[item] || 0) }),
      action: () => emit('supply', item, supply.value),
    }
  }
  return {
    text: t('checkDelivery'),
    action: () => {
      submitButton.value?.focus({ preventScroll: true })
      submitButton.value?.scrollIntoView({ block: 'nearest' })
    },
  }
})
const submitButton = ref(null)
const studyPrep = computed(() => {
  if (tab.value !== 'study' || maxed.value || kit.value.wins >= kit.value.requiredWins) return ''
  if (!kit.value.charges) return t('needPack')
  if (!isActive.value) return t('needEquip')
  return trail.value.bossOnly ? t('needMode') : ''
})
// 日常导航只记位置。备料返回单独恢复刚才的批数，确认与消费状态从不沿用。
watch([tab, skill, chapter, tier], () => {
  if (!skill.value) return
  const step = tab.value === 'pack' ? tier.value : tab.value === 'book' ? chapter.value || undefined : undefined
  emit('remember', { tab: tab.value, skill: tab.value === 'camp' ? sites.value[0]?.code : skill.value, step })
})
const recipes = computed(() => kit.value.recipes || [{ tier: 1, cost: kit.value.cost, output: kit.value.output }])
const recipe = computed(() => recipes.value.find((row) => row.tier === tier.value) || recipes.value[0])
const fits = (row) => Math.min(99, Math.floor((999 - kit.value.charges) / row.output))
function available(row) {
  return Math.min(fits(row), ...Object.entries(row.cost).map(([code, n]) => Math.floor((props.inventory[code] || 0) / n)))
}
const max = computed(() => available(recipe.value))
const valid = computed(() => Number.isInteger(batches.value) && batches.value > 0 && batches.value <= 99)
const count = computed(() => (valid.value ? batches.value : 1))
const cost = computed(() => {
  if (tab.value === 'book') return done.value ? {} : stage.value.cost
  if (tab.value === 'study') return kit.value.study
  return Object.fromEntries(Object.entries(recipe.value.cost).map(([code, n]) => [code, n * count.value]))
})
const supply = computed(() => {
  const book = tab.value === 'book'
  const pack = tab.value === 'pack'
  const name = book ? t('stepHint', { name: props.skillName(skill.value), n: stage.value.level }) : t(tab.value) + ' · ' + local(kit.value)
  return supplyGoal('TRAIL', name, cost.value, {
    tab: tab.value,
    skill: skill.value,
    step: book ? stage.value.level : pack ? tier.value : undefined,
    batches: pack ? count.value : undefined,
  })
})
function workChapter() {
  const row = stage.value
  emit('work', row.workSkill, row.workNeed - row.workHave, supply.value)
}
const reason = computed(() => {
  if (tab.value === 'book') {
    if (stage.value.level !== line.value.level + 1) return t('earlier')
    if (!achieved(stage.value)) return t('unfinished')
  } else if (tab.value === 'study' && kit.value.wins < kit.value.requiredWins) {
    return t('moreWins', { n: kit.value.requiredWins - kit.value.wins })
  } else if (tab.value === 'pack') {
    if (!fits(recipe.value)) return t('outOfRoom')
    if (!valid.value || count.value > fits(recipe.value)) return t('invalid', { max: fits(recipe.value) })
  }
  return enough(cost.value) ? '' : t('short')
})
const submit = computed(() => {
  if (tab.value === 'book') return { text: t('pledge'), action: 'TRAIL_CLAIM', target: skill.value, qty: stage.value.level }
  if (tab.value === 'study')
    return { text: t('improve', { n: kit.value.rank + 1 }), action: 'TRAIL_STUDY', target: skill.value, qty: kit.value.rank + 1 }
  return {
    text: t('make', { n: count.value * recipe.value.output }),
    action: 'TRAIL_PACK',
    target: skill.value + '_' + recipe.value.tier,
    qty: count.value,
  }
})
function selectSkill(code) {
  skill.value = code
  chapter.value = 0
  tier.value = recipes.value.find(available)?.tier || 1
  batches.value = 1
  receipt.value = null
}
function showTab(next, code) {
  if (pending.value) return
  receipt.value = null
  tab.value = next
  if (code && code !== skill.value) selectSkill(code)
}
function leaveSite(site, event, value) {
  emit('remember', { tab: 'camp', skill: site.code, step: undefined })
  emit(event, value)
}
function readOpenChapter() {
  if (pending.value) return
  const next =
    trail.value.lines.find(ready) ||
    (line.value.level < line.value.stages.length ? line.value : trail.value.lines.find((row) => row.level < row.stages.length))
  showTab('book', next?.skill)
  chapter.value = 0
}
function selectChapter(level) {
  chapter.value = level
  receipt.value = null
}
async function load() {
  if (sending.value || loading.value) return
  const revision = props.trailRevision
  loading.value = true
  error.value = ''
  try {
    const data = await homesteadApi.trail()
    const first = !trail.value
    trail.value = data
    if (first) {
      if (tabs.value.includes(props.initialTab)) tab.value = props.initialTab
      const initial = data.lines.find((entry) => entry.skill === props.initialSkill)
      const suggested = tab.value === 'book' ? data.lines.find(ready)?.skill : data.active
      selectSkill(initial?.skill || suggested || data.lines[0].skill)
      if (recipes.value.some((entry) => entry.tier === props.initialTier)) tier.value = props.initialTier
      if (line.value.stages.some((entry) => entry.level === props.initialChapter)) chapter.value = props.initialChapter
      if (tab.value === 'pack' && props.initialBatches > 0) batches.value = Math.min(fits(recipe.value) || 1, props.initialBatches)
    }
  } catch {
    error.value = 'loadFailed'
  } finally {
    loading.value = false
    // 离线补算可能与读营地交叠。只在本次取数期间又出现新版本时补读。
    if (!error.value && props.trailRevision !== revision && props.trailRevision > trail.value.version) load()
  }
}
onMounted(load)
watch(
  () => props.trailRevision,
  (revision) => {
    if (trail.value && revision > trail.value.version) load()
  },
)
async function act(action, target, quantity) {
  if (pending.value || error.value) return
  sending.value = true
  receipt.value = null
  try {
    const response = await props.visitTrail({ action, target, quantity, version: trail.value.version })
    if (!response?.trail) {
      error.value = 'error'
      return
    }
    trail.value = response.trail
    receipt.value = response.trailReceipt || { stale: true }
    if (action === 'TRAIL_CLAIM' && response.trailReceipt) chapter.value = quantity
    if (action === 'TRAIL_PACK') batches.value = 1
  } catch {
    error.value = 'error'
  } finally {
    sending.value = false
    if (!error.value && props.trailRevision > trail.value.version) load()
  }
}
</script>

<style scoped>
.trail {
  container-type: inline-size;
  min-width: 0;
  color: var(--color-text);
  font-size: 13px;
  overflow-wrap: anywhere;
  font-variant-numeric: tabular-nums;
}
.trail h2,
.tabs,
.chapters,
.row,
.recipe label {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.trail h2,
.split {
  justify-content: space-between;
}
.trail p,
.trail h3 {
  margin: 0;
  line-height: 1.65;
}
.trail h3 {
  font-size: 17px;
  color: var(--hs-wood-ink);
}
.trail small {
  color: var(--color-text-secondary);
  font-size: 12px;
  line-height: 1.55;
}
.trail button,
.trail label,
.trail select {
  max-width: 100%;
  min-width: 0;
}
:where(.trail) button {
  cursor: pointer;
  font: inherit;
  color: inherit;
  background: none;
  border: none;
}
.trail button:disabled {
  cursor: default;
}
.trail .hs-mini {
  height: auto;
  min-height: 32px;
  padding: 5px 11px;
  font-size: 12px;
  font-weight: 600;
  white-space: normal;
}
.trail .hs-mini:disabled:not([aria-pressed='true']) {
  opacity: 0.55;
}
.trail .hs-mini[aria-pressed='true'] {
  opacity: 1;
}
.tabs {
  gap: 2px 12px;
  border-bottom: 1px solid var(--hs-line);
  margin: 5px 0 12px;
}
.tabs button {
  padding: 9px 3px;
  border-bottom: 3px solid transparent;
  color: var(--color-text-secondary);
}
.tabs button[aria-pressed='true'] {
  color: var(--hs-wood-ink);
  font-weight: 700;
  border-color: var(--color-brand);
}
.tabs .status {
  margin-left: auto;
  color: var(--hs-wood-ink);
  font-size: 12px;
}
.kit-art {
  display: inline-block;
  flex: none;
  width: 36px;
  height: 36px;
  background: url('@/assets/games/homestead/trail-kits.webp') 0 0 / 300% 200% no-repeat;
}
.kit-art.STONE {
  background-position: 50% 0;
}
.kit-art.RANCH {
  background-position: 100% 0;
}
.kit-art.FORAGE {
  background-position: 0 100%;
}
.kit-art.FISHING {
  background-position: 50% 100%;
}
.kit-art.FARM {
  background-position: 100% 100%;
}
.tactic {
  display: flex;
  gap: 12px;
  align-items: center;
  margin-bottom: 12px;
  padding: 10px 12px;
  background: var(--color-card);
  border: 1px solid var(--hs-line-soft);
  border-radius: 9px;
}
.tactic.is-on {
  border-color: var(--color-brand);
}
.tactic .kit-art {
  width: 54px;
  height: 54px;
}
.next-step {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 5px 12px;
  color: var(--hs-wood-ink);
  padding: 10px 12px 0;
}
.next-step .hs-mini,
.study .study-prepare {
  overflow-wrap: anywhere;
  text-align: left;
}
.cover {
  border-radius: var(--hs-radius);
  overflow: hidden;
  border: 1px solid var(--hs-line);
  background: var(--hs-paper);
}
.cover img {
  display: block;
  width: 100%;
  height: auto;
  max-height: 165px;
  object-fit: cover;
}
.cover p {
  padding: 6px 12px;
  font-size: 12px;
}
.lines {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 6px;
  margin: 12px 0;
}
.lines button,
.target,
.pattern {
  display: flex;
  align-items: center;
  gap: 8px;
  border-radius: 9px;
  text-align: left;
  padding: 10px;
  border: 1px solid var(--hs-line-soft);
  background: var(--color-card);
}
.lines button {
  justify-content: center;
  padding: 7px 4px;
  gap: 4px;
  box-shadow: var(--hs-inset);
  background: var(--hs-grain), var(--hs-paper);
}
.lines button[aria-pressed='true'] {
  background: var(--hs-grain), var(--hs-wood);
  box-shadow:
    var(--hs-press),
    inset 0 -3px var(--color-brand);
  border-color: var(--color-brand);
}
.lines small,
.pattern small,
.effects b {
  display: block;
}
.trail .complete {
  font-weight: 700;
  color: var(--color-income);
}
.page-sheet,
.usage {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
}
.camp {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 300px), 1fr));
  gap: 12px;
  align-items: stretch;
}
.camp .page-sheet {
  grid-template-rows: auto 1fr;
}
.camp > p {
  grid-column: 1 / -1;
}
.site-icon {
  width: 36px;
  height: 36px;
  flex: none;
  background-repeat: no-repeat;
  background-size: 400% 400%;
}
.page-sheet {
  padding: 16px;
  border-radius: var(--hs-radius);
  border: 1px solid var(--hs-line);
  background: var(--hs-grain), var(--hs-paper);
  box-shadow: var(--hs-lift);
}
.usage {
  border-top: 1px dashed var(--hs-line);
  gap: 6px;
  padding-top: 12px;
}
.notice {
  padding: 10px 12px;
  margin: 8px 0;
  line-height: 1.6;
  color: var(--hs-wood-ink);
  border-left: 3px solid var(--color-brand);
  background: var(--color-bg-2);
}
.unlock-note {
  color: var(--color-brand);
  font-weight: 600;
  margin: 0;
}
.chapters {
  gap: 3px;
}
.chapters button {
  min-height: 32px;
  padding: 4px 8px;
  border-bottom: 2px solid var(--hs-line-soft);
  color: var(--color-text-secondary);
  font-size: 12px;
}
.chapters button[aria-pressed='true'] {
  background: var(--hs-wood);
  border-color: var(--color-brand);
  color: var(--hs-wood-ink);
  font-weight: 700;
  border-radius: 7px 7px 0 0;
}
.story,
.targets,
.effects {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
.story {
  grid-template-columns: minmax(0, 1fr) fit-content(40%);
  align-items: center;
}
.story p {
  margin-top: 4px;
}
.pattern {
  border: 1px dashed var(--color-brand);
  background: color-mix(in srgb, var(--color-brand) 7%, var(--color-card));
}
.pattern .gear-icon {
  font-size: 30px;
}
.target :deep(.bestiary-portrait) {
  flex: none;
  width: 42px;
  height: 42px;
}
.target .meter {
  text-align: left;
}
.meter {
  display: grid;
  gap: 4px;
  flex: 1 1 150px;
  min-width: 0;
}
.meter progress {
  display: block;
  width: 100%;
  height: 8px;
  accent-color: var(--color-brand);
}
.effects {
  border-block: 1px dashed var(--hs-line);
  padding-block: 12px;
  line-height: 1.7;
  color: var(--hs-wood-ink);
}
.effects .muted {
  color: var(--color-text-secondary);
}
.effects strong {
  color: var(--color-income);
}
.recipe input,
.recipe select {
  height: 33px;
  padding: 4px 7px;
  border: 1px solid var(--hs-line);
  background: var(--color-card);
  color: var(--color-text);
  border-radius: 7px;
  font: inherit;
}
.recipe input {
  width: 62px;
}
.trail button:is(.target, .pattern, .lines button, .tabs button, .chapters button):hover:enabled {
  border-color: var(--color-brand);
  color: var(--hs-wood-ink);
}
@container (max-width: 730px) {
  .lines button {
    flex-direction: column;
    text-align: center;
  }
}
@container (max-width: 540px) {
  .tabs {
    gap: 0 6px;
  }
  .tabs button {
    font-size: 12px;
  }
  .tabs .status {
    margin-left: 0;
    width: 100%;
    text-align: left;
    padding: 6px 4px;
  }
  .page-sheet {
    padding: 12px;
    gap: 10px;
  }
  .lines {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 5px;
  }
  .lines button {
    flex-direction: row;
    padding: 5px 4px;
    text-align: left;
    font-size: 12px;
  }
  .lines img {
    width: 26px;
    height: 26px;
  }
  .lines small {
    font-size: 11px;
  }
  .story,
  .targets {
    grid-template-columns: minmax(0, 1fr);
    gap: 6px;
  }
  .story .pattern {
    padding-block: 6px;
  }
  .recipe select {
    flex: 1 1 0;
  }
  .recipe label:first-child {
    width: 100%;
  }
}
</style>
