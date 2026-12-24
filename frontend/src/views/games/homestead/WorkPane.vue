<template>
  <div class="work-directory">
    <template v-if="picker">
      <!-- 拆解:左边虚线方框挑稀有物,点一件后弹窗看拆解详情并开工 -->
      <div v-if="pickerRows.length" class="hs-service">
        <ItemPicker
          :model-value="chosen"
          :label="$t('games.homestead.picker.recycleItem')"
          :placeholder="$t('games.homestead.picker.choose', { n: pickerRows.length })"
          :groups="pickerGroups"
          @update:model-value="openWork"
        />
        <div class="hs-inspector is-idle">
          <h3>{{ $t('games.homestead.picker.idleTitle') }}</h3>
          <p class="hs-empty">{{ $t('games.homestead.picker.recycleHint') }}</p>
          <div class="action-buttons">
            <button type="button" class="hs-card-go" disabled>{{ $t('games.homestead.start') }}</button>
          </div>
        </div>
      </div>
      <p v-else class="hs-empty">{{ $t('games.homestead.workshop.recycleEmpty') }}</p>
    </template>
    <slot v-else-if="$slots.catalog" name="catalog" :selected="isOpen ? chosen : ''" :open="openWork" :qty-text="qtyText" />
    <div v-else-if="!embedded" class="work-layout" :class="{ 'hs-place-dir': !!region }">
      <!-- 采集地区目录:左列竖排(图标 + 地区名),右侧摆这一带的活 -->
      <nav v-if="region" class="hs-place-list work-zones" :aria-label="$t('games.homestead.workshop.stage.ZONE')">
        <button
          v-for="group in regions"
          :key="group.key"
          type="button"
          class="hs-place-item"
          :class="{ 'is-on': group.key === region.key, 'is-locked': group.locked }"
          :aria-pressed="group.key === region.key"
          @click="pickedRegion = group.key"
        >
          <span class="hs-place-art" aria-hidden="true">
            <PlaceArt :code="'ZONE_' + group.skill + '_T' + group.tier" :size="32" />
          </span>
          <span class="hs-place-copy">
            <strong>{{ group.name }}</strong>
            <small>{{ $t('games.homestead.level', { n: group.level }) }}</small>
          </span>
        </button>
      </nav>
      <div ref="workBody" class="hs-place-body work-zone-body">
        <div v-if="filterable" class="work-filters">
          <select v-model="pickedStage" :aria-label="t('games.homestead.workCard.purpose')">
            <option value="">{{ t('games.homestead.workCard.allUses') }}</option>
            <option v-for="group in catalogGroups" :key="group.stage" :value="group.stage">{{ group.label }}</option>
          </select>
          <label><input v-model="knownOnly" type="checkbox" />{{ t('games.homestead.workCard.unlocked') }}</label>
        </div>
        <p v-if="filterable && !shownGroups.length" class="hs-empty">{{ t('games.homestead.workCard.noUnlocked') }}</p>
        <section v-for="group in shownGroups" :key="group.stage" class="work-section">
          <h3 v-if="!pickedStage && catalogGroups.length > 1" class="work-heading">{{ group.label }}</h3>
          <ItemTiles
            class="work-cards"
            :rows="group.rows"
            :selected="isOpen ? chosen : ''"
            :label="group.label"
            @select="openWork($event.code)"
          >
            <template #default="{ row: job }">
              <span class="work-mark" aria-hidden="true">
                <PlaceArt v-if="job.zone || job.gatherAll" :code="'ZONE_' + job.skill + '_T' + job.zoneTier" class="work-place-art" />
                <MaterialIcon v-else-if="itemArt(job.outputItem)" :code="job.outputItem" />
                <img v-else-if="skillArt[job.skill]" :src="skillArt[job.skill]" alt="" width="34" height="34" />
                <el-icon v-else><Box /></el-icon>
              </span>
              <span class="work-copy">
                <strong>{{ job.name }}</strong>
                <small :class="{ 'locked-level': job.level > job.currentLevel }">{{ job.badge }}</small>
              </span>
            </template>
          </ItemTiles>
        </section>
      </div>
    </div>

    <ActionDialog :embedded="embedded" v-model="isOpen" sheet :title="row?.name || ''">
      <template #header="{ titleId }">
        <WorkHeading
          v-if="row"
          :title-id="titleId"
          :name="row.name"
          :brief="row.brief"
          :level="row.level"
          :locked="row.level > row.currentLevel"
        >
          <PlaceArt v-if="row.zone || row.gatherAll" :code="'ZONE_' + row.skill + '_T' + row.zoneTier" :size="42" />
          <MaterialIcon v-else-if="itemArt(row.product?.code)" :code="row.product.code" />
          <img v-else-if="skillArt[row.skill]" :src="skillArt[row.skill]" alt="" width="42" height="42" />
          <el-icon v-else><Box /></el-icon>
        </WorkHeading>
      </template>
      <p v-if="expired" role="status">{{ $t('games.homestead.queue.finished') }}</p>
      <div v-else-if="row" class="work-sheet">
        <div v-if="row.productEffects.length" class="work-effects">
          <span>{{ $t('games.homestead.workCard.stats') }}</span>
          <strong v-for="effect in row.productEffects" :key="effect">{{ effect }}</strong>
        </div>
        <button v-if="returnWork" class="back-recipe" type="button" @click="$emit('back')">
          ← {{ $t('games.homestead.materialsPlan.back', { item: returnWork }) }}
        </button>
        <OrderDetails
          v-if="compactOrder"
          v-model="orderCount"
          :row="row"
          :preview="preview"
          :plan="plan"
          :duration="etaText"
          @inspect="inspectMaterial"
        >
          <LoadoutSelect v-model="loadoutIndex" :loadouts="loadouts" />
        </OrderDetails>
        <template v-else>
          <section v-if="row.inputs.length" class="work-cost">
            <div class="work-row-title">
              <h3>{{ $t('games.homestead.workCard.cost') }}</h3>
              <span v-if="plan">{{ $t('games.homestead.workCard.nowQty', { n: plan.available }) }}</span>
              <span v-if="plan?.atTail != null && plan.atTail !== plan.available">{{
                $t(editing ? 'games.homestead.queue.beforeCount' : 'games.homestead.workCard.afterQty', { n: plan.atTail })
              }}</span>
            </div>
            <div class="work-materials">
              <button
                type="button"
                v-for="need in plan?.bill || row.inputs"
                :key="need.item"
                :data-hs-item="need.item"
                :class="{ 'is-short': need.have < need.qty && (need.atTail ?? need.have) < need.qty }"
                @click="inspectMaterial(need.item)"
              >
                <span class="work-amount"
                  ><MaterialIcon v-if="itemArt(need.item)" :code="need.item" /><el-icon v-else><Box /></el-icon>
                  <b>×{{ fmtNumber(need.qty) }}</b>
                </span>
                <span class="cost-name">{{ need.name }}</span>
                <span class="stock">
                  <template v-if="need.atTail != null && need.atTail !== need.have">
                    {{ $t(editing ? 'games.homestead.queue.beforeStock' : 'games.homestead.workCard.tail', { n: fmtNumber(need.atTail) }) }}
                    <small v-if="need.atTail < need.qty">{{
                      $t('games.homestead.workCard.below', { n: fmtNumber(need.qty - need.atTail) })
                    }}</small>
                  </template>
                  <template v-else-if="need.have < need.qty">{{
                    $t('games.homestead.workCard.below', { n: fmtNumber(need.qty - need.have) })
                  }}</template>
                  <template v-else>{{ $t('games.homestead.workCard.current', { n: fmtNumber(need.have) }) }}</template>
                </span>
              </button>
            </div>
          </section>
          <section class="work-yield">
            <div class="work-row-title">
              <h3>{{ $t('games.homestead.workCard.gain') }}</h3>
              <span v-if="row.product?.kitchenPrice">{{
                row.kitchenRemaining
                  ? $t('games.homestead.market.kitchen', { n: fmtNumber(row.product.kitchenPrice) })
                  : $t('games.homestead.market.innFull')
              }}</span>
              <span v-if="row.zone || row.gatherAll">{{ $t('games.homestead.workCard.oneOf') }}</span>
              <span v-else-if="runTimesValue > 1">{{ $t('games.homestead.workCard.total', { n: fmtNumber(runTimesValue) }) }}</span>
              <span v-else-if="row.maxed || preview?.maxed">{{ $t('games.homestead.workCard.per') }}</span>
              <span v-if="!row.maxed && !preview?.maxed">{{ $t('games.homestead.workCard.perXp', { n: preview?.xp ?? row.xp }) }}</span>
            </div>
            <div class="work-yields">
              <button
                v-for="gain in gainRows"
                :key="gain.key"
                type="button"
                :data-hs-item="gain.item"
                :class="{ chance: gain.rare }"
                @click="inspectMaterial(gain.item)"
              >
                <MaterialIcon v-if="itemArt(gain.item)" :code="gain.item" /><el-icon v-else><Box /></el-icon>
                <span>{{ gain.name }}</span>
                <b>{{ gain.value }}</b>
              </button>
            </div>
          </section>
        </template>
        <div v-if="existing" class="work-order">
          <span>
            {{ existing.current ? $t('games.homestead.queue.active') : $t('games.homestead.queue.waiting', { n: existing.index }) }}
            ·
            {{
              existing.times
                ? $t('games.homestead.queue.progress', existingProgress)
                : $t('games.homestead.queue.foreverDone', { n: existing.done })
            }}
            <template v-if="existing.loadoutName"> · {{ existing.loadoutName }}</template>
          </span>
          <button type="button" class="hs-mini" @click="editing ? another() : edit(existing)">
            {{ $t(editing ? 'games.homestead.queue.another' : 'games.homestead.queue.editExisting') }}
          </button>
        </div>
        <div v-if="!picker && !compactOrder" class="work-fields" :class="{ 'is-existing': editing }">
          <LoadoutSelect v-if="!editing" v-model="loadoutIndex" :loadouts="loadouts" />
          <label class="work-runs">
            <span>{{
              $t(editing ? 'games.homestead.queue.remaining' : appendOnly ? 'games.homestead.queue.newRuns' : 'games.homestead.queue.times')
            }}</span>
            <input
              :value="runTimes"
              type="text"
              inputmode="numeric"
              autocomplete="off"
              maxlength="4"
              :placeholder="$t('games.homestead.queue.timesHint')"
              @input="readRuns"
            />
          </label>
          <small v-if="editing">{{ $t('games.homestead.queue.retain') }}</small>
        </div>

        <div v-if="!picker && !compactOrder" class="work-timing">
          <span
            ><el-icon aria-hidden="true"><Timer /></el-icon>
            {{ timeText || cycleText }}
          </span>
          <button
            v-if="plan?.available && !editing && plan.atTail == null"
            type="button"
            :disabled="runTimesValue === Math.min(plan.available, 9999)"
            @click="runTimes = String(Math.min(plan.available, 9999))"
          >
            {{ $t('games.homestead.workCard.max') }}
          </button>
          <button
            v-else-if="plan?.atTail != null && plan.atTail > 0"
            type="button"
            :disabled="runTimesValue === Math.min(plan.atTail, 9999)"
            @click="runTimes = String(Math.min(plan.atTail, 9999))"
          >
            {{ $t(editing ? 'games.homestead.queue.fitBefore' : 'games.homestead.workCard.maxTail') }}
          </button>
          <button v-else-if="plan?.available && !appendOnly" type="button" @click="runTimes = String(Math.min(plan.available, 9999))">
            {{ $t('games.homestead.workCard.max') }}
          </button>
        </div>
        <div v-if="offline && !picker" class="work-timing is-warn">
          <span>{{ $t('games.homestead.growth.offlineNotice', { h: offline.hours }) }}</span>
          <button type="button" @click="runTimes = String(offline.count)">
            {{ $t('games.homestead.growth.offlineFill', { n: offline.count }) }}
          </button>
        </div>
        <p v-if="editing?.supply && runTimesValue > editing.supply.available" class="order-notice is-short">
          {{ $t('games.homestead.queue.beforeShort', { n: editing.supply.available }) }}
        </p>
        <p v-else-if="!compactOrder && row.state === 'BUILDING'" class="order-notice is-short">{{ row.tagText }}</p>
        <p
          v-else-if="
            !compactOrder && plan && !editing && !sequence && !reliesOnQueue && plan.available > 0 && plan.available < runTimesValue
          "
          class="order-notice is-short"
        >
          {{ $t('games.homestead.materialsPlan.partial', { n: plan.available }) }}
        </p>
        <div v-if="plan?.steps.length" class="work-shortage">
          <ApprenticePickup :steps="plan.steps" :busy="busy" />
          <details>
            <summary>
              <span>{{
                $t(reliesOnQueue ? 'games.homestead.workCard.pending' : 'games.homestead.workCard.batching', { n: plan.steps.length })
              }}</span>
              <small v-if="sequence && !sequence.fits">{{
                $t('games.homestead.workCard.nextSlot', { n: sequence.jobs.length, free: sequence.free })
              }}</small>
            </summary>
            <MaterialSteps compact hide-pickup :steps="plan.steps" :busy="busy" @inspect="inspectMaterial" @trace="traceStep" />
          </details>
        </div>
        <div class="work-extras">
          <WorkBonuses
            v-if="preview"
            sheet
            :preview="preview"
            :current-action="row.definition"
            :current-skill-kind="row.skillKind"
            :gather-bonus-name="row.gatherBonusName"
            :bonus-provider-names="bonusProviderNames"
            :buffs="buffs"
            :example="extraExample"
            :tool="preview.toolEquipped ? row.toolText : ''"
            :changed-outfit="!!loadoutIndex"
          />
          <button v-if="previewFailed" type="button" class="detail-toggle" @click="retry++">
            {{ $t('games.homestead.preparation.retry') }}
          </button>
          <button v-else type="button" class="detail-toggle" :aria-expanded="expanded" @click="expanded = !expanded">
            {{ $t('games.homestead.workCard.showDetails') }} {{ expanded ? '−' : '＋' }}
          </button>
        </div>
        <div v-if="expanded" class="work-math">
          <button v-if="row.toolText" class="tool-open" type="button" :data-hs-item="row.toolCode" @click="inspectMaterial(row.toolCode)">
            <GearIcon :code="row.toolCode" />{{ row.toolText }}
            <span v-if="!preview?.toolEquipped">{{
              $t('games.homestead.prepStatus.' + (row.toolStatus === 'unmade' ? 'unmade' : 'unworn'))
            }}</span>
            ↗
          </button>
          <span>
            {{ row.skillName }} {{ $t('games.homestead.workCard.level', { n: row.currentLevel }) }}
            <template v-if="timeText || picker"> · {{ cycleText }}</template>
          </span>
          <p v-if="preview" class="work-estimate">
            {{
              $t(rateLabel, {
                xp: fmtNumber(preview.xpPerHour),
                qty: fmtNumber(preview.outputPerHour),
                pct: (preview.saveBp || 0) / 100,
              })
            }}
          </p>
          <button v-else-if="previewFailed" type="button" class="work-retry" @click="retry++">
            {{ $t('games.homestead.preparation.retry') }}
          </button>
          <p v-else class="work-level" role="status">{{ $t('common.loading') }}</p>

          <p v-for="item in findDetails" :key="item.key">{{ item.name }} · {{ item.detail }}</p>
          <p v-if="extraExample">{{ extraExample }}</p>
          <p v-if="plan && runTimesValue">
            {{ $t('games.homestead.materialsPlan.chained') }}
            <template v-if="preview?.saveBp">{{ $t('games.homestead.materialsPlan.reserve') }}</template>
          </p>
          <p v-if="hasChances">
            {{ $t(row.rareRows.some((r) => r.progress) ? 'games.homestead.growth.perRoll' : 'games.homestead.materialsPlan.batchNote') }}
          </p>
        </div>
      </div>
      <template #footer>
        <button v-if="expired" type="button" class="hs-mini" @click="isOpen = false">{{ $t('common.close') }}</button>
        <div v-else-if="editing" class="action-buttons">
          <template v-if="dirty">
            <button type="button" class="work-queue" :disabled="busy" @click="reset">{{ $t('common.cancel') }}</button>
            <button type="button" class="hs-card-go" :disabled="busy" @click="perform('SAVE')">
              {{ $t(runTimesValue ? 'games.homestead.queue.save' : 'games.homestead.queue.toEndless') }}
            </button>
          </template>
          <template v-else>
            <button type="button" class="work-queue" :disabled="busy" @click="perform('REMOVE')">
              {{ $t(editing.current ? 'games.homestead.queue.stopHead' : 'games.homestead.queue.remove') }}
            </button>
            <button
              v-if="!editing.current"
              type="button"
              class="hs-card-go"
              :disabled="busy || row.state !== 'READY'"
              @click="perform('RUN')"
            >
              {{ $t('games.homestead.queue.runNow') }}
            </button>
            <button v-else-if="remaining !== 1" type="button" class="hs-card-go" :disabled="busy" @click="perform('LAST')">
              {{ $t('games.homestead.queue.finishOne') }}
            </button>
            <button v-else type="button" class="hs-card-go" @click="isOpen = false">{{ $t('common.close') }}</button>
          </template>
        </div>
        <button v-else-if="row?.state === 'LOCKED'" type="button" class="hs-card-go" disabled>
          {{ $t('games.homestead.workCard.levelNeed', { skill: row.skillName, n: row.level }) }}
        </button>
        <button v-else-if="sequence?.free" type="button" class="hs-card-go" :disabled="busy" @click="perform('PLAN')">
          {{
            sequence.fits
              ? $t('games.homestead.queue.sequence', { n: sequence.jobs.length })
              : $t('games.homestead.queue.prepOnly', { n: sequence.free })
          }}
        </button>
        <div v-else-if="row" class="action-buttons">
          <button
            v-if="!picker"
            type="button"
            :class="appendOnly || reliesOnQueue ? 'hs-card-go' : 'work-queue'"
            :disabled="busy || queueFull || !admission.allowed"
            @click="perform('QUEUE')"
          >
            {{ $t('games.homestead.queue.' + (queueFull ? 'full' : reliesOnQueue ? 'enqueueAfter' : 'add')) }}
          </button>
          <button
            v-if="!appendOnly && !reliesOnQueue"
            type="button"
            class="hs-card-go"
            :class="{ 'is-stop': row.current }"
            :disabled="busy || (!row.current && (row.state !== 'READY' || (compactOrder && plan && runTimesValue > plan.available)))"
            @click="perform(row.current ? 'STOP' : 'START')"
          >
            {{ row.current ? $t('games.homestead.stop') : $t('games.homestead.start') }}
          </button>
        </div>
      </template>
    </ActionDialog>
  </div>
</template>

<script setup>
import OrderDetails from './OrderDetails.vue'
import { computed, nextTick, ref, watch } from 'vue'
import { homesteadApi } from '@/api'
import { filterWorkSections, workSections } from '@/utils/games/homesteadWorkList'
import WorkBonuses from './WorkBonuses.vue'
import LoadoutSelect from './LoadoutSelect.vue'
import { useI18n } from 'vue-i18n'
import { Box, Timer } from '@element-plus/icons-vue'
import ItemTiles from './ItemTiles.vue'
import PlaceArt from './PlaceArt.vue'
import MaterialIcon from './MaterialIcon.vue'
import ApprenticePickup from './ApprenticePickup.vue'
import MaterialSteps from './MaterialSteps.vue'
import { batchEstimate, queueAdmission, supplySequence } from '@/utils/games/homesteadPlan'
import GearIcon from './GearIcon.vue'
import { itemArt } from './productionArt'
import ActionDialog from './ActionDialog.vue'
import WorkHeading from './WorkHeading.vue'
import ItemPicker from './ItemPicker.vue'
import { buildRegions, essencePercent } from './workRegions'
import { skillArt } from './skillArt'
import { useWorkDraft } from './useWorkDraft'
import { workDuration } from './workProgress'
import { discoveryEstimate, discoveryBatch, offlineBatch } from '@/utils/games/homesteadGrowth'
import { harvestExample } from '@/utils/games/homestead'
import { gatheringExtra } from '@/utils/games/homesteadMeals'
const { t, locale } = useI18n()
const fmtNumber = (n) => Number(n || 0).toLocaleString(locale.value)
const props = defineProps({
  embedded: Boolean,
  actionRows: Array,
  buffs: Array,
  bonusProviderNames: Object,
  initialWork: String,
  initialLoadout: Number,
  initialOrder: Object,
  queueRows: { type: Array, default: () => [] },
  changeQueueTimes: Function,
  moveQueueRow: Function,
  removeQueueRow: Function,
  planWork: Function,
  returnWork: String,
  etaText: Function,
  /** 任务页「前往」预填的执行次数(0 表示不预填) */
  initialRuns: { type: Number, default: 0 },
  /** 每次「前往」自增,保证同一项工作连点两次也能重新打开并按新次数预填 */
  initialSeq: { type: Number, default: 0 },
  snapshotTime: Number,
  loadouts: Array,
  busy: Boolean,
  startAction: Function,
  stopAction: Function,
  enqueueAction: Function,
  enqueuePlan: Function,
  queueSlots: Number,
  /** 队列明细显示在顶部「当前工作」卡里,这里只留加入队列按钮的满员状态 */
  queueFull: Boolean,
  /** 加工手艺按作用分类，采集沿用场景目录。 */
  stageSplit: Boolean,
  /** 采集技能:先挑地区,再摆这一带的单采工作,地区动作排在最后(每种材料独立判定并保底至少一件) */
  zoneSplit: Boolean,
  /** 拆解页:先选背包里有的稀有物,再展开该物品的拆解面板 */
  picker: Boolean,
})
const emit = defineEmits(['selection', 'inspect', 'prepared', 'trace', 'back'])
const isOpen = ref(false)
const chosen = ref('')
const expanded = ref(false)
const row = computed(() => props.actionRows.find((r) => r.code === chosen.value))
const {
  editing,
  expired,
  existing,
  appendOnly,
  remaining,
  runTimes,
  runTimesValue,
  dirty,
  loadoutIndex,
  edit,
  another,
  begin,
  snapshot,
  reset,
} = useWorkDraft(chosen, () => (props.picker ? [] : props.queueRows))
const compactOrder = computed(() => props.embedded && !editing.value && !!props.etaText)
const orderCount = computed({
  get: () => runTimesValue.value,
  set: (n) => {
    runTimes.value = n ? String(n) : ''
  },
})
const existingProgress = computed(() => ({ done: existing.value?.done, n: existing.value?.times }))
function readRuns(event) {
  runTimes.value = event.target.value
  event.target.value = runTimes.value
}
const pickerRows = computed(() => props.actionRows.filter((r) => r.current || r.inputs.some((need) => Number(need.have) > 0)))
const pickerGroups = computed(() => [
  {
    key: 'RECYCLE',
    name: t('games.homestead.workshop.recycle'),
    rows: pickerRows.value.map((r) => ({
      key: r.code,
      code: r.inputs[0]?.item,
      name: r.name,
      badge: '×' + (Number(r.inputs[0]?.have) || 0),
    })),
  },
])
const regions = computed(() => (props.zoneSplit ? buildRegions(props.actionRows) : []))
const pickedRegion = ref('')
const region = computed(
  () =>
    regions.value.find((group) => group.key === pickedRegion.value) ||
    regions.value.find((group) => group.zone.current || group.rows.some((r) => r.current)) ||
    regions.value.find((group) => !group.locked) ||
    regions.value[0],
)
function categoryName(stage) {
  if (['FIRST', 'SECOND'].includes(stage)) return t('games.homestead.workshop.stage.' + stage)
  const kind = stage.replace(/^BOOSTER_/, '')
  if (stage === 'BOOSTER_OTHER') return t('games.homestead.category.BOOSTER')
  if (['ZONE', 'SUPPLY', 'REPAIR', 'FOOD', 'DRINK'].includes(kind))
    return t(kind === 'ZONE' ? 'games.homestead.workshop.stage.ZONE' : 'games.homestead.category.' + kind)
  const name = t('games.homestead.buffKind.' + kind)
  return stage.startsWith('BOOSTER_') ? t('games.homestead.workCard.booster', { name }) : name
}
const workBody = ref(null)
const catalogGroups = computed(() => {
  const all = region.value ? [...region.value.rows, region.value.zone] : props.actionRows
  const rows = all.map((r) => ({
    ...r,
    outputItem: r.outputs?.[0]?.item,
    tier: r.product?.tier || r.zoneTier,
    badge: t('games.homestead.workCard.level', { n: r.level }),
    accent: r.zone,
    muted: r.state === 'LOCKED' || r.state === 'BUILDING',
  }))
  if (props.stageSplit && !region.value) return workSections(rows).map((group) => ({ ...group, label: categoryName(group.stage) }))
  return [{ stage: 'ALL', label: region.value?.name || t('games.homestead.tabWork'), rows }]
})
const pickedStage = ref('')
const knownOnly = ref(false)
const filterable = computed(() => catalogGroups.value.length >= 4)
const shownGroups = computed(() =>
  filterable.value ? filterWorkSections(catalogGroups.value, pickedStage.value, knownOnly.value) : catalogGroups.value,
)
watch(
  () => props.actionRows[0]?.skill,
  () => {
    pickedStage.value = ''
    knownOnly.value = false
  },
)
watch(isOpen, (value) => {
  if (!value && props.embedded) emit('selection', '')
})
watch(row, (value) => {
  if (!value) isOpen.value = false
})
function openWork(code, preset = null) {
  if (!props.actionRows.some((r) => r.code === code)) return
  expanded.value = false
  begin(code, preset?.runs, preset?.outfit, preset?.order)
  if (props.embedded) emit('selection', code)
  isOpen.value = true
}
async function perform(operation) {
  const code = row.value?.code
  if (!code || props.busy || expired.value) return
  const job = editing.value
  let result
  if (job) {
    if (operation === 'SAVE') result = await props.changeQueueTimes(job, runTimesValue.value)
    if (operation === 'LAST') result = await props.changeQueueTimes(job, 1)
    if (operation === 'REMOVE') result = await props.removeQueueRow(job)
    if (operation === 'RUN') result = await props.moveQueueRow(job, 0)
  } else if (operation === 'STOP') result = await props.stopAction()
  else if (operation === 'PLAN') {
    const order = sequence.value
    result = await props.enqueuePlan(order, loadoutIndex.value)
    // 分段备料后保留窗口、原批量和成品配装，等空位腾出可继续排剩下的工作。
    if (!order?.fits) return
  } else if (operation === 'QUEUE') result = await props.enqueueAction(code, runTimesValue.value, loadoutIndex.value)
  else result = await props.startAction(code, props.picker ? 0 : runTimesValue.value, loadoutIndex.value)
  if (result && chosen.value === code) isOpen.value = false
}
const preview = ref(null)
const rateLabel = computed(() => {
  const maxed = row.value?.maxed || preview.value?.maxed
  if (preview.value?.saveBp) return maxed ? 'games.homestead.growth.maxRate' : 'games.homestead.preparation.rates'
  return maxed ? 'games.homestead.growth.rate' : 'games.homestead.growth.ratesSimple'
})
const plan = computed(() =>
  isOpen.value && !props.picker && row.value?.inputs.length
    ? props.planWork?.(row.value.code, runTimesValue.value || 1, editing.value ? editing.value.supply?.before || null : undefined)
    : null,
)
const sequence = computed(() => {
  if (editing.value || !props.enqueuePlan || !props.queueSlots) return null
  return supplySequence(row.value, runTimesValue.value, plan.value, props.queueRows.length, props.queueSlots)
})
const admission = computed(() => queueAdmission(row.value?.state, runTimesValue.value, plan.value?.atTail))
const reliesOnQueue = computed(() => admission.value.check && plan.value.available < runTimesValue.value)
const hasChances = computed(() => row.value?.rareRows?.length || row.value?.essenceRows?.length)
const offline = computed(() => offlineBatch(preview.value, runTimesValue.value))
const estimate = computed(() => batchEstimate(row.value, runTimesValue.value, preview.value))
const cycleText = computed(() => {
  const ms = preview.value?.perMs ?? row.value?.perMs
  if (ms >= 60000) return t('games.homestead.village.cycle') + ' ' + workDuration(ms, t)
  return t('games.homestead.workCard.cycle', { n: preview.value ? +(ms / 1000).toFixed(2) : row.value?.per })
})
const timeText = computed(() => {
  if (!props.etaText || !estimate.value?.maxMs) return ''
  const progress = editing.value?.progressMs || 0
  return props.etaText(Math.max(0, estimate.value.estimatedMs - progress))
})
function origin() {
  const { code, skill, name } = row.value
  return { code, skill, name, runs: runTimesValue.value, loadout: loadoutIndex.value, order: snapshot() }
}
function inspectMaterial(item) {
  emit('inspect', item, origin())
}
function traceStep(step) {
  emit('trace', origin(), step)
}
const previewFailed = ref(false)
const retry = ref(0)
watch(
  [
    () => (isOpen.value || props.picker ? row.value?.code : null),
    loadoutIndex,
    () => props.snapshotTime,
    retry,
    () => props.buffs?.map((buff) => buff.item).join(','),
  ],
  async ([code, outfit], previous, onCleanup) => {
    let active = true
    onCleanup(() => {
      active = false
    })
    if (preview.value?.code !== code || previous?.[1] !== outfit) preview.value = null
    previewFailed.value = false
    if (!code) return
    try {
      const result = await homesteadApi.actionPreview(code, outfit)
      if (active) preview.value = result
    } catch {
      if (active) {
        preview.value = null
        previewFailed.value = true
      }
    }
  },
  { immediate: true },
)
// 数量文案:区间产出显示 ×5–10
const qtyText = (amount) => {
  const min = Number(amount?.qty) || 0
  const max = Number(amount?.qtyMax) || 0
  return max > min ? `×${min}–${max}` : `×${min}`
}
const singleGather = computed(() =>
  !runTimesValue.value && preview.value && !row.value?.inputs.length ? batchEstimate(row.value, 1, preview.value) : null,
)
const gainRows = computed(() => {
  const job = row.value
  if (!job) return []
  // 工作预览返回当前装备和该门技能实际生效的增益，避免沿用其他技能的精华加成。
  const previewBp = preview.value?.bonusRows
    ? Object.values(preview.value.bonusRows).reduce((sum, stats) => sum + (Number(stats.essenceBp) || 0), 0)
    : null
  const yields = job.zone
    ? job.poolRows.map((out) => ({
        key: 'pool:' + out.item,
        item: out.item,
        name: out.name,
        value: `${qtyText(out)} · ${out.percent}%`,
      }))
    : (estimate.value?.outputs.length
        ? estimate.value.outputs
        : singleGather.value?.outputs.length
          ? singleGather.value.outputs
          : job.outputs
      ).map((out) => ({
        key: 'out:' + out.item,
        item: out.item,
        name: out.name,
        value: job.gatherAll ? qtyText(out) + ' · ' + Math.round(1000 / Math.max(1, job.outputs.length)) / 10 + '%' : qtyText(out),
      }))
  const extra = gatheringExtra(preview.value)
  if (extra && extra.item === job.definition?.gatherBonus?.item) {
    yields.push({
      key: 'processed:' + extra.item,
      item: extra.item,
      name: t('games.homestead.meal.extra', { name: job.gatherBonusName }),
      value: qtyText(extra) + ' · ' + t('games.homestead.meal.chance', { p: extra.percent }),
      rare: true,
    })
  }
  return [
    ...yields,
    ...job.rareRows.map((rare) => {
      const points = preview.value?.discoveryPoints?.[rare.key]
      const progress = rare.progress ? discoveryEstimate(rare, points, preview.value?.efficiencyBp) : null
      const batch = progress && discoveryBatch(rare, points, preview.value?.efficiencyBp, runTimesValue.value)
      const gained = batch && (batch.low === batch.high ? batch.low : batch.low + '–' + batch.high)
      const range = progress && (progress.fastest === progress.slowest ? progress.fastest : progress.fastest + '–' + progress.slowest)
      return {
        key: 'rare:' + rare.item,
        item: rare.item,
        name: progress ? rare.name : rare.text,
        value: progress
          ? t('games.homestead.growth.perFind', { n: +progress.perUnit.toFixed(4) })
          : rare.progress
            ? t('games.homestead.workshopLabels.progress') + ' +' + rare.percent + '%'
            : rare.percent + '%',
        detail: progress
          ? [
              rare.available
                ? t('games.homestead.growth.ready', { n: rare.available })
                : t('games.homestead.growth.progress', { n: +progress.percent.toFixed(4) }),
              t('games.homestead.growth.nextDrop', { n: range }),
              batch ? t('games.homestead.growth.findsInBatch', { n: gained }) : '',
            ]
              .filter(Boolean)
              .join(' · ')
          : '',
        rare: true,
      }
    }),
    ...job.essenceRows.map((essence) => ({
      key: 'essence:' + essence.item,
      item: essence.item,
      name: essence.name,
      value: (previewBp == null || essence.ppm == null ? essence.percent : essencePercent(essence.ppm, previewBp)) + '%',
      rare: true,
    })),
  ]
})
const extraExample = computed(() => {
  const sample = harvestExample(row.value?.outputs?.[0] || row.value?.poolRows?.[0], preview.value?.yieldBp)
  if (!sample) return ''
  const key = !sample.guaranteed ? 'yieldChance' : sample.chance ? 'yieldBoth' : 'yieldWhole'
  return t('games.homestead.preparation.' + key, sample)
})
const findDetails = computed(() => gainRows.value.filter((r) => r.detail))
// 村口推荐与任务「前往」可能属于任意地区或加工阶段；关闭弹窗时应看到刚点的那一项。
watch(
  () => [props.initialWork, props.initialSeq],
  ([code]) => {
    const job = code ? props.actionRows.find((candidate) => candidate.code === code) : null
    if (!job) return
    const group = regions.value.find((group) => group.key === job.code || group.rows.some((candidate) => candidate.code === job.code))
    if (group) pickedRegion.value = group.key
    if (filterable.value && !shownGroups.value.some((section) => section.rows.some((candidate) => candidate.code === job.code))) {
      pickedStage.value = catalogGroups.value.find((section) => section.rows.some((candidate) => candidate.code === job.code))?.stage || ''
      knownOnly.value = false
    }
    const outfit = props.loadouts?.some((loadout) => loadout.index === props.initialLoadout) ? props.initialLoadout : null
    openWork(job.code, { runs: props.initialRuns, outfit, order: props.initialOrder })
    nextTick(() => workBody.value?.querySelector('.hs-tile.is-chosen')?.scrollIntoView({ block: 'nearest' }))
    emit('prepared')
  },
  { immediate: true },
)
</script>

<style scoped>
.work-sheet :deep(.order-sheet.order-details) {
  font-size: 14px;
  & section {
    margin: 10px 0;
    padding-top: 10px;
    border-color: var(--hs-edge);
  }
  & button {
    font-size: 14px;
  }
  & .estimate {
    margin-top: 12px;
    padding: 8px 10px;
  }
  & .hs-loadout-select {
    border-top: 1px solid var(--hs-edge);
    padding-top: 12px;
  }
}
.work-sheet :deep(.order-details .hs-loadout-select) {
  margin-block: 8px;
  font-size: 14px;
}
.work-sheet :deep(.order-details select) {
  min-width: 0;
  flex: 1;
}

.work-directory {
  display: grid;
  align-content: start;
  gap: 12px;
}
.work-layout {
  display: grid;
  align-content: start;
  gap: 12px;
  min-width: 0;
}
.work-runs input {
  max-width: 100%;
  min-width: 0;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  padding: 5px 8px;
  color: var(--color-text);
  background: var(--color-card);
  font: inherit;
}
.work-cards.hs-tiles {
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 164px), 1fr));
  gap: 8px;
}
/* 未解锁或缺料仍可点开查配方，保持名称和数量清晰。 */
.work-directory :deep(.work-cards .hs-tile.is-muted) {
  opacity: 0.8;
}
.work-cards :deep(.hs-tile) {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 9px;
  min-height: 55px;
  padding: 8px;
  text-align: start;
  background: var(--color-card);
  box-shadow: none;
}
.work-mark {
  --hs-material-size: 100%;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 8px;
  color: var(--gs-accent);
  background: color-mix(in srgb, var(--gs-accent) 10%, var(--color-card));
}
.work-mark .work-place-art {
  width: 100%;
  height: 100%;
}
.work-mark img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: contain;
}
html.ht-mode .work-mark {
  display: none;
}
.work-filters {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.work-filters select {
  max-width: 100%;
  min-height: 34px;
  padding: 4px 8px;
  color: var(--color-text);
  border: 1px solid var(--hs-line);
  border-radius: 8px;
  background: var(--color-card);
  font: inherit;
}
.work-filters label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-height: 34px;
  cursor: pointer;
}
.work-filters input {
  accent-color: var(--gs-accent);
}
.work-section {
  display: grid;
  min-width: 0;
  gap: 8px;
}
.work-section + .work-section {
  margin-top: 8px;
}
.work-heading {
  margin: 0;
  font-size: 14px;
  color: var(--color-text);
}
.work-copy {
  display: grid;
  align-content: center;
  gap: 2px;
  min-width: 0;
  overflow-wrap: anywhere;
}
.work-copy strong {
  font-size: 13px;
  font-weight: 650;
}
/* 工作单。先认成品，再看料和收获。需要做的选择始终并排。 */
.work-copy small {
  font-size: 12px;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.work-sheet {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
  font-size: 13px;
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
  line-height: 1.45;
}
.work-effects,
.work-order,
.work-row-title,
.work-timing,
.work-extras {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 12px;
}
.work-effects {
  padding: 8px 11px;
  background: var(--hs-tone);
  border-radius: 8px;
  color: var(--gs-accent);
  line-height: 1.55;
}
.work-effects strong {
  flex: 1;
  text-wrap: balance;
  overflow-wrap: anywhere;
  font-weight: 650;
}
.work-effects span {
  font-size: 12px;
}
.work-sheet button {
  font: inherit;
  cursor: pointer;
  min-width: 0;
}
.work-sheet button:disabled {
  cursor: default;
}
.work-sheet button:is(.detail-toggle, .tool-open, .back-recipe),
.work-timing button {
  padding: 0;
  background: none;
  color: var(--gs-accent);
  border: 0;
  font-size: 12.5px;
  line-height: 1.5;
  text-align: start;
}
.work-row-title {
  justify-content: flex-end;
  color: var(--color-text-secondary);
  font-size: 12px;
  gap: 4px 10px;
  margin-bottom: 7px;
}
.work-row-title h3 {
  margin: 0 auto 0 0;
  font-size: 14px;
  color: var(--color-text);
  font-weight: 680;
  line-height: 1.5;
}
.work-materials {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(88px, 100%), 1fr));
  gap: 7px;
}
.work-materials button {
  --hs-material-size: 26px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  gap: 2px;
  padding: 7px 4px;
  background: var(--color-bg-2);
  border: 1px solid transparent;
  color: inherit;
  border-radius: 10px;
  overflow-wrap: anywhere;
}
.work-materials button:only-child {
  flex-direction: row;
  gap: 10px;
  justify-content: start;
  padding: 7px 10px;
}
.work-materials button:only-child .stock {
  margin-inline-start: auto;
}
.work-amount {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  font-size: 15px;
  font-weight: 700;
}
.cost-name {
  font-weight: 570;
  overflow-wrap: anywhere;
}
.stock {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.stock small {
  display: block;
  font-size: 12px;
}
.work-sheet .is-short .stock,
.work-intro .is-short,
.work-sheet .order-notice.is-short {
  color: var(--color-danger);
}
.work-materials button.is-short {
  background: color-mix(in srgb, var(--color-danger) 6%, var(--color-card));
}
.work-yields {
  display: grid;
  gap: 4px;
}
.work-yields button {
  --hs-material-size: 27px;
  display: grid;
  grid-template-columns: 28px minmax(0, 1fr) auto;
  align-items: center;
  gap: 7px;
  padding: 4px 8px;
  color: var(--color-text);
  font-weight: 600;
  background: var(--hs-tone);
  border: 1px solid transparent;
  border-radius: 8px;
  text-align: start;
  overflow-wrap: anywhere;
}
.work-yields b {
  font-size: 16px;
  font-weight: 720;
  color: var(--gs-accent);
}
.work-yields .chance {
  --hs-material-size: 22px;
  background: none;
  color: var(--color-text-secondary);
  font-size: 12px;
  font-weight: 500;
  min-height: 31px;
  padding-block: 2px;
}
.chance b {
  color: var(--hs-rare-ink);
  font-size: 12px;
  font-weight: 600;
}
.work-materials button:hover,
.work-yields button:hover {
  border-color: var(--gs-accent);
}
.work-order {
  justify-content: space-between;
  font-size: 12px;
  color: var(--gs-accent);
}
.work-fields {
  display: grid;
  grid-template-columns: minmax(0, 1.2fr) minmax(0, 1fr);
  gap: 12px;
  align-items: end;
  padding-top: 12px;
  border-top: 1px solid var(--color-border);
}
.work-fields.is-existing {
  grid-template-columns: minmax(0, 0.9fr) minmax(0, 1fr);
  align-items: center;
}
.work-runs,
.work-fields :deep(.hs-loadout-select) {
  display: grid;
  align-content: end;
  grid-template-columns: minmax(0, 1fr);
  gap: 6px;
  min-width: 0;
  font-weight: 600;
}
.work-fields small {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.work-fields .work-runs input,
.work-fields :deep(.hs-loadout-select select) {
  box-sizing: border-box;
  width: 100%;
  min-width: 0;
  border: 1px solid var(--color-border);
  background: var(--color-card);
  border-radius: 8px;
  color: var(--color-text);
  height: 38px;
  padding: 0 10px;
  font-size: 14px;
  font-weight: 500;
  text-overflow: ellipsis;
}
.work-fields .work-runs input:focus,
.work-fields :deep(.hs-loadout-select select:focus) {
  border-color: var(--gs-accent);
}
.work-timing {
  margin-block-start: -8px;
  justify-content: space-between;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.work-timing span,
.tool-open {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.work-timing button {
  min-height: 24px;
}
.work-timing button:disabled {
  color: var(--color-text-secondary);
}
.work-timing.is-warn {
  margin-block-start: -4px;
}
.order-notice {
  margin: 0;
  font-size: 12px;
}
.work-shortage {
  display: grid;
  gap: 6px;
  min-width: 0;
}
.work-shortage summary {
  font-weight: 600;
  color: var(--gs-accent);
  cursor: pointer;
  line-height: 2.1;
}
.work-shortage summary small {
  font-size: 12px;
  color: var(--color-text-secondary);
  margin-inline-start: 8px;
  font-weight: 400;
}
.work-extras {
  justify-content: flex-end;
  align-items: center;
  gap: 6px;
  margin-block-start: -5px;
}
.work-extras .detail-toggle {
  flex: none;
  min-height: 32px;
}
.work-math {
  padding: 10px 12px;
  display: grid;
  gap: 6px;
  background: var(--color-bg-2);
  border-radius: 9px;
  font-size: 12px;
  color: var(--color-text-secondary);
  line-height: 1.55;
}
.work-math p {
  margin: 0;
}
.tool-open {
  --hs-gear-size: 22px;
  flex-wrap: wrap;
}
.work-estimate {
  font-weight: 650;
  color: var(--color-text);
}
.action-buttons {
  display: flex;
  width: 100%;
  gap: 10px;
}
.action-buttons > button {
  flex: 1;
  min-height: 42px;
  margin: 0;
  height: auto;
  white-space: normal;
}
.work-queue {
  border: 1px solid var(--color-border);
  border-radius: 10px;
  color: var(--color-text);
  font: inherit;
  font-weight: 600;
  background: var(--color-card);
  cursor: pointer;
}
.work-queue:hover:enabled {
  border-color: var(--gs-accent);
  color: var(--gs-accent);
}
.work-queue:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
@media (max-width: 680px) {
  .work-cards.hs-tiles {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .work-layout.hs-place-dir .work-cards.hs-tiles {
    grid-template-columns: minmax(0, 1fr);
  }
  .work-sheet {
    gap: 12px;
  }
  .work-fields {
    gap: 8px;
  }
  .work-materials {
    gap: 5px;
  }
  .work-materials button {
    --hs-material-size: 24px;
  }
  .work-amount {
    font-size: 14px;
  }
}
@media (max-height: 520px) {
  .work-sheet {
    gap: 10px;
  }
  .work-effects {
    padding-block: 5px;
  }
  .work-timing {
    margin-block-start: -4px;
  }
}
</style>
