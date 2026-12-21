<template>
  <section class="river">
    <h2 class="hs-pane-title">
      <span>{{ t('games.homestead.tabRiver') }}</span>
      <em v-if="river">{{ label('progress', { n: river.quay.total }) }} · {{ label('tokens', { n: river.tickets }) }}</em>
    </h2>
    <button v-if="failed" class="hs-mini" type="button" @click="load">{{ t('common.retry') }}</button>
    <p v-else-if="!river" class="hs-empty">{{ t('common.loading') }}</p>
    <template v-if="river">
      <p v-if="!boatyard.level && !river.voyage.trip">{{ t('games.homestead.flood') }}</p>
      <p v-else-if="!arrived && !river.voyage.trip">{{ t('games.homestead.castOff') }}</p>
      <p v-else-if="arrived && nextShop && tab === 'quay'">{{ t('games.homestead.nextShop', { site: local(nextShop) }) }}</p>
      <RiverPath
        v-if="!river.voyage.trip || tab !== 'voyage'"
        :river="river"
        :inventory="inventory"
        :item-name="itemName"
        :busy="pending"
        @go="follow"
        @chain="preparePath"
      />
      <nav v-if="tabs.length > 1" class="tabs" :aria-label="t('games.homestead.tabRiver')">
        <button v-for="name in tabs" :key="name" type="button" :aria-pressed="tab === name" :disabled="pending" @click="showTab(name)">
          {{ label(name) }}
          <small v-if="name === 'voyage' && river.voyage.trip">{{ river.voyage.trip.step }}/{{ river.voyage.trip.steps }}</small>
          <small v-if="name === 'stamps'">{{ river.collected.length }}/6</small>
        </button>
      </nav>
      <section v-if="receipt && !receiptSite" role="status" class="receipt">
        {{ local(receipt, 'message') }}
        <RiverCargo v-if="tab !== 'voyage'" :items="receipt.reward" :item-name="itemName" @inspect="$emit('inspect', $event)" />
      </section>
      <template v-if="tab === 'quay'">
        <div class="street">
          <RiverSite
            v-for="(site, index) in river.quay.places"
            :key="site.skill"
            ref="sitePanels"
            :index="index"
            :place="site"
            :open="accessible(site)"
            :selected="site.skill === place.skill"
            :preview="site.skill === place.skill ? preview : 0"
            :previous="index && !river.quay.places[index - 1].level ? local(river.quay.places[index - 1]) : ''"
            :first-route="local(river.voyage.routes[0])"
            :arrived="arrived"
            :pending="pending"
            :text-mode="textMode"
            :inventory="inventory"
            :item-name="itemName"
            :skill-name="skillName(site.skill)"
            :receipt="receiptSite === site.skill ? receipt : null"
            @select="choose(site, $event)"
            @restore="restore(site, $event)"
            @visit="visit(site, $event)"
            @supply="prepareRepair"
            @inspect="$emit('inspect', $event)"
          />
        </div>
        <details v-if="!nextShop" ref="fairPanel" :open="river.quay.total === 24" class="fair" tabindex="-1">
          <summary>{{ label('fair') }} · {{ label('progress', { n: river.quay.total }) }}</summary>
          <p>{{ fair.claimed ? local(fair, 'message') : river.quay.total < 24 ? label('fairWait') : '' }}</p>
          <RiverCargo :items="fair.reward" :item-name="itemName" @inspect="$emit('inspect', $event)" />
          <button
            v-if="river.quay.total === 24"
            type="button"
            class="hs-mini"
            :disabled="pending || fair.claimed"
            @click="act({ action: 'QUAY_FAIR', target: 'SIX_LIGHTS' })"
          >
            {{ label(fair.claimed ? 'claimed' : 'claim') }}
          </button>
        </details>
      </template>
      <RiverVoyage
        v-else-if="tab === 'voyage'"
        ref="voyagePanel"
        tabindex="-1"
        :voyage="river.voyage"
        :skill-name="skillName"
        @blueprint="$emit('blueprint', $event)"
        :initial-route="route"
        :initial-crew="crew"
        :initial-order="order"
        @quay="showTab('quay')"
        @supply="forwardSupply"
        @remember="rememberVoyage"
        :busy="pending"
        :inventory="inventory"
        :item-name="itemName"
        @act="act"
        @inspect="$emit('inspect', $event)"
      >
        <template #stop>
          <details :open="river.water.best < 0 || starsPending">
            <summary>{{ t('games.homestead.lightStop') }}</summary>
            <RiverWaterway :challenge="starsPending" :key="river.day" :board="river.water" :busy="pending" @act="act" />
          </details>
        </template>
      </RiverVoyage>
      <RiverFreight
        v-else-if="tab === 'cargo'"
        ref="freightPanel"
        tabindex="-1"
        :river="river"
        :busy="pending"
        :inventory="inventory"
        :item-name="itemName"
        :initial-site="place.skill"
        :initial-cargo="cargo"
        @remember="rememberCargo"
        @act="act"
        @restore="restoreSite"
        @supply="forwardSupply"
        @inspect="$emit('inspect', $event)"
      />
      <template v-else-if="tab === 'stamps'">
        <p>{{ label('pages', { n: river.pages }) }} · {{ label('oneStamp') }}</p>
        <div class="stamps">
          <article
            v-for="(seal, index) in seals"
            :key="seal.skill"
            ref="sealPanels"
            :data-skill="seal.skill"
            tabindex="-1"
            :class="{ active: seal.active }"
          >
            <header class="row">
              <span
                v-if="!textMode"
                class="seal"
                aria-hidden="true"
                :style="{ backgroundPosition: (index % 3) * 50 + '% ' + Math.floor(index / 3) * 100 + '%' }"
              ></span>
              <div>
                <strong>{{ local(seal) }}</strong>
                <p>{{ label(seal.kind) }} · {{ label(seal.effect) }} +{{ seal.bp / 100 }}%</p>
              </div>
            </header>
            <button v-if="!seal.site.level" type="button" class="hs-mini" @click="restoreSite(seal.skill)">
              {{ label('needPlace', { place: local(seal.site) }) }} ↗
            </button>
            <button v-else-if="seal.pages > river.pages" type="button" class="hs-mini" @click="showTab('voyage')">
              {{ label('needPages', { n: seal.pages }) }} ↗
            </button>
            <button
              v-else
              type="button"
              class="hs-mini"
              :class="{ 'is-main': seal.active }"
              :disabled="pending || seal.active || (!seal.owned && river.tickets < seal.price)"
              @click="act({ action: 'FERRY_STAMP', target: seal.skill })"
            >
              {{ label(seal.active ? 'active' : seal.owned ? 'use' : 'unlockStamp')
              }}<template v-if="!seal.owned"> · {{ label('tokens', { n: seal.price }) }}</template>
            </button>
          </article>
        </div>
      </template>
    </template>
  </section>
</template>

<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { homesteadApi } from '@/api'
import { supplyGoal } from '@/utils/games/homesteadPlan'
import RiverSite from './RiverSite.vue'
import RiverPath from './RiverPath.vue'
import RiverCargo from './RiverCargo.vue'
import RiverVoyage from './RiverVoyage.vue'
import RiverFreight from './RiverFreight.vue'
import RiverWaterway from './RiverWaterway.vue'

const props = defineProps({
  inventory: Object,
  itemName: Function,
  skillName: Function,
  visitRiver: Function,
  riverRevision: Number,
  snapshotTime: Number,
  busy: Boolean,
  initialCargo: String,
  initialFocus: Object,
  textMode: Boolean,
})
const emit = defineEmits(['blueprint', 'chain', 'inspect', 'remember', 'supply'])
const { t, locale } = useI18n()
const label = (key, params) => t('games.homestead.river.' + key, params || {})
const local = (row, key = 'name') => (locale.value.startsWith('en') && row[key + 'En']) || row[key]
const starsPending = computed(
  () =>
    river.value.voyage.trip?.route === 'STARS' && river.value.voyage.routes.find((row) => row.code === 'STARS').commission?.progress < 2,
)
const boatyard = computed(() => river.value.quay.places[0])
const arrived = computed(() => river.value.voyage.routes[0].finished > 0)
const nextShop = computed(() => river.value.quay.places.find((site) => !site.level))
function accessible(site) {
  return site.level > 0 || (site === nextShop.value && (site === boatyard.value || arrived.value))
}
const tabs = computed(() => [
  'quay',
  ...(boatyard.value.level || river.value.voyage.trip ? ['voyage'] : []),
  ...(arrived.value || river.value.collected.length ? ['stamps'] : []),
  ...(river.value.wharves.some((row) => row.limit) ? ['cargo'] : []),
])
const river = ref(null)
const receipt = ref(null)
const receiptSite = ref('')
const failed = ref(false)
const sending = ref(false)
const fetching = ref(false)
const pending = computed(() => props.busy || sending.value || fetching.value)
const initial = props.initialCargo
  ? { tab: 'cargo', skill: props.initialCargo.split('_')[1], cargo: props.initialCargo }
  : props.initialFocus || {}
const cargo = ref(initial.cargo || '')
const tab = ref(initial.tab || 'quay')
const siteCode = ref(initial.skill || 'WOOD')
const preview = ref(initial.step || 0)
const route = ref(initial.route || '')
const crew = ref(initial.crew || '')
const order = ref(!!initial.order)
function rememberVoyage(selection) {
  route.value = selection.route
  crew.value = selection.crew
  order.value = !!selection.order
}
function rememberCargo(selection) {
  if (siteCode.value !== selection.skill) choose(selection)
  cargo.value = selection.cargo
}
watch([tab, siteCode, preview, route, crew, order, cargo], () => {
  emit('remember', {
    tab: tab.value,
    skill: siteCode.value,
    step: preview.value,
    route: route.value,
    crew: crew.value,
    order: order.value,
    cargo: cargo.value,
  })
})
const place = computed(() => river.value.quay.places.find((row) => row.skill === siteCode.value) || river.value.quay.places[0])
const fair = computed(() => river.value.quay.fair)
const seals = computed(() =>
  river.value.stamps
    .filter((seal) => accessible(river.value.quay.places.find((row) => row.skill === seal.skill)))
    .map((seal) => ({
      ...seal,
      site: river.value.quay.places.find((row) => row.skill === seal.skill),
      active: seal.skill === river.value.active,
      owned: river.value.collected.includes(seal.skill),
    })),
)

function forwardSupply(item, goal) {
  emit('supply', item, goal)
}
function prepareRepair(item, site, step) {
  const name = local(site) + ' · ' + label('stage', { n: step.level })
  forwardSupply(item, supplyGoal('RIVER', name, step.cost, { tab: 'quay', skill: site.skill, step: step.level }))
}
function preparePath(item, plan) {
  if (plan.action === 'repair') return prepareRepair(item, plan.site, plan.site.stages[plan.site.level])
  if (plan.action === 'depart') {
    forwardSupply(item, supplyGoal('RIVER', local(plan.route), plan.route.cost, { tab: 'voyage', route: plan.route.code }))
  } else if (plan.action === 'ship') {
    forwardSupply(
      item,
      supplyGoal('RIVER', label('cargo'), { [item]: plan.cargo.size }, { tab: 'cargo', skill: plan.site.skill, cargo: item }),
    )
  } else emit('chain', item)
}
function choose(site, step = 0) {
  receipt.value = null
  if (siteCode.value !== site.skill) cargo.value = ''
  siteCode.value = site.skill
  preview.value = step
}
function restore(site, quantity) {
  if (pending.value) return
  choose(site)
  act({ action: 'QUAY_RESTORE', target: site.skill, quantity })
}
async function visit(site, name) {
  choose(site)
  if (name === 'voyage' && !arrived.value) route.value = river.value.voyage.routes[0].code
  showTab(name)
  await nextTick()
  focusPanel(name === 'voyage' ? voyagePanel.value?.$el : freightPanel.value?.$el)
}
function showTab(name) {
  if (name === tab.value) return
  receipt.value = null
  if (name === 'quay' && arrived.value && nextShop.value) choose(nextShop.value)
  if (name === 'cargo' && !river.value.wharves.find((port) => port.skill === siteCode.value)?.limit)
    choose(river.value.wharves.find((port) => port.limit))
  tab.value = name
}
async function restoreSite(skill) {
  showTab('quay')
  const site = river.value.quay.places.find((row) => row.skill === skill)
  choose(accessible(site) ? site : arrived.value ? nextShop.value : boatyard.value)
  await nextTick()
  focusPanel(currentPanel())
}
const sitePanels = ref([])
function currentPanel() {
  return sitePanels.value.find((panel) => panel.$el.dataset.skill === siteCode.value)?.$el
}
function focusPanel(destination) {
  destination?.focus({ preventScroll: true })
  destination?.scrollIntoView({ block: 'nearest' })
}
const fairPanel = ref(null)
const voyagePanel = ref(null)
const freightPanel = ref(null)

const sealPanels = ref([])
async function follow(plan) {
  if (pending.value) return
  showTab(plan.tab)
  if (plan.action === 'repair') choose(plan.site)
  await nextTick()
  let destination
  if (plan.tab === 'quay') {
    if (plan.action === 'fair') fairPanel.value.open = true
    destination = plan.action === 'fair' ? fairPanel.value : currentPanel()
  } else if (plan.tab === 'voyage') {
    voyagePanel.value.selectRoute(plan.route.code)
    destination = voyagePanel.value.$el
  } else if (plan.tab === 'cargo') {
    freightPanel.value.choose(plan.site.skill, plan.cargo.item)
    destination = freightPanel.value.$el
  } else
    destination = sealPanels.value.find((row) => row.dataset.skill === (plan.stamp?.skill || river.value.active)) || sealPanels.value[0]
  await nextTick()
  focusPanel(destination)
}
async function load() {
  if (fetching.value || sending.value) return
  fetching.value = true
  failed.value = false
  try {
    const firstLoad = !river.value
    const data = await homesteadApi.river()
    if (!river.value && !props.initialCargo && data.voyage.trip) tab.value = 'voyage'
    river.value = data
    if (!tabs.value.includes(tab.value)) tab.value = 'quay'
    if (!accessible(place.value)) choose(boatyard.value)
    if (firstLoad && !initial.skill && !initial.tab && arrived.value && nextShop.value && tab.value === 'quay') choose(nextShop.value)
    if (firstLoad && !arrived.value && boatyard.value.level && !initial.tab && !props.initialCargo) tab.value = 'voyage'
    if (firstLoad && tab.value === 'quay' && initial.skill && accessible(place.value)) {
      await nextTick()
      focusPanel(currentPanel())
    }
  } catch {
    failed.value = true
  } finally {
    fetching.value = false
  }
}
onMounted(load)
watch([() => props.riverRevision, () => props.snapshotTime], ([version, time]) => {
  if (!river.value || sending.value) return
  const day = time && Math.floor((time + 8 * 3600000) / 86400000)
  if ((version != null && version > river.value.version) || day > river.value.day) load()
})
async function act({ action, target, quantity = 1 }) {
  if (pending.value) return
  sending.value = true
  receiptSite.value = action === 'QUAY_RESTORE' ? target : ''
  receipt.value = null
  try {
    const { day, version } = river.value
    const response = await props.visitRiver({ day, version, action, target, quantity })
    if (!response?.river) return
    river.value = response.river
    preview.value = 0
    if (!response.riverReceipt) receipt.value = { message: label('stale'), reward: {} }
    else if (!action.startsWith('VOY_')) {
      if (action === 'QUAY_RESTORE' && target === 'WOOD' && quantity === 1) crew.value = 'WOOD'
      receipt.value = response.riverReceipt
    }
  } finally {
    sending.value = false
  }
}
</script>

<style scoped>
.river {
  container-type: inline-size;
  min-width: 0;
  color: var(--color-text);
  font-size: 14px;
}
.river :deep(.hs-mini:disabled) {
  opacity: 0.6;
  cursor: default;
}
.river .stamps article.active .hs-mini {
  opacity: 1;
}
.river p {
  margin: 0;
  line-height: 1.6;
}
.river small {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.tabs,
.row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}
.tabs {
  border-bottom: 1px solid var(--hs-line);
  margin: 8px 0 14px;
  gap: 4px 12px;
}
.tabs button {
  border: none;
  background: none;
  cursor: pointer;
  color: var(--color-text-secondary);
  font: inherit;
  padding: 9px 5px;
}
.tabs button {
  border-bottom: 3px solid transparent;
}
.tabs button[aria-pressed='true'] {
  color: var(--hs-wood-ink);
  border-color: var(--color-brand);
  font-weight: 700;
}
.street {
  margin-top: 12px;
  background: var(--hs-grain), var(--hs-paper);
  border-radius: var(--hs-radius);
  border-block: 4px double var(--hs-line);
  box-shadow: var(--hs-inset);
}
.stamps article,
.fair {
  background: var(--hs-grain), var(--hs-paper);
  border: 1px solid var(--hs-line);
  box-shadow: var(--hs-inset);
  border-radius: var(--hs-radius);
  padding: 14px;
  display: grid;
  gap: 10px;
  margin-top: 12px;
}
.receipt {
  padding: 10px 12px;
  border-left: 3px solid var(--color-brand);
  background: var(--color-card-2);
  margin-bottom: 12px;
  line-height: 1.7;
}
.fair summary {
  cursor: pointer;
  color: var(--hs-wood-ink);
  font-weight: 600;
}
.stamps {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(240px, 100%), 1fr));
  gap: 10px;
}
.stamps article.active {
  border-color: var(--color-brand);
  box-shadow: var(--hs-lift);
}
.seal {
  width: 76px;
  height: 76px;
  background: url('@/assets/games/homestead/river-seals.webp') no-repeat;
  background-size: 300% 200%;
  border: 1px solid var(--hs-line);
  border-radius: 12px;
}
.stamps p {
  font-size: 12px;
}
@container (max-width:520px) {
  .tabs {
    gap: 0 7px;
  }
  .tabs button {
    padding: 7px 1px;
    font-size: 13px;
  }
}
</style>
