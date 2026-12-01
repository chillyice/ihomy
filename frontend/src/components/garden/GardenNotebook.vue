<template>
  <div class="book-shade">
    <section class="book" :aria-label="t('garden.book.title')">
      <header class="book-cover">
        <div class="bookplate" aria-hidden="true"></div>
        <h2 id="garden-book-title">{{ t('garden.book.title') }}</h2>
        <button ref="close" class="fold" @click="emit('back')">{{ t('garden.book.close') }}</button>
      </header>
      <nav :aria-label="t('garden.book.locations')">
        <button v-for="tab in tabs" :key="tab" :aria-pressed="tab === page" @click="page = tab">
          <el-icon aria-hidden="true"><component :is="icons[tab]" /></el-icon>
          {{ tabLabel(tab) }}
        </button>
      </nav>
      <div ref="entries" class="entries">
        <GardenToday v-if="page === 'today'" :world="world" :busy="busy" @visit="emit('visit', $event)" />
        <div v-else class="page-heading">
          <h3 class="page-title">{{ tabLabel(page) }}</h3>
          <span v-if="page === 'store' && Number.isFinite(world.inventoryCap)" class="capacity">
            {{ t('garden.journal.capacity', { used: world.inventoryUsed, max: world.inventoryCap }) }}
          </span>
        </div>
        <GardenField v-if="page === 'yard'" :plots="yard" :busy="busy" @visit="emit('visit', $event)" />
        <GardenStore
          v-if="page === 'store' && !review"
          :world="world"
          :trade="trade"
          :disabled="busy || failed"
          @exchange="(...args) => emit('exchange', ...args)"
          @check="emit('check')"
          @resume="emit('resume')"
          @acknowledge="emit('acknowledge')"
        />
        <GardenTaskSlip
          v-if="page === 'tasks' && active"
          :world="world"
          :review="review"
          :busy="busy"
          @visit="emit('visit', $event, true)"
          @claimed="emit('claimed')"
        />
        <section v-for="group in groups" :key="group.key">
          <h4 v-if="page === 'family'">{{ t('garden.book.ownerSill', { name: group.name }) }}</h4>
          <button v-for="p in group.plots" :key="p.id" :data-plot="p.id" class="entry" :disabled="busy" @click="emit('visit', p.id)">
            <span class="sketch" :class="{ growing: p.cropCode && p.stage > 0, full: p.stage >= 3, dry: p.thirsty }" aria-hidden="true">
              <i></i><i></i><i></i><b></b>
            </span>
            <span class="caption"
              ><strong>{{ p.cropName || (p.cropCode ? p.cropCode : t('garden.book.empty')) }}</strong>
              <small>{{ slot(p) }} · {{ status(p) }}</small></span
            >
            <span class="arrow" aria-hidden="true">›</span>
          </button>
        </section>
        <p v-if="(page === 'own' || page === 'family') && !groups.length" class="empty">
          {{ t(page === 'own' ? 'garden.noPot' : 'garden.book.noFamily') }}
        </p>
        <div v-if="review && page === 'store'" class="stores">
          <p v-if="!items.length">{{ t('garden.book.storeEmpty') }}</p>
          <p v-for="item in items" :key="item.itemCode">{{ item.name }} ×{{ item.qty }}</p>
        </div>
      </div>
      <button class="guide-link" @click="emit('guide', $event.currentTarget)">
        <el-icon aria-hidden="true"><Reading /></el-icon> {{ t('garden.guide.title') }} <span aria-hidden="true">›</span>
      </button>
    </section>
  </div>
</template>

<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Box, Calendar, House, MapLocation, Memo, Reading, User } from '@element-plus/icons-vue'
import GardenField from './GardenField.vue'
import GardenToday from './GardenToday.vue'
import GardenTaskSlip from './GardenTaskSlip.vue'
import GardenStore from './GardenStore.vue'
const props = defineProps({
  world: { type: Object, required: true },
  busy: Boolean,
  active: Boolean,
  review: Object,
  trade: Object,
  failed: Boolean,
})
const emit = defineEmits(['visit', 'back', 'claimed', 'guide', 'exchange', 'check', 'acknowledge', 'resume'])
const { t } = useI18n()
const page = ref('today')
const close = ref(null)
const entries = ref(null)
const icons = { today: Calendar, tasks: Memo, own: House, family: User, yard: MapLocation, store: Box }
const tabLabel = (tab) => t(tab === 'today' ? 'garden.journal.today' : 'garden.book.' + tab)
const yard = computed(() =>
  props.world.plots.filter((p) => p.venue === 'BACKYARD' && p.ownerUid === '').sort((a, b) => a.slotNo - b.slotNo),
)
const tabs = computed(() => ['today', 'tasks', 'own', 'family', ...(yard.value.length ? ['yard'] : []), 'store'])
watch(tabs, (available) => {
  if (!available.includes(page.value)) page.value = 'today'
})
watch(page, () => {
  if (entries.value) entries.value.scrollTop = 0
})
const groups = computed(() => {
  const byOwner = new Map()
  for (const p of props.world.plots) {
    const tab = p.venue === 'WINDOWSILL' ? (p.mine === true ? 'own' : 'family') : null
    if (tab !== page.value) continue
    const key = p.ownerUid || tab
    if (!byOwner.has(key)) byOwner.set(key, { key, name: p.ownerName || t('garden.book.member'), plots: [] })
    byOwner.get(key).plots.push(p)
  }
  return [...byOwner.values()].map((group) => ({ ...group, plots: group.plots.sort((a, b) => a.slotNo - b.slotNo) }))
})
const items = computed(() =>
  [...(props.world.seeds || []), ...(props.world.fruits || [])]
    .filter((s) => s.qty > 0)
    .map((s) => {
      const crop = props.world.unlockedCrops?.find((c) => c.code === s.cropCode)?.name || s.cropCode || s.itemCode
      return { ...s, name: s.itemCode.startsWith('SEED_') ? t('garden.seedPacket', { crop }) : crop }
    }),
)
function slot(p) {
  return t(p.venue === 'BACKYARD' ? 'garden.book.bedNo' : 'garden.book.potNo', { n: p.slotNo + 1 })
}
function status(p) {
  if (p.harvestable) return t('garden.book.ripe')
  if (p.thirsty) return t('garden.book.dry')
  if (p.cropCode) return t('garden.book.stageNames.' + (p.stage ?? 0))
  return t(p.prepared || p.venue === 'BACKYARD' ? 'garden.book.soil' : 'garden.book.unprepared')
}
async function focus(id) {
  await nextTick()
  const buttons = entries.value?.querySelectorAll('button[data-plot]')
  const previous = Array.from(buttons || []).find((b) => b.dataset.plot === String(id) && !b.disabled)
  const tab = close.value?.closest('section.book')?.querySelector('nav [aria-pressed="true"]')
  ;(previous || (id != null && tab) || close.value)?.focus({ preventScroll: true })
}
async function showTasks() {
  page.value = 'tasks'
  await nextTick()
  close.value?.closest('section.book')?.querySelector('nav [aria-pressed="true"]')?.focus({ preventScroll: true })
}
defineExpose({ focus, showTasks })
</script>

<style scoped>
.book-shade {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  padding: max(12px, env(safe-area-inset-top)) 12px max(12px, env(safe-area-inset-bottom));
  background: #39352664;
}
.book {
  --paper: #faf6e9;
  --ink: #3e4938;
  --edge: #c9c1a8;
  width: min(100%, 870px);
  height: min(80dvh, 608px);
  min-height: 0;
  display: grid;
  grid-template: 'cover entries' auto 'nav entries' 1fr 'guide entries' auto / minmax(210px, 30%) minmax(0, 1fr);
  overflow: hidden;
  box-sizing: border-box;
  background: #efe9d4;
  color: #453c2b;
  border: 1px solid #929477;
  border-left: 6px solid #75866a;
  border-radius: 7px 13px 13px 6px;
  box-shadow:
    2px 3px #d1c6a7,
    4px 6px #79836b,
    0 12px 30px #352b1d44;
}
.book-cover {
  grid-area: cover;
  position: relative;
  padding: 19px 20px 9px;
}
.bookplate {
  height: clamp(44px, 11vh, 90px);
  margin-bottom: 12px;
  border: 4px solid #fff9e9;
  background: #d7ceab url('@/assets/garden/windowsill.webp') center 53% / cover;
  box-shadow: 0 1px 3px #4c453838;
  transform: rotate(-1.5deg);
}
.entry {
  display: flex;
  align-items: center;
  gap: 10px;
}
h2 {
  margin: 0;
  color: var(--ink);
  font-size: clamp(22px, 2.4vw, 29px);
  line-height: 1.3;
}
button {
  font: inherit;
  color: inherit;
  cursor: pointer;
  min-height: 44px;
}
.fold {
  border: 0;
  padding: 0;
  font-size: 13px;
  color: #5c6247;
  background: transparent;
  text-decoration: underline;
  text-underline-offset: 4px;
}
.guide-link {
  grid-area: guide;
  margin: 3px 15px 9px;
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 5px 7px;
  border: none;
  border-top: 1px solid #c7bd9e;
  background: transparent;
  color: #475e41;
  font-size: 14px;
}
.guide-link span:last-child {
  margin-left: auto;
}
nav {
  grid-area: nav;
  display: flex;
  flex-direction: column;
  align-self: stretch;
  overflow-y: auto;
  min-height: 0;
  padding: 0 12px;
  overscroll-behavior: contain;
}
nav button {
  flex: none;
  display: flex;
  gap: 12px;
  align-items: center;
  padding: 6px 14px;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: #505844;
  text-align: start;
  font-size: 14px;
}
nav button[aria-pressed='true'] {
  background: #536c54;
  color: #fffae9;
}
button:focus-visible {
  outline: 2px solid #365744;
  outline-offset: -2px;
}
nav button[aria-pressed='false']:hover {
  background: #e0dfc8;
}
.entries {
  grid-area: entries;
  min-height: 0;
  min-width: 0;
  overflow: auto;
  overscroll-behavior: contain;
  padding: clamp(18px, 3.2vw, 36px);
  background: linear-gradient(90deg, #d8d0b9, #f0ead8 8px, var(--paper) 22px);
  border-inline-start: 1px solid var(--edge);
  scrollbar-width: thin;
}
.page-title {
  color: var(--ink);
  font-size: clamp(23px, 3vw, 30px);
  margin: 0;
}
.page-heading {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 5px 16px;
  margin: 0 0 14px;
}
.capacity {
  color: #68654e;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}
h4 {
  margin: 15px 0 2px;
  font-size: 14px;
  color: #626346;
}
.entry {
  width: 100%;
  text-align: start;
  padding: 9px 2px;
  border: 0;
  border-bottom: 1px solid #cfc7ad;
  background: transparent;
}
.entry:hover,
.entry:focus-visible {
  background: #ecebd6;
}
.caption {
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
}
.caption strong,
.caption small {
  display: block;
}
.caption small,
.stores small {
  color: #676350;
  font-size: 13px;
}
.arrow {
  color: #697456;
  font-size: 24px;
}
.sketch {
  position: relative;
  flex: 0 0 45px;
  height: 39px;
}
.sketch b {
  position: absolute;
  left: 9px;
  bottom: 2px;
  width: 27px;
  height: 13px;
  background: #bd8569;
  border-top: 4px solid #805d44;
  border-radius: 3px 3px 10px 10px;
  transform: rotate(-3deg);
}
.sketch.growing i {
  position: absolute;
  left: 20px;
  bottom: 15px;
  width: 7px;
  height: 17px;
  background: #869761;
  border-radius: 100% 0 90% 0;
  transform: rotate(-23deg);
  transform-origin: bottom;
}
.sketch i:nth-child(2) {
  height: 12px;
  transform: rotate(-56deg);
}
.sketch i:nth-child(3) {
  height: 14px;
  transform: rotate(32deg);
}
.sketch.full i {
  width: 9px;
  height: 22px;
}
.sketch.dry i {
  scale: 1 0.73;
  background: #9d9c62;
}
.empty,
.stores p {
  font-size: 14px;
  margin: 8px 0;
}
@media (max-width: 620px) {
  .book {
    width: min(100%, 460px);
    height: min(88dvh, 740px);
    grid-template: 'cover' auto 'nav' auto 'entries' minmax(0, 1fr) 'guide' auto / minmax(0, 1fr);
  }
  .book-cover {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 8px 13px;
  }
  .bookplate {
    width: 48px;
    height: 36px;
    border-width: 2px;
    margin: 0;
  }
  .fold {
    margin-inline-start: auto;
  }
  nav {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 2px;
    padding: 0 9px 7px;
  }
  nav button {
    gap: 4px;
    justify-content: center;
    text-align: center;
    padding: 4px;
    font-size: 13px;
    line-height: 1.15;
  }
  .entries {
    border-inline-start: 0;
    border-top: 1px solid var(--edge);
    background: var(--paper);
    padding: 16px;
  }
  .guide-link {
    margin: 0;
    padding: 4px 16px;
  }
}
@media (max-height: 520px) {
  .book {
    height: calc(100dvh - 26px);
  }
  .bookplate {
    display: none;
  }
  .book-cover {
    padding-block: 5px;
  }
}
</style>
