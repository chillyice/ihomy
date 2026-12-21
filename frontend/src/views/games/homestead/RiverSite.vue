<template>
  <article
    class="site"
    :class="{ locked: !open, selected, plain: textMode }"
    :data-skill="place.skill"
    tabindex="-1"
    :aria-label="local(place)"
  >
    <button v-if="!textMode" type="button" class="painting" :aria-label="sceneName" :aria-pressed="selected" @click="$emit('select', 0)">
      <img :src="painting" :alt="sceneName" width="760" height="332" :loading="index < 2 || selected ? 'eager' : 'lazy'" />
    </button>
    <div v-if="!textMode" class="channel" aria-hidden="true">
      <svg viewBox="0 0 100 200" preserveAspectRatio="none" fill="none">
        <path d="M50 -1 C56 46 21 55 27 101 S56 150 50 201" stroke="currentColor" stroke-width="23" opacity=".09" />
        <path d="M42 -1 C48 44 14 56 19 102 S48 150 42 201 M59 -1 C65 48 29 55 36 100 S65 147 59 201" stroke="currentColor" opacity=".4" />
        <path d="M50 -1 C56 46 21 55 27 101 S56 150 50 201" stroke="currentColor" stroke-dasharray="2 4" />
      </svg>
      <span class="lantern" :class="{ lit: place.level }">{{ number }}</span>
    </div>
    <div class="entry">
      <header class="line">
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
          {{ local(receipt, 'message') }}
          <RiverCargo :items="receipt.reward" :item-name="itemName" @inspect="$emit('inspect', $event)" />
        </div>
        <p v-if="!receipt || stage.level > place.level" class="story">
          <b>{{ local(place, 'resident') }}</b> {{ local(stage, stage.level <= place.level ? 'reply' : 'request') }}
        </p>
        <template v-if="stage.level > place.level">
          <div class="line">
            <small>{{ label('need') }}</small>
            <button v-for="(qty, code) in stage.cost" :key="code" type="button" class="bill" @click="$emit('supply', code, place, stage)">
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
          <RiverCargo :label="label('gift')" :items="stage.reward" :item-name="itemName" @inspect="$emit('inspect', $event)" />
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
      meet: '一期修好后，{resident}可同行，{skill}速度提升 0.5%。',
      bridge: '先修好乌篷船坞第一期，走完「{route}」再来修桥。',
      arrive: '走完「{route}」后开放修缮。',
      after: '修好{place}第一期后开放修缮。',
      sail: '去行舟 · {route}',
      first: '结识{resident}，开启行舟与同行',
      join: '邀请{resident}同行',
      port: '开通本铺货船',
      expand: '扩充本铺货舱',
      scene: '{place}，已修缮 {level} 期',
    },
    en: {
      meet: 'Finish stage 1 to recruit {resident} and gain 0.5% {skill} speed.',
      bridge: 'Finish stage 1 of the boatyard and complete {route} to repair the bridge.',
      arrive: 'Complete {route} to start repairs.',
      after: 'Finish stage 1 at {place} to start repairs.',
      sail: 'Sail · {route}',
      first: 'Meet {resident} and unlock voyages with crew',
      join: 'Recruit {resident}',
      port: 'Open freight here',
      expand: 'Expand freight capacity here',
      scene: '{place}, {level} stages restored',
    },
  },
})
const local = (row, key = 'name') => (locale.value.startsWith('en') && row[key + 'En']) || row[key]
const label = (key, params) => t('games.homestead.river.' + key, params || {})
const frames = import.meta.glob('../../../assets/games/homestead/quay/*.webp', { eager: true, import: 'default', query: '?url' })
const painting = computed(() => frames[`../../../assets/games/homestead/quay/${props.place.skill}-${props.place.level}.webp`])
const number = computed(() => (locale.value.startsWith('en') ? props.index + 1 : '壹贰叁肆伍陆'[props.index]))
const sceneName = computed(() => msg('scene', { place: local(props.place), level: props.place.level }))
const lockHint = computed(() =>
  props.index === 1 && !props.arrived
    ? msg(props.previous ? 'bridge' : 'arrive', { route: props.firstRoute })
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
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  align-items: center;
  position: relative;
  scroll-margin-block: 16px;
  overflow-wrap: anywhere;
  --toward: right;
}
.site:nth-child(even) {
  --toward: left;
}
.painting {
  grid-area: 1 / 1;
  background: none;
  padding: 0;
  border: none;
  display: block;
  width: 104%;
  cursor: pointer;
  position: relative;
  mask-image: linear-gradient(to var(--toward), black 75%, transparent), linear-gradient(transparent, black 10% 86%, transparent);
  mask-composite: intersect;
}
.site:nth-child(even) .painting {
  grid-column: 2;
  justify-self: end;
}
.painting img {
  display: block;
  width: 100%;
  height: auto;
  filter: brightness(0.93);
  transition: filter 0.26s ease;
}
.locked .painting img {
  filter: brightness(0.75) saturate(0.62);
}
.selected .painting img {
  filter: brightness(1.04);
}
.street:has(:focus-visible) .site:not(:focus-within) img {
  filter: brightness(0.53) saturate(0.55);
}
.site:focus-within .painting img {
  filter: brightness(1.09) saturate(1.08);
}
@media (hover: none) {
  .street:has(.site:focus-within) .site:not(:focus-within) img {
    filter: brightness(0.53) saturate(0.55);
  }
}
@media (hover: hover) {
  .street:has(.site:hover) .site:not(:hover) img {
    filter: brightness(0.53) saturate(0.55);
  }
  .street .site:hover img {
    filter: brightness(1.09) saturate(1.08);
  }
}
@media (prefers-reduced-motion: reduce) {
  .painting img {
    transition: none;
  }
}
.channel {
  position: absolute;
  width: 10%;
  height: 100%;
  left: 45%;
  top: 0;
  pointer-events: none;
  color: var(--color-brand);
}
.channel svg {
  width: 100%;
  height: 100%;
}
.site:nth-child(even) .channel svg {
  transform: scaleX(-1);
}
.lantern {
  position: absolute;
  top: 50%;
  left: 27%;
  transform: translate(-50%, -50%);
  display: grid;
  place-items: center;
  font-weight: 700;
  font-size: 17px;
  width: 36px;
  height: 42px;
  border-radius: 45%;
  border: 1px solid #e4bf79;
  box-shadow:
    inset 0 0 0 3px #50251042,
    0 2px 6px #3827083d;
  background: radial-gradient(#c54b39, #852314);
  color: #fff1b7;
}
.site:nth-child(even) .lantern {
  left: 73%;
}
.lantern::before,
.lantern::after {
  content: '';
  position: absolute;
  width: 16px;
  height: 4px;
  border-radius: 1px;
  background: #996635;
  top: -3px;
  border-bottom: 1px solid #ffd782;
}
.lantern::after {
  top: auto;
  bottom: -3px;
}
.locked .lantern {
  background: #476260;
  color: #f4e3ba;
}
.lantern.lit {
  background: radial-gradient(#fff0a7, #f99d3e);
  color: #803417;
  box-shadow: 0 0 18px #ffa0289c;
}
.entry {
  grid-area: 1/2;
  padding: 24px clamp(16px, 3cqi, 56px) 24px 5cqi;
  display: grid;
  gap: 10px;
  min-width: 0;
  line-height: 1.55;
}
.site:nth-child(even) .entry {
  grid-column: 1;
  padding-inline: clamp(16px, 3cqi, 56px) 5cqi;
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
  border-bottom: 1px solid var(--hs-line);
}
.site.plain .entry {
  padding: 14px;
}
@container (max-width: 760px) {
  .site {
    display: block;
    padding-block: 10px;
  }
  .site + .site {
    border-top: 1px solid var(--hs-line);
  }
  .site .painting {
    width: calc(100% - 32px);
    mask-image: linear-gradient(to var(--toward), black 84%, transparent), linear-gradient(transparent, black 8% 84%, transparent);
  }
  .site:nth-child(even) .painting {
    margin-left: auto;
  }
  .site .channel {
    left: auto;
    right: 0;
    width: 56px;
    height: calc((100cqi - 32px) * 332 / 760);
    top: 10px;
  }
  .site:nth-child(even) .channel {
    left: 0;
    right: auto;
  }
  .site .channel .lantern {
    left: 50%;
  }
  .site .channel svg {
    display: none;
  }
  .site .entry,
  .site:nth-child(even) .entry {
    padding: 8px 14px 14px;
  }
  .site .stages {
    margin: 0;
  }
}
</style>
