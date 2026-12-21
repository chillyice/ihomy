<template>
  <article
    class="site"
    :class="{ locked: !open, selected, plain: textMode }"
    :data-skill="place.skill"
    tabindex="-1"
    :aria-label="local(place)"
  >
    <button v-if="!textMode" type="button" class="painting" :aria-label="sceneName" :aria-pressed="selected" @click="$emit('select', 0)">
      <img :src="painting" :alt="sceneName" width="512" height="512" :loading="index < 2 || selected ? 'eager' : 'lazy'" />
    </button>
    <button v-if="!textMode" type="button" class="sign" :aria-pressed="selected" @click="$emit('select', 0)">
      <span v-if="!textMode" aria-hidden="true" class="lantern" :class="{ lit: place.level }">{{ number }}</span>
      <strong>{{ local(place) }}</strong>
      <span>{{ place.level }}/{{ place.stages.length }}</span>
    </button>
    <div class="entry">
      <header class="line">
        <span v-if="!textMode" aria-hidden="true" class="lantern" :class="{ lit: place.level }">{{ number }}</span>
        <h3>{{ textMode ? number + ' · ' : '' }}{{ local(place) }}</h3>
        <span class="count">{{ place.level }}/{{ place.stages.length }}</span>
        <div v-if="open" class="stages">
          <button
            v-for="step in place.stages"
            :key="step.level"
            type="button"
            :aria-label="label('stage', { n: step.level }) + ' · ' + local(step)"
            :aria-pressed="stage.level === step.level"
            :disabled="step.level > nextStage"
            :class="{ done: step.level <= place.level }"
            @click="$emit('select', step.level)"
          >
            {{ step.level }}
          </button>
        </div>
      </header>
      <template v-if="!open">
        <p>{{ msg('meet', { resident: local(place, 'resident'), skill: skillName }) }}</p>
        <p class="lock">
          <svg width="15" height="16" viewBox="0 0 16 18" fill="none" stroke="currentColor" stroke-width="1.6" aria-hidden="true">
            <rect x="2" y="7" width="12" height="9" rx="2" />
            <path d="M4.5 7V5a3.5 3.5 0 017 0v2M8 10v3" />
          </svg>
          {{ lockHint }}
        </p>
      </template>
      <template v-else>
        <div class="line">
          <strong>{{ label('stage', { n: stage.level }) }} · {{ local(stage) }}</strong>
          <small v-if="place.level">{{ label('bonus', { skill: skillName, n: place.level / 2 }) }} · {{ label('crewReady') }}</small>
        </div>
        <div v-if="receipt" role="status" class="reply">
          <strong v-if="upgrade">{{ label('upgraded', { name: upgrade }) }}</strong>
          {{ local(receipt, 'message') }}
          <RiverCargo :items="receipt.reward" :item-name="itemName" @inspect="$emit('inspect', $event)" />
        </div>
        <p v-if="!receipt || stage.level > place.level" class="story">
          <b>{{ local(place, 'resident') }}</b> {{ local(stage, stage.level <= place.level ? 'reply' : 'request') }}
        </p>
        <template v-if="stage.level > place.level">
          <div class="line">
            <small>{{ label('need') }}</small>
            <button
              v-for="(qty, code) in stage.cost"
              :key="code"
              type="button"
              class="bill"
              :data-hs-item="code"
              @click="$emit('supply', code, place, stage)"
            >
              <MaterialIcon :code="code" />
              <span
                >{{ itemName(code) }} <b>{{ inventory[code] || 0 }}/{{ qty }}</b></span
              >
              <span v-if="(inventory[code] || 0) < qty" class="short"
                >{{ label('missing', { n: qty - (inventory[code] || 0) }) }} · {{ label('chain') }} ↗</span
              >
              <span v-else>✓</span>
            </button>
          </div>
          <RiverCargo :label="msg('gifts')" :items="stage.reward" :item-name="itemName" @inspect="$emit('inspect', $event)" />
          <div class="line">
            <button type="button" class="hs-mini is-main" :disabled="pending || !ready" @click="$emit('restore', stage.level)">
              {{ label('restore') }}
            </button>
            <small>{{ benefit }}</small>
          </div>
        </template>
        <div v-else class="line">
          <b>✓ {{ label('done') }}</b>
          <button v-if="stage.level < nextStage" type="button" class="hs-mini" @click="$emit('select', 0)">
            {{ label('stage', { n: nextStage }) }} · {{ local(place.stages[nextStage - 1]) }} ↗
          </button>
          <button type="button" class="hs-mini" :class="{ 'is-main': needsVoyage }" @click="$emit('visit', 'voyage')">
            {{ needsVoyage ? msg('sail', { route: firstRoute }) : label('voyage') }} ↗
          </button>
          <button v-if="place.level >= 3" type="button" class="hs-mini" @click="$emit('visit', 'cargo')">{{ label('cargo') }} ↗</button>
        </div>
      </template>
    </div>
  </article>
</template>

<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import MaterialIcon from './MaterialIcon.vue'
import RiverCargo from './RiverCargo.vue'

const props = defineProps({
  place: Object,
  index: Number,
  open: Boolean,
  selected: Boolean,
  preview: Number,
  firstRoute: String,
  arrived: Boolean,
  receipt: Object,
  upgrade: String,
  previous: String,
  textMode: Boolean,
  pending: Boolean,
  inventory: Object,
  itemName: Function,
  skillName: String,
})
defineEmits(['select', 'restore', 'visit', 'supply', 'inspect'])
const { t, locale } = useI18n({ useScope: 'global' })
const { t: msg } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      gifts: '谢礼（修复石按用料追加）',
      meet: '一期建好后，{resident}可同行，{skill}速度提升 0.5%。',
      stoneworks: '先建好乌篷船坞第一期，走完「{route}」再开石作坊。',
      arrive: '走完「{route}」后开放建设。',
      after: '建好{place}第一期后开放建设。',
      sail: '去行舟 · {route}',
      first: '结识{resident}，开启行舟与同行',
      join: '邀请{resident}同行',
      port: '开通本铺货船',
      expand: '扩充本铺货舱',
      scene: '{place}，已建设 {level} 期',
    },
    en: {
      gifts: 'Gifts including extra repair stones based on supplies',
      meet: 'Finish stage 1 to recruit {resident} and gain 0.5% {skill} speed.',
      stoneworks: 'Finish stage 1 of the boatyard and complete {route} to open the stoneworks.',
      arrive: 'Complete {route} to start building.',
      after: 'Finish stage 1 at {place} to start building.',
      sail: 'Sail · {route}',
      first: 'Meet {resident} and unlock voyages with crew',
      join: 'Recruit {resident}',
      port: 'Open freight here',
      expand: 'Expand freight capacity here',
      scene: '{place}, {level} stages built',
    },
  },
})
const local = (row, key = 'name') => (locale.value.startsWith('en') && row[key + 'En']) || row[key]
const label = (key, params) => t('games.homestead.river.' + key, params || {})
const frames = import.meta.glob('../../../assets/games/homestead/quay/[A-Z]*.webp', { eager: true, import: 'default', query: '?url' })
const painting = computed(() => frames[`../../../assets/games/homestead/quay/${props.place.skill}-${props.place.level}.webp`])
const number = computed(() => (locale.value.startsWith('en') ? props.index + 1 : '壹贰叁肆伍陆'[props.index]))
const sceneName = computed(() => msg('scene', { place: local(props.place), level: props.place.level }))
const lockHint = computed(() =>
  props.index === 1 && !props.arrived
    ? msg(props.previous ? 'stoneworks' : 'arrive', { route: props.firstRoute })
    : msg('after', { place: props.previous }),
)
const needsVoyage = computed(() => props.place.skill === 'WOOD' && props.place.level === 1 && !props.arrived)
const nextStage = computed(() => (needsVoyage.value ? 1 : Math.min(props.place.level + 1, props.place.stages.length)))
const stage = computed(() => props.place.stages[Math.min(props.preview || nextStage.value, nextStage.value) - 1])
const ready = computed(() => Object.entries(stage.value.cost).every(([code, qty]) => (props.inventory[code] || 0) >= qty))
const benefit = computed(() => {
  const key = [null, props.index === 0 ? 'first' : 'join', null, 'port', 'expand'][stage.value.level]
  const speed = label('bonus', { skill: props.skillName, n: 0.5 })
  return key ? msg(key, { resident: local(props.place, 'resident') }) + ' · ' + speed : speed
})
</script>
<style scoped>
.site {
  display: grid;
  grid-template-columns: 36% 43%;
  justify-content: space-between;
  align-items: center;
  position: relative;
  min-height: 28cqi;
  margin: 0 2.5%;
  scroll-margin-block: 16px;
  overflow-wrap: anywhere;
}
.site:nth-child(even) {
  grid-template-columns: 43% 36%;
}
.painting {
  margin-block: -8%;
  grid-area: 1/1;
  display: block;
  width: 100%;
  background: none;
  cursor: pointer;
  border: none;
  padding: 0;
  position: relative;
}
.site:nth-child(even) .painting {
  grid-column: 2;
}
.painting::before {
  content: '';
  position: absolute;
  inset: 50% 3% 3%;
  background: radial-gradient(ellipse closest-side, #3f2d10a6, transparent);
}
.painting img {
  display: block;
  position: relative;
  width: 100%;
  height: auto;
  filter: drop-shadow(0 5px 4px #39270b44);
}
.locked .painting img {
  filter: brightness(0.87) saturate(0.77);
}
.street:has(:focus-visible) .site:not(:focus-within) img {
  filter: brightness(0.56) saturate(0.6);
}
.site:focus-within .painting img {
  filter: brightness(1.1) saturate(1.09) drop-shadow(0 0 10px #ffe695);
}
@media (hover: none) {
  .street:has(.site:focus-within) .site:not(:focus-within) img {
    filter: brightness(0.56) saturate(0.6);
  }
}
@media (hover: hover) {
  .street:has(.site:hover) .site:not(:hover) img {
    filter: brightness(0.56) saturate(0.6);
  }
  .street .site:hover img {
    filter: brightness(1.1) saturate(1.09) drop-shadow(0 0 10px #ffe695);
    transform: scale(1.035);
  }
}
@media (prefers-reduced-motion: no-preference) {
  .painting img {
    transition:
      filter 0.25s ease,
      transform 0.25s ease;
  }
}
.lantern {
  display: inline-grid;
  place-items: center;
  width: 28px;
  height: 34px;
  border: 1px solid #dbad64;
  box-shadow: inset 0 0 0 2px #73331e61;
  font-size: 16px;
  font-weight: bold;
  color: #fff1b7;
  background: linear-gradient(100deg, #802318, #bb4333, #802318);
  border-radius: 40% / 25%;
}
.locked .lantern {
  background: #476260;
  color: #f4e3ba;
}
.lantern.lit {
  background: radial-gradient(#fff0a7, #f99d3e);
  color: #803417;
  box-shadow: 0 0 12px #ffa02875;
}
.entry,
.sign {
  grid-area: 1/2;
  min-width: 0;
  color: var(--color-text);
  background:
    var(--hs-grain),
    linear-gradient(115deg, color-mix(in srgb, var(--color-card) 97%, transparent), color-mix(in srgb, var(--color-card) 92%, transparent));
  border: 1px solid #ac803e;
  border-radius: var(--hs-radius);
  box-shadow:
    0 4px 14px #2b221640,
    inset 0 0 0 3px var(--color-card),
    inset 0 0 0 4px #b58b4459;
}
.entry {
  display: grid;
  gap: 7px;
  line-height: 1.45;
  padding: clamp(15px, 1.7cqi, 26px);
  margin-block: 10px;
}
.sign {
  display: none;
}
.site:nth-child(even) :is(.entry, .sign) {
  grid-column: 1;
}
.entry p,
.entry h3 {
  margin: 0;
}
.entry h3 {
  color: var(--hs-wood-ink);
  font-size: clamp(19px, 1.7cqi, 26px);
  letter-spacing: 0.06em;
}
.line,
.stages,
.bill,
.lock {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
}
header {
  padding-bottom: 7px;
  border-bottom: 1px solid var(--hs-line);
}
.entry small,
.count {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.locked .entry {
  color: var(--color-text-secondary);
}
.lock {
  color: var(--hs-wood-ink);
  font-weight: 600;
  gap: 6px;
  flex-wrap: nowrap;
}
.lock svg {
  flex: none;
}
.stages {
  margin-left: auto;
  gap: 5px;
}
.stages button {
  width: 32px;
  height: 32px;
  padding: 0;
  border: 1px solid var(--hs-line);
  border-radius: 50%;
  background: var(--color-card);
  color: inherit;
  font: inherit;
  cursor: pointer;
}
.stages button:disabled {
  color: var(--color-text-secondary);
  background: none;
  border-style: dashed;
  cursor: default;
}
.stages .done {
  border-color: var(--color-brand);
}
.stages .done,
.story b {
  color: var(--color-brand);
}
.stages [aria-pressed='true'] {
  background: var(--color-brand);
  color: var(--color-brand-text);
}
.site:focus-visible,
.site button:focus-visible {
  outline: 2px solid var(--color-brand);
  outline-offset: 2px;
}
.painting:focus-visible {
  outline-offset: -10px;
}
.bill {
  max-width: 100%;
  background: var(--color-card);
  border: 1px solid var(--hs-line);
  border-radius: 8px;
  color: inherit;
  padding: 6px 9px;
  font-size: 13px;
  cursor: pointer;
  gap: 5px;
}
.bill:hover {
  border-color: var(--color-brand);
}
.short {
  color: var(--color-expense);
}
.reply {
  color: var(--hs-wood-ink);
  border-left: 3px solid var(--color-brand);
  padding-left: 10px;
}
.site.plain {
  display: block;
  margin: 0;
  min-height: 0;
  border-bottom: 1px solid var(--hs-line);
}
.site.plain .entry {
  background: none;
  border: 0;
  box-shadow: none;
  padding: 14px;
  margin: 0;
}
@container (max-width: 760px) {
  .site:not(.plain) {
    min-height: 32cqi;
  }
  .site:not(.plain):nth-child(odd) {
    grid-template-columns: 43% 46%;
  }
  .site:not(.plain):nth-child(even) {
    grid-template-columns: 46% 43%;
  }
  .site .entry,
  .site:nth-child(even) .entry {
    position: relative;
    grid-area: 2/1/3/3;
    margin: 0 auto 12px;
    width: min(100%, 500px);
  }
  .site:not(.selected, .plain) .entry {
    display: none;
  }
  .site .sign {
    display: flex;
    align-items: center;
    justify-content: center;
    flex-wrap: wrap;
    padding: 10px;
    gap: 6px;
    cursor: pointer;
  }
  .sign strong {
    font-size: clamp(15px, 3cqi, 18px);
  }
  .sign .lantern {
    width: 23px;
    height: 27px;
    font-size: 14px;
  }
  .site .stages {
    margin: 0;
  }
}
</style>
