<template>
  <section class="ledger" :aria-label="t(room.title)">
    <button v-if="pages.length > 1" type="button" class="turn" :aria-label="t('previousPage')" @click="move(-1)">‹</button>
    <div class="page" aria-live="polite">
      <strong
        >{{ t(room.title)
        }}<small v-if="building">
          · {{ building.phaseText || (building.level ? t('stage', { n: building.level }) : t('unbuilt')) }}</small
        ></strong
      >
      <span v-if="detail" :title="detail">{{ detail }}</span>
    </div>
    <button v-if="pages.length > 1" class="turn" type="button" :aria-label="t('nextPage')" @click="move(1)">›</button>
    <button type="button" class="action" @click="act">{{ action.name }} ›</button>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { atlasMessages } from './atlasMessages'

const props = defineProps({
  room: Object,
  building: Object,
  routes: Array,
  route: Object,
  bazaarMarkets: Array,
  regionRows: Array,
  activeTrip: Object,
  tripRemaining: String,
  inventory: Object,
  itemName: Function,
  questSlotRows: Array,
  activity: Object,
})
const emit = defineEmits(['tier', 'visit', 'go', 'resume'])
const { t } = useI18n({ useScope: 'local', messages: atlasMessages })
const offset = ref(0)
const market = computed(() => props.bazaarMarkets?.find((row) => row.id === props.room.market))
const trip = computed(() => props.regionRows?.find((row) => row.code === props.room.trip))
const stockroom = computed(() => ['GRANARY', 'DRYING_YARD'].includes(props.room.code))
const pages = computed(() => {
  if (props.route) return props.routes
  if (props.room.market && market.value?.open) return market.value.offers || []
  if (props.room.code === 'TASK_DESK') return props.questSlotRows?.filter((row) => row.type) || []
  if (stockroom.value)
    return Object.entries(props.inventory)
      .filter(([, qty]) => qty > 0)
      .sort((a, b) => b[1] - a[1])
  return []
})
const current = computed(() => props.route || pages.value[offset.value % pages.value.length])
function move(step) {
  const count = pages.value.length
  if (count < 2) return
  const i = (pages.value.indexOf(current.value) + step + count) % count
  if (props.route) emit('tier', pages.value[i].tier)
  else offset.value = i
}
const stock = (item, count) => t('stockOf', { name: props.itemName?.(item) || item, count })
const detail = computed(() => {
  const { room, route, building } = props
  const page = current.value
  if (route) {
    const material = route.items[0]
    return [t(route.title), route.locked ? t('fieldGate', { level: route.level }) : material && stock(material.code, material.qty)]
      .filter(Boolean)
      .join(' · ')
  }
  if (market.value) {
    if (!market.value.open) return [t('marketShut'), market.value.schedule].filter(Boolean).join(' · ')
    return page ? t('onSale', page) : market.value.schedule
  }
  if (trip.value) {
    if (props.activeTrip?.region === room.trip) return t('timeToReturn', { time: props.tripRemaining })
    return trip.value.reason || t('timeToGo', { mins: trip.value.minutes, fee: trip.value.feeCoins })
  }
  if (stockroom.value && page) return stock(...page)
  if (room.code === 'TASK_DESK' && page) return [page.targetText || page.name, page.progress + '/' + page.total].join(' · ')
  if (room.code === 'WELL' && props.activity) return props.activity.name
  return building?.currentBenefit || (building?.nextBenefit && '↗ ' + building.nextBenefit)
})
const action = computed(() => {
  const { room, route } = props
  if (route) return { name: t('headTo'), go: route.target }
  if (room.market) return { name: t('meetVendor'), visit: 'stall:' + room.market }
  if (room.trip) return { name: t('prepareTrip'), visit: 'trip:' + room.trip }
  if (stockroom.value && current.value) return { name: t('inspect'), visit: 'item:' + current.value[0] }
  if (room.code === 'TASK_DESK' && current.value?.goable && current.value.action)
    return { name: t('doQuest'), visit: 'slot:' + current.value.slot }
  if (room.code === 'WELL' && props.activity) return { name: t('workAgain'), resume: true }
  if (room.code === 'ACADEMY') return { name: t('students'), visit: 'APPRENTICE' }
  return { name: t(room.site[5]), visit: room.site[2] }
})
function act() {
  const target = action.value
  if (target.resume) emit('resume')
  else if (target.go) emit('go', target.go)
  else emit('visit', target.visit)
}
</script>
<style scoped>
.ledger {
  position: absolute;
  bottom: 88px;
  left: 50%;
  transform: translateX(-50%);
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 26px;
  width: max-content;
  max-width: calc(100% - 166px);
  box-sizing: border-box;
  isolation: isolate;
  font: 600 16px/1.35 var(--hs-font);
  color: #fff7d9;
  text-shadow: 0 1px 3px #14211f;
}
.ledger::before {
  content: '';
  position: absolute;
  inset: -5px -25px;
  z-index: -1;
  background: #102f2df2;
  mask: var(--hs-ink-ribbon);
  pointer-events: none;
}
.page {
  min-width: 0;
  text-align: center;
}
.page strong,
.page span {
  display: block;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.page strong {
  font-size: 20px;
  letter-spacing: 1px;
}
.page small,
.page span {
  font-size: 14px;
  color: #ffe9ae;
  letter-spacing: 0;
}
.ledger button {
  position: relative;
  cursor: pointer;
  border: 0;
  background: transparent;
  font: inherit;
  color: inherit;
  min-height: 44px;
  padding: 4px;
  text-shadow: inherit;
}
.ledger button:hover,
.ledger button:focus-visible {
  color: #ffdd85;
  outline: 2px solid currentColor;
  outline-offset: 1px;
}
.ledger .turn {
  font-size: 28px;
  min-width: 44px;
}
.ledger .action {
  padding: 4px 14px;
  max-width: 14em;
  flex-shrink: 0;
  line-height: 1.2;
}
.action::before {
  content: '';
  position: absolute;
  inset: 1px 0;
  background: #a13822;
  mask: var(--hs-ink-ribbon);
  z-index: -1;
}
@container (max-width:720px) {
  .ledger {
    max-width: calc(100% - 62px);
    padding: 4px 5px;
    left: 45%;
    gap: 0;
    bottom: 74px;
    font-size: 14px;
  }
  .page strong {
    font-size: 16px;
  }
  .page small,
  .page span {
    font-size: 12px;
  }
  .page span {
    white-space: normal;
    overflow-wrap: anywhere;
    display: -webkit-box;
    -webkit-line-clamp: 2;
    -webkit-box-orient: vertical;
  }
  .ledger .action {
    max-width: 31%;
    padding: 4px 9px;
  }
}
@container (max-height:500px) {
  .ledger {
    bottom: 59px;
    font-size: 13px;
    padding: 0 14px;
  }
  .page strong {
    font-size: 16px;
  }
  .page span {
    font-size: 12px;
  }
}
</style>
