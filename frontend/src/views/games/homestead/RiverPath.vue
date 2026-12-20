<template>
  <section class="trail" :aria-label="trailText('guide')">
    <header>
      <b>{{ trailText(plan.goal?.phase || 'daily') }} · {{ trailText('next') }}</b>
      <button type="button" class="toggle" :aria-expanded="expanded" @click="expanded = !expanded">
        {{ trailText('path') }} {{ plan.done }}/{{ plan.goals.length }} <span aria-hidden="true">{{ expanded ? '▴' : '▾' }}</span>
      </button>
    </header>
    <div class="next">
      <div aria-live="polite">
        <strong>{{ title }}</strong>
        <p>{{ why }}</p>
        <button
          v-for="row in shortages"
          :key="row.item"
          class="source"
          type="button"
          :disabled="busy"
          @click="$emit('chain', row.item, plan)"
        >
          {{ trailText('source', { item: itemName(row.item), count: row.count }) }} ↗
        </button>
      </div>
      <button v-if="plan.tab" class="hs-mini is-main" type="button" :disabled="busy" @click="follow">
        {{ trailText('go.' + plan.tab) }} →
      </button>
    </div>
    <template v-if="expanded">
      <ol>
        <li
          v-for="(goal, index) in plan.goals"
          :key="goal.route?.code || goal.id"
          :class="{ done: goal.done }"
          :aria-current="goal === plan.goal ? 'step' : undefined"
        >
          <span :aria-label="goal.done ? trailText('complete') : undefined">{{ goal.done ? '✓' : index + 1 }}</span>
          <div>
            <small v-if="plan.goals[index - 1]?.phase !== goal.phase">{{ trailText(goal.phase) }}</small
            >{{ milestone(goal) }}
          </div>
        </li>
      </ol>
      <p>{{ trailText('tip') }}</p>
    </template>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { pickName } from '@/utils/games/homestead'
import { buildRiverPath } from './riverPath'
import messages from './riverPathMessages'

const props = defineProps({ river: Object, inventory: Object, itemName: Function, busy: Boolean })
const emit = defineEmits(['go', 'chain'])
const { t: trailText, locale } = useI18n({ useScope: 'local', messages })
const { t: translate } = useI18n({ useScope: 'global' })
const label = (key) => translate('games.homestead.river.' + key)
const name = (row) => pickName(row, locale.value)
const expanded = ref(false)
const plan = computed(() => buildRiverPath(props.river, props.inventory))

const shortages = computed(() => {
  const { action, site, route, missing } = plan.value
  if (!missing) return []
  const cost = action === 'repair' ? site.stages[site.level].cost : action === 'depart' ? route.cost : null
  if (!cost) return [missing]
  return Object.entries(cost)
    .map(([item, n]) => ({ item, count: n - (props.inventory[item] || 0) }))
    .filter((row) => row.count > 0)
})

function milestone({ id, route }) {
  const { voyage, pages, collected, stamps } = props.river
  if (id === 'journal') return trailText('goals.journal', { n: pages, total: voyage.pages.length })
  if (id === 'collection') return trailText('goals.collection', { n: collected.length, total: stamps.length })
  return trailText('goals.' + id, route ? { route: name(route), need: route.required } : {})
}

const title = computed(() => {
  const { action, site, route, stamp, trip, cargo, lights } = plan.value
  if (action === 'repair') return trailText('titles.repair', { site: name(site), level: site.level + 1 })
  if (action === 'depart') return trailText('titles.depart', { route: name(route) })
  if (action === 'resume') return trailText('titles.resume', { route: name(route), step: trip.step, steps: trip.steps })
  if (action === 'light') return trailText('titles.light', { n: lights })
  if (action === 'ship') return trailText('titles.ship', { item: props.itemName(cargo.item), size: cargo.size })
  if (action === 'unlock') return trailText('titles.unlock', { price: stamp.price, stamp: name(stamp) })
  return trailText('titles.' + action)
})
const why = computed(() => {
  const { action, goal, site, stamp, route, cargo } = plan.value
  const { quay, voyage, water, tickets } = props.river
  if (action === 'repair') {
    if (stamp) return trailText('why.meetStamp', { stamp: name(stamp) })
    if (route) return trailText('why.explore', { n: route.required - quay.total, route: name(route) })
    if (goal.id === 'meet') {
      const resident = name({ name: site.resident, nameEn: site.residentEn })
      return trailText('why.meet', { resident, route: name(voyage.routes[0]) })
    }
    if (goal.id === 'port') return trailText('why.port', { n: site.level })
    return trailText('why.fair', { n: quay.places.reduce((sum, row) => sum + row.stages.length - row.level, 0) })
  }
  if (action === 'unlock') {
    const benefit = label(stamp.kind) + ' · ' + label(stamp.effect) + ' +' + stamp.bp / 100 + '%'
    return trailText('why.unlock', { benefit })
  }
  if (action === 'light' && stamp) {
    if (water.best >= 0) return trailText('why.relight', { stamp: name(stamp), n: stamp.price - tickets })
    return trailText('why.firstLight', { stamp: name(stamp), price: stamp.price, n: 3 + plan.value.lights * 2 })
  }
  if (action === 'ship') {
    if (stamp) return trailText('why.shipStamp', { stamp: name(stamp), n: cargo.price, left: stamp.price - tickets })
    return trailText('why.ship', { n: cargo.price })
  }
  if (action === 'fair') return trailText('why.feast')
  if (action === 'depart' && goal.id === 'journal') return trailText('why.journal')
  return trailText('why.' + action)
})
function follow() {
  expanded.value = false
  emit('go', plan.value)
}
</script>

<style scoped>
.trail {
  padding: 6px 14px 12px;
  line-height: 1.55;
  overflow-wrap: anywhere;
  background: var(--hs-grain), var(--hs-paper);
  border: 1px solid var(--hs-line);
  border-radius: var(--hs-radius);
  color: var(--hs-wood-ink);
}
header,
.next {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 4px 14px;
}
header,
p,
ol,
button {
  font-size: 13px;
}
.next > div {
  flex: 1 1 300px;
}
strong {
  font-size: 16px;
  color: var(--color-text);
}
p {
  margin: 2px 0 0;
  color: var(--color-text-secondary);
}
.toggle,
.source {
  min-height: 32px;
  padding: 0;
  border: none;
  background: transparent;
  cursor: pointer;
  color: inherit;
}
.source {
  margin-inline-end: 12px;
  text-decoration: underline;
  text-underline-offset: 3px;
  text-align: left;
}
ol {
  margin: 8px 0;
  padding: 10px 0 0;
  border-top: 1px dashed var(--hs-line);
  list-style: none;
}
li {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding: 4px 0;
  color: var(--color-text);
}
li span {
  flex: 0 0 21px;
  text-align: center;
  border-radius: 50%;
  line-height: 21px;
  font-size: 12px;
  background: var(--color-card-2);
}
li[aria-current] {
  font-weight: 700;
  color: var(--hs-wood-ink);
}
li[aria-current] span {
  background: var(--color-brand);
  color: var(--color-brand-text);
}
li small {
  font-size: 12px;
  margin-right: 8px;
  color: var(--hs-wood-ink);
  font-weight: 700;
}
.done {
  color: var(--color-text-secondary);
}
.done span {
  color: var(--color-brand);
  font-weight: 700;
}
</style>
