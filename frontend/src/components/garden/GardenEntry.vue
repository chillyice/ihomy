<template>
  <button
    v-if="preview || entry?.enabled"
    ref="note"
    class="garden-note"
    :class="{ 'has-letter': preview ? progress < 0 : entry?.note === 'MAIL' || entry?.note === 'CARE' }"
    :aria-label="t('gardenEntry.visit')"
    :title="t('gardenEntry.name')"
    aria-haspopup="dialog"
    :aria-expanded="inside"
    @click="visit"
  >
    <span>{{ t('gardenEntry.note') }}</span>
  </button>

  <Teleport to="body">
    <Transition name="garden-visit" @after-leave="focusNote">
      <section
        v-if="inside"
        ref="room"
        class="garden-room"
        :class="{ 'planting-room': useBenchView }"
        role="dialog"
        aria-modal="true"
        :aria-labelledby="
          guideOpen
            ? 'garden-guide-title'
            : tending
              ? 'pot-name'
              : reading
                ? 'garden-letter-title'
                : bookOpen && !benchFromBook
                  ? 'garden-book-title'
                  : 'garden-name'
        "
        tabindex="-1"
        @keydown.esc.stop.prevent="goBack"
        @keydown.tab="cycleFocus"
      >
        <button
          v-show="!tending && !reading && (!bookOpen || benchFromBook)"
          ref="back"
          class="garden-back"
          @click="benchFromBook ? closePot() : leave()"
        >
          <el-icon><Back /></el-icon>{{ t(benchFromBook ? 'garden.book.back' : 'gardenEntry.back') }}
        </button>
        <button v-if="!reading && !tending && !bookOpen && bookWorld" ref="bookTab" class="book-tab" @click="openBook">
          <img :src="journalArt" alt="" />{{ t('garden.book.title') }}
        </button>
        <GardenPlantingBench
          v-if="useBenchView"
          ref="plantingBench"
          :inert="reading || tending || (bookOpen && !benchFromBook)"
          :stage="benchStage"
          :plant="sillPlant"
          :busy="busy || applying || failed"
          :crop-name="cropName"
          :cost-hint="costHint"
          @apply="plantDirectly"
          @inspect="openPot"
        />
        <div v-show="!tending && !reading && (!bookOpen || benchFromBook)" class="garden-title">
          <h1 id="garden-name">{{ t('gardenEntry.name') }}</h1>
          <p v-if="!world && !failed" role="status">{{ t('common.loading') }}</p>
          <p v-else-if="world && !plot && !failed">{{ t('garden.noPot') }}</p>
          <button v-if="world" ref="letterLink" class="garden-reread" :disabled="busy || applying" @click="openLetter">
            {{ t((preview ? progress < 0 : mail) ? 'gardenEntry.envelope' : 'gardenEntry.reread') }}
          </button>
          <button v-if="progress === 8 && potReceipt" class="garden-reread" :disabled="busy || applying" @click="openPot">
            {{ t('garden.look.seeCut') }}
          </button>
          <label v-if="useBenchView && !preview && seedPackets.length > 1 && [0, 1, 2, 8].includes(progress)" class="bench-seed-choice">
            {{ t('garden.trade.choosePacket') }}
            <select :value="crop?.code" :disabled="busy || applying" @change="selectSeed($event.target.value)">
              <option v-for="pack in seedPackets" :key="pack.code" :value="pack.code">{{ pack.name }}</option>
            </select>
          </label>
        </div>
        <Transition name="garden-unfold">
          <article v-if="reading" class="garden-letter" aria-labelledby="garden-letter-title">
            <h2 id="garden-letter-title">{{ t('gardenEntry.salutation') }}</h2>
            <template v-if="preview">
              <p>{{ t('gardenEntry.letter') }}</p>
              <p class="letter-gift">{{ t('gardenEntry.gift') }}</p>
              <p class="garden-signature">{{ t('gardenEntry.signature') }}</p>
            </template>
            <template v-else>
              <div v-for="letter in letters" :key="letter.date">
                <p>{{ letter.text }}</p>
                <p class="garden-signature">{{ letter.signature }}</p>
              </div>
            </template>
            <button ref="fold" @click="closeLetter(true)">
              {{ t(bookOpen && taskVisit ? 'garden.hand.foldAndPlant' : 'gardenEntry.fold') }}
            </button>
          </article>
        </Transition>
        <GardenNotebook
          v-if="bookOpen && bookWorld"
          v-show="!tending && !reading && !guideOpen && !benchFromBook"
          ref="book"
          :world="bookWorld"
          :busy="busy"
          :active="!tending && !reading && !benchFromBook"
          :review="review"
          :trade="trade"
          :failed="failed"
          @exchange="exchange"
          @check="refresh"
          @resume="resumeTrade"
          @acknowledge="acknowledgeTrade"
          @claimed="refresh"
          @visit="visitPlot"
          @guide="openGuide"
          @back="closeBook"
        />
        <FirstPot
          v-if="tending && progress >= 0"
          v-show="!guideOpen"
          ref="potScene"
          :from-task="bookOpen && taskVisit"
          :prep-key="saveKey + ':bench:' + (preview ? 'preview' : 'member') + ':' + plot?.id"
          :weather="bookWorld?.world?.weather"
          :key="plot?.id"
          :step="progress"
          :growth="growth"
          :crop-code="cropCode"
          :crop-name="cropName"
          :preview="homeReview"
          :read-only="readOnly"
          :in-field="inField"
          :place="bookOpen ? place : ''"
          :crop-form="plot?.form || crop?.form"
          :busy="busy"
          :cost-hint="costHint"
          :first-shoot="firstShoot"
          :previous-stage="previousStage"
          :harvestable="harvestable"
          :thirsty="thirsty"
          :can-water="canWater"
          :can-sun="homeReview ? progress === 7 && !harvestable && !review.slip.inLight : canSun"
          :sun-rest="homeReview ? review.slip.inLight : plot?.sunCooldownSec > 0"
          :retry-sun="retrySun"
          :retry-water="retryWater"
          :already-watered="alreadyWatered"
          :cycle="homeReview ? 'preview' : [plot?.id, plot?.plantedAt].join('/')"
          :receipt="potReceipt"
          :harvest-error="harvestError"
          :seed-available="homeReview || !!crop"
          :packets="preview ? [] : seedPackets"
          @seed="selectSeed"
          @advance="advance"
          @harvest="harvest"
          @water="water"
          @sun="sun"
          @back="closePot"
          @tasks="viewTasks"
          @replay="replay"
          @sample="setSample"
          @observed="rememberGrowth"
          @guide="openGuide"
        />
        <CatgrassGuide v-if="guideOpen" :from-pot="tending" :dry="tending && thirsty" @back="closeGuide" />
        <div v-if="!preview && failed && !guideOpen" class="garden-sync" role="status">
          {{ t('garden.syncFailed') }} <button @click="refresh">{{ t('common.retry') }}</button>
        </div>
      </section>
    </Transition>
  </Teleport>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Back } from '@element-plus/icons-vue'
import { useAppBack } from '@/composables/useAppBack'
import journalArt from '@/assets/windowdesk/journal-linen.webp'
import GardenNotebook from './GardenNotebook.vue'
import GardenPlantingBench from './GardenPlantingBench.vue'
import CatgrassGuide from './CatgrassGuide.vue'
import { createGardenBookReview } from './gardenBookReview'
import FirstPot from './FirstPot.vue'
import { plantingStage, useWindowsill } from './useWindowsill'

const props = defineProps({ member: [Number, String], family: [Number, String], preview: Boolean })
const route = useRoute()
const router = useRouter()
const { t } = useI18n()
const note = ref(null)
const room = ref(null)
const back = ref(null)
const fold = ref(null)
const bookOpen = ref(false)
const guideOpen = ref(false)
let guideTrigger
function openGuide(trigger) {
  guideTrigger = trigger
  guideOpen.value = true
}
async function closeGuide() {
  guideOpen.value = false
  await nextTick()
  if (guideTrigger?.getClientRects().length) guideTrigger.focus({ preventScroll: true })
  else if (bookOpen.value) await book.value?.focus()
  else back.value?.focus({ preventScroll: true })
  guideTrigger = undefined
}
const bookTab = ref(null)
const book = ref(null)
const potScene = ref(null)
const plantingBench = ref(null)
const letterLink = ref(null)
const benchFromBook = ref(false)
const applying = ref(false)
const taskVisit = ref(false)
const saveKey = 'ihomy:garden:first-pot-preview:v1:' + (props.member ?? 'guest') + ':' + (props.family ?? 'guest')
function savedStep() {
  try {
    const raw = localStorage.getItem(saveKey)
    if (raw !== null && /^[0-8]$/.test(raw)) return Number(raw)
  } catch {
    /* The preview also works in memory. */
  }
  return -1
}
const inside = computed(() => route.name === 'Home' && route.query.garden === 'window')
const review = props.preview ? createGardenBookReview(t, saveKey) : null
const {
  entry,
  plot,
  homePlot,
  selectPlot,
  world,
  crop,
  seedPackets,
  selectSeed,
  trade,
  exchange,
  resumeTrade,
  acknowledgeTrade,
  mail,
  letters,
  busy,
  failed,
  receipt,
  harvestError,
  step,
  openMail,
  applyAtBench,
  advance: advanceLive,
  harvest: harvestLive,
  water: waterLive,
  canWater: canWaterLive,
  canSun,
  retrySun,
  sun: sunLive,
  retryWater,
  alreadyWatered,
  refresh,
} = useWindowsill(props, inside, review)
const homeReview = computed(() => props.preview && plot.value?.id === homePlot.value?.id)
const readOnly = computed(() => !!plot.value && plot.value.mine !== true)
const inField = computed(() => plot.value?.venue === 'BACKYARD')
const place = computed(() => {
  const p = plot.value
  if (!p) return ''
  const owner = inField.value
    ? t('garden.book.yard')
    : p.mine
      ? t('garden.book.own')
      : t('garden.book.ownerSill', { name: p.ownerName || t('garden.book.member') })
  return owner + ' · ' + t(inField.value ? 'garden.book.bedNo' : 'garden.book.potNo', { n: p.slotNo + 1 })
})
const localStep = ref(props.preview ? savedStep() : -1)
const progress = computed(() => (homeReview.value ? localStep.value : step.value))
// The local art review follows the reference spring cat-grass day. Member gardens always read plot.stage.
const reviewStageHours = [0, 2.4, 8.4, 14.4, 20.4, 24]
function savedSample() {
  try {
    const raw = localStorage.getItem(saveKey + ':growth')
    if (raw === 'dry') return raw
    const n = Number(raw)
    return Number.isInteger(n) && n >= 0 && n <= 5 ? n : 0
  } catch {
    return 0
  }
}
const sample = ref(props.preview && localStep.value === 7 ? savedSample() : 0)
const sillPlant = computed(() => {
  if (!props.preview) return homePlot.value
  const planted = localStep.value === 7 || localStep.value === 6
  return {
    ...homePlot.value,
    prepared: localStep.value >= 2,
    cropCode: planted ? 'CATGRASS' : null,
    cropName: planted ? t('garden.book.catgrass') : null,
    stage: planted ? (sample.value === 'dry' ? 2 : sample.value) : null,
    thirsty: planted && sample.value === 'dry',
    harvestable: planted && sample.value === 5,
  }
})
const bookWorld = computed(() => {
  const data = world.value
  if (!props.preview || !data) return data
  const qty = review.slip.grassStored + (data.fruits?.find((item) => item.cropCode === 'CATGRASS')?.qty || 0)
  return {
    ...data,
    plots: data.plots.map((p) => (p.id === homePlot.value?.id ? sillPlant.value : p)),
    fruits: qty ? [{ itemCode: 'CATGRASS', cropCode: 'CATGRASS', qty }] : [],
  }
})
function setSample(n) {
  if (!props.preview || ![0, 1, 2, 3, 4, 5, 'dry'].includes(n)) return
  sample.value = n
  try {
    localStorage.setItem(saveKey + ':growth', String(n))
    if (n === 'dry') localStorage.removeItem(saveKey + ':growth-start')
    else localStorage.setItem(saveKey + ':growth-start', String(Date.now() - reviewStageHours[n] * 3600000))
  } catch {
    /* Session preview. */
  }
}
function resumeGrowth() {
  if (!props.preview || document.hidden || localStep.value !== 7 || sample.value === 'dry') return
  try {
    const start = Number(localStorage.getItem(saveKey + ':growth-start'))
    if (!start) return setSample(sample.value)
    const hours = (Date.now() - start) / 3600000
    sample.value = Math.max(sample.value, reviewStageHours.filter((h) => h <= hours).length - 1)
  } catch {
    /* The manual studies are available without a device clock record. */
  }
}
const growth = computed(() => {
  if (!homeReview.value) return plot.value?.stage ?? 0
  if (progress.value !== 7) return 0
  return sample.value === 'dry' ? 2 : sample.value
})
const thirsty = computed(() =>
  homeReview.value ? progress.value === 7 && sample.value === 'dry' : !!plot.value?.cropCode && plot.value.thirsty === true,
)
const canWater = computed(() => (homeReview.value ? progress.value === 6 || thirsty.value : canWaterLive.value))
const planted = computed(() => (homeReview.value ? progress.value === 7 : !!plot.value?.cropCode))
const cropCode = computed(() => (homeReview.value ? 'CATGRASS' : plot.value?.cropCode || crop.value?.code))
const cropName = computed(() => plot.value?.cropName || crop.value?.name || '')
const harvestable = computed(() =>
  homeReview.value ? progress.value === 7 && growth.value === 5 : !!plot.value?.cropCode && plot.value.harvestable === true,
)
const potReceipt = computed(() =>
  homeReview.value
    ? progress.value === 8 && review.slip.lastCut > 0
      ? { cropCode: 'CATGRASS', name: t('garden.book.catgrass'), quantity: review.slip.lastCut }
      : null
    : receipt.value,
)
const useBenchView = computed(() => !!homePlot.value)
const benchStage = computed(() => {
  if (plot.value?.id === homePlot.value?.id) return plantingStage(progress.value)
  const p = sillPlant.value
  if (p?.cropCode) return p.harvestable || p.lastWateredAt ? 'done' : 'water'
  return p?.prepared ? 'dig' : 'pebbles'
})
async function plantDirectly(action) {
  if (
    applying.value ||
    busy.value ||
    failed.value ||
    !inside.value ||
    reading.value ||
    tending.value ||
    (bookOpen.value && !benchFromBook.value) ||
    !useBenchView.value ||
    plot.value?.id !== homePlot.value?.id ||
    action !== benchStage.value ||
    action === 'done'
  )
    return
  applying.value = true
  try {
    if (!props.preview) {
      await applyAtBench(action)
      return
    }
    if (action === 'water') setSample(0)
    const next = { pebbles: 1, soil: 2, dig: 5, seed: 6, water: 7 }
    save(next[action])
  } finally {
    applying.value = false
  }
}
const costHint = computed(() => {
  if (props.preview || !world.value) return ''
  if (progress.value === 1 && world.value.plots.some((p) => p.prepared)) return t('garden.prepareCost')
  if (progress.value === 5 && crop.value) return t('garden.sowCost', { price: crop.value.seedPrice })
  return ''
})
const tending = ref(false)
const firstShoot = ref(false)
const previousStage = ref(null)
const seenKey = computed(() =>
  homeReview.value ? saveKey + ':seen' : 'ihomy:garden:seen:' + props.member + ':' + props.family + ':' + plot.value?.id,
)
function viewedStage(n) {
  return (props.preview ? 'review' : plot.value?.plantedAt) + ':' + n
}
function openPot() {
  benchFromBook.value = false
  resumeGrowth()
  firstShoot.value = false
  previousStage.value = null
  if (planted.value) {
    try {
      const seen = localStorage.getItem(seenKey.value)
      const n = Number(seen?.slice(-1))
      if (seen === viewedStage(n) && n >= 0 && n <= 5) previousStage.value = n
      firstShoot.value = previousStage.value === 0 && growth.value === 1
    } catch {
      /* Show the current snapshot. */
    }
  }
  tending.value = true
}
function rememberGrowth() {
  if (!planted.value) return
  firstShoot.value = false
  try {
    localStorage.setItem(seenKey.value, viewedStage(growth.value))
  } catch {
    /* Optional visit history. */
  }
}
function syncProgress(event) {
  if (!props.preview) return
  if (event.key === saveKey + ':task-slip') {
    review.restoreSlip()
    return
  }
  if (event.key === saveKey + ':growth') {
    sample.value = savedSample()
    return
  }
  if (event.key !== saveKey) return
  localStep.value = savedStep()
  if (progress.value < 0) tending.value = false
}
let reviewTimer
onMounted(() => {
  if (!props.preview) return
  window.addEventListener('storage', syncProgress)
  document.addEventListener('visibilitychange', resumeGrowth)
  resumeGrowth()
  reviewTimer = setInterval(resumeGrowth, 60000)
})
onBeforeUnmount(() => {
  window.removeEventListener('storage', syncProgress)
  document.removeEventListener('visibilitychange', resumeGrowth)
  clearInterval(reviewTimer)
})
function save(step) {
  localStep.value = step
  try {
    if (step < 0) localStorage.removeItem(saveKey)
    else localStorage.setItem(saveKey, String(step))
  } catch {
    /* Retain this session's progress. */
  }
}
function advance(previous) {
  if (!homeReview.value) return advanceLive(previous)
  if (previous === 8 && progress.value === 8) {
    review.mark({ lastCut: 0 })
    setSample(0)
    save(2)
    return
  }
  if (previous === 6 && progress.value === 6) setSample(0)
  if (previous === progress.value && previous < 7) save(Math.max(previous + 1, savedStep()))
}
function harvest() {
  if (!harvestable.value) return
  if (!homeReview.value) return harvestLive()
  review.mark({ harvested: true, inLight: false, lastCut: 2, grassStored: review.slip.grassStored + 2 })
  save(8)
  setSample(0)
}
function water() {
  if (!canWater.value) return
  if (!homeReview.value) return waterLive()
  if (progress.value === 6) advance(6)
  else setSample(2)
}
function sun() {
  if (!homeReview.value) return sunLive()
  if (progress.value === 7 && !harvestable.value && !review.slip.inLight) review.mark({ sunned: true, inLight: true })
}
async function closePot() {
  const id = plot.value?.id
  tending.value = false
  benchFromBook.value = false
  if (bookOpen.value) {
    await book.value?.focus(id)
    return
  }
  await nextTick()
  back.value?.focus({ preventScroll: true })
}
async function openBook() {
  bookOpen.value = true
  await nextTick()
  book.value?.focus()
}
async function viewTasks() {
  tending.value = false
  bookOpen.value = true
  await nextTick()
  await book.value?.showTasks()
}
function visitPlot(id, fromTask = false) {
  if (busy.value || !selectPlot(id)) return
  taskVisit.value = fromTask
  if (id === homePlot.value?.id && useBenchView.value && benchStage.value !== 'done') {
    benchFromBook.value = true
    nextTick(() => back.value?.focus({ preventScroll: true }))
    return
  }
  if (progress.value < 0) {
    if (!fromTask) closeBook()
    openLetter()
  } else openPot()
}
async function closeBook() {
  benchFromBook.value = false
  bookOpen.value = false
  taskVisit.value = false
  selectPlot(null)
  await nextTick()
  bookTab.value?.focus({ preventScroll: true })
}
watch(plot, (current) => {
  if (!current && bookOpen.value && tending.value) closePot()
})
async function replay() {
  if (!props.preview) return
  review.resetSlip()
  try {
    localStorage.removeItem(saveKey + ':seen')
  } catch {
    /* The preview can restart without visit history. */
  }
  setSample(0)
  tending.value = false
  bookOpen.value = false
  selectPlot(null)
  save(-1)
  await nextTick()
  back.value?.focus({ preventScroll: true })
}
const reading = ref(false)

function visit() {
  router.push({ path: route.path, query: { ...route.query, garden: 'window' }, hash: route.hash, state: { gardenFrom: route.fullPath } })
}

function leave() {
  const query = { ...route.query }
  delete query.garden
  const home = { path: route.path, query, hash: route.hash }
  if (window.history.state?.gardenFrom === router.resolve(home).fullPath) router.back()
  else router.replace(home)
}

async function openLetter() {
  if (!props.preview && !(await openMail())) return
  if (!inside.value) return
  reading.value = true
  if (props.preview && progress.value < 0) save(Math.max(0, savedStep()))
  await nextTick()
  fold.value?.focus({ preventScroll: true })
}

async function closeLetter(continuePlanting = false) {
  reading.value = false
  if (bookOpen.value && taskVisit.value && !benchFromBook.value) {
    if (continuePlanting && progress.value >= 0) openPot()
    else await book.value?.showTasks()
    return
  }
  await nextTick()
  ;(letterLink.value || back.value)?.focus({ preventScroll: true })
}

function goBack() {
  if (!inside.value) return false
  if (guideOpen.value) {
    closeGuide()
    return true
  }
  if (tending.value && potScene.value?.cancelSun()) return true
  if (!tending.value && !reading.value && (!bookOpen.value || benchFromBook.value) && plantingBench.value?.cancel()) return true
  if (tending.value) closePot()
  else if (reading.value) closeLetter()
  else if (benchFromBook.value) closePot()
  else if (bookOpen.value) closeBook()
  else leave()
  return true
}
useAppBack(goBack)

function cycleFocus(event) {
  const buttons = Array.from(
    room.value.querySelectorAll('button:not(:disabled), select:not(:disabled), input:not(:disabled), summary'),
  ).filter((el) => !el.closest('[inert]') && el.getClientRects().length > 0)
  const first = buttons[0]
  const last = buttons.at(-1)
  const target = event.shiftKey && event.target === first ? last : !event.shiftKey && event.target === last ? first : null
  if (target) {
    event.preventDefault()
    target.focus({ preventScroll: true })
  }
}

function focusNote() {
  if (!inside.value) note.value?.focus({ preventScroll: true })
}

// 场景在 body 上，首页保留滚动位置。离开、切号或导航中断都归还交互权。
let releaseHome
watch(
  inside,
  async (visible) => {
    releaseHome?.()
    if (!visible) {
      guideOpen.value = false
      guideTrigger = undefined
      reading.value = false
      tending.value = false
      benchFromBook.value = false
      bookOpen.value = false
      selectPlot(null)
      return
    }
    await nextTick()
    if (!inside.value || !room.value) return
    const app = document.getElementById('app')
    const wasInert = app?.inert
    back.value?.focus({ preventScroll: true })
    if (app) app.inert = true
    document.documentElement.classList.add('garden-visiting')
    releaseHome = () => {
      if (app) app.inert = wasInert
      document.documentElement.classList.remove('garden-visiting')
      releaseHome = undefined
    }
  },
  { immediate: true, flush: 'post' },
)
onBeforeUnmount(() => releaseHome?.())
</script>

<style scoped>
.garden-note {
  position: fixed;
  z-index: var(--z-float);
  inset-inline-end: max(4px, env(safe-area-inset-right));
  top: 38%;
  width: 75px;
  min-height: 65px;
  padding: 14px 9px 10px;
  border: 0;
  border-radius: 2px 3px 12px 2px;
  background: linear-gradient(149deg, #ead7ac, #f8ebca 65%, #e8cf99 95%, #ceaf7f);
  color: #57472f;
  box-shadow: -2px 4px 7px #3a2f2338;
  transform: rotate(-5deg);
  cursor: pointer;
  font:
    500 16px/1.3 KaiTi,
    STKaiti,
    cursive;
  text-wrap: balance;
}
.garden-note::before {
  content: '';
  position: absolute;
  top: -5px;
  left: 28%;
  width: 43%;
  height: 12px;
  background: #d3c7a6bb;
  transform: rotate(7deg);
}
.garden-note.has-letter::after {
  content: '';
  position: absolute;
  right: 7px;
  bottom: 7px;
  width: 9px;
  height: 5px;
  background: #65704f;
  border-radius: 100% 0;
  transform: rotate(-22deg);
}
.garden-note:hover,
.garden-note:focus-visible {
  transform: rotate(-2deg) translateX(-3px);
}
:global(html.garden-visiting) {
  overflow: hidden;
}
.garden-room {
  position: fixed;
  inset: 0;
  z-index: var(--z-immersive);
  isolation: isolate;
  container-type: size;
  overflow: hidden;
  background: #e6d5b8;
  color: #433b2d;
}
.garden-room button {
  font-family: inherit;
  color: inherit;
  cursor: pointer;
}
.garden-back,
.garden-letter button {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 44px;
  padding: 7px 17px;
  border: 1px solid #aa9676;
  border-radius: 7px;
  background: #fbf3dd;
  font-size: 15px;
}
.garden-back {
  position: absolute;
  z-index: 1;
  top: max(56px, calc(env(safe-area-inset-top) + 10px));
  left: max(18px, env(safe-area-inset-left));
  box-shadow: 0 2px 6px #45382024;
}
.book-tab {
  position: absolute;
  z-index: 1;
  right: max(18px, env(safe-area-inset-right));
  top: max(56px, calc(env(safe-area-inset-top) + 10px));
  display: flex;
  align-items: center;
  min-height: 44px;
  gap: 6px;
  padding: 3px 12px 3px 4px;
  font-size: 15px;
  background: #f7efd8;
  border: 1px solid #ac9c77;
  border-radius: 4px 8px 8px 4px;
  box-shadow: 0 2px 6px #45382024;
}
.book-tab img {
  width: 35px;
  height: 35px;
  object-fit: contain;
}
.garden-title {
  position: absolute;
  left: max(5%, env(safe-area-inset-left));
  bottom: max(4%, calc(env(safe-area-inset-bottom) + 12px));
  max-width: 46%;
  padding: 10px 16px;
  background: #f8edcfef;
  border-inline-start: 4px solid #717a56;
  box-shadow: 1px 3px 6px #46341e30;
  transform: rotate(-1deg);
}
.garden-title h1,
.garden-letter h2 {
  margin: 0;
  color: #443b2d;
  font-size: clamp(20px, 2.4vw, 36px);
  font-weight: 600;
  line-height: 1.2;
  letter-spacing: 0.045em;
}
.garden-title p {
  margin: 5px 0 0;
  color: #645942;
  font-size: 13px;
}
.garden-letter {
  position: absolute;
  inset: 50% auto auto 50%;
  translate: -50% -50%;
  width: min(390px, calc(100% - 44px));
  max-height: 68%;
  overflow: auto;
  box-sizing: border-box;
  padding: clamp(22px, 4vw, 42px);
  background: linear-gradient(175deg, #fff8e6 25%, #f3e7cb 50%, #faf0d9 51%, #fff8e5);
  box-shadow: 2px 8px 26px #49362345;
  transform: rotate(-1deg);
}
.garden-reread {
  min-height: 44px;
  padding: 2px 0;
  font-size: 13px;
  text-decoration: underline;
  text-underline-offset: 3px;
  background: none;
  border: none;
}
.planting-room .garden-back,
.planting-room .book-tab {
  top: max(12px, env(safe-area-inset-top));
}
.planting-room .garden-title {
  top: max(12px, env(safe-area-inset-top));
  bottom: auto;
  left: 50%;
  transform: translateX(-50%);
  max-width: min(42%, 360px);
  padding: 5px 13px;
  border: 1px solid #b6a384;
  border-radius: 5px;
  text-align: center;
  background: #fff6e2f2;
}
.planting-room .garden-title h1 {
  font-size: clamp(16px, 1.7vw, 24px);
}
.planting-room .garden-reread {
  margin: 0;
  min-height: 36px;
}
.bench-seed-choice {
  display: block;
  font-size: 13px;
}
.bench-seed-choice select {
  padding: 4px;
  max-width: 100%;
  color: inherit;
}
@media (max-width: 580px) {
  .planting-room .garden-back {
    left: max(8px, env(safe-area-inset-left));
    padding-inline: 8px;
  }
  .planting-room .book-tab {
    right: max(8px, env(safe-area-inset-right));
    padding-inline: 6px;
  }
  .planting-room .book-tab img {
    width: 24px;
    height: 24px;
  }
  .planting-room .garden-title {
    top: max(68px, calc(env(safe-area-inset-top) + 56px));
    max-width: 84%;
  }
}
.garden-sync {
  position: absolute;
  right: 12px;
  top: 12px;
  background: #fff3da;
  color: #503e2b;
  padding: 8px;
  border-radius: 6px;
}
.garden-sync button {
  background: transparent;
  border: 0;
  text-decoration: underline;
}
.garden-letter .letter-gift {
  font-size: 14px;
  color: #566a47;
}
.garden-letter h2 {
  font-size: 21px;
}
.garden-letter p {
  margin: 20px 0;
  line-height: 1.85;
}
.garden-signature {
  text-align: end;
}
.garden-room button:focus-visible,
.garden-note:focus-visible {
  outline: 3px solid #405744;
  outline-offset: 3px;
}
.garden-visit-enter-active,
.garden-visit-leave-active {
  transition: opacity 0.25s ease;
}
.garden-visit-enter-from,
.garden-visit-leave-to {
  opacity: 0;
}
.garden-unfold-enter-active,
.garden-unfold-leave-active {
  transition:
    opacity 0.24s,
    transform 0.24s;
}
.garden-unfold-enter-from,
.garden-unfold-leave-to {
  opacity: 0;
  transform: translateY(12px) rotate(2deg);
}
@media (max-width: 600px) {
  .garden-note {
    width: 62px;
    min-height: 62px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .garden-visit-enter-active,
  .garden-visit-leave-active,
  .garden-unfold-enter-active,
  .garden-unfold-leave-active {
    transition: none;
  }
}
</style>
