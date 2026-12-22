<template>
  <PageHead
    :art="yardPageArt.APPRENTICE"
    :title="t('games.homestead.tabApprentice')"
    :desc="t('games.homestead.pageDesc.APPRENTICE', { h: apprentice.capHours, p: apprentice.keepBp / 100 })"
  >
    <button type="button" class="hs-mini" :class="{ 'is-main': !apprentice.unlocked }" @click="$emit('academy')">
      <ReferenceIcon code="ACADEMY" :size="22" /> {{ t('games.homestead.apprentice.openAcademy') }} ↗
    </button>
    <button
      v-if="apprentice.unlocked && hiredCount"
      type="button"
      class="hs-mini is-main"
      :disabled="busy || !readyCount"
      @click="$emit('collect')"
    >
      <span class="academy-art" aria-hidden="true" :style="artwork.collect"></span
      >{{ t('games.homestead.apprentice.all', { n: readyCount, total: hiredCount }) }}
    </button>
  </PageHead>

  <p v-if="!apprentice.unlocked" class="hs-tool-desc hs-pane-hint">{{ t('games.homestead.apprentice.needAcademy') }}</p>
  <template v-else>
    <div class="trainee-summary">
      <span class="trainee-chip">
        {{
          t('games.homestead.apprentice.academySummary', {
            level: apprentice.academyLevel,
            used: apprentice.slotsUsed,
            slots: apprentice.slots,
          })
        }}
      </span>
      <span v-if="!apprentice.categoryOpen?.PROCESS" class="trainee-chip">{{ t('games.homestead.apprentice.processLocked') }}</span>
      <span v-if="!apprentice.categoryOpen?.SERVICE" class="trainee-chip">{{ t('games.homestead.apprentice.serviceLocked') }}</span>
      <span v-if="slotsFull" class="trainee-chip hs-short">{{ t('games.homestead.apprentice.slotFull') }}</span>
    </div>

    <div class="hs-yard-grid">
      <article v-for="row in rows" :key="row.skill" class="hs-tool trainee" :class="{ 'can-collect': row.hired && row.plan.ready }">
        <div class="hs-tool-head">
          <span class="hs-tool-name"><ReferenceIcon :code="row.skill" :size="22" />{{ skillName(row.skill) }}</span>
          <b class="hs-tool-tier">{{ t('games.homestead.apprentice.' + row.status) }}</b>
        </div>
        <p class="trainee-meta">
          <span class="academy-art portrait" aria-hidden="true" :style="artwork[row.category || row.kind || 'GATHER']"></span>
          {{ t('games.homestead.apprentice.categories.' + (row.category || row.kind || 'GATHER')) }}
          <template v-if="row.requiredAcademy > apprentice.academyLevel">
            · {{ t('games.homestead.apprentice.lockedNeed', { n: row.requiredAcademy }) }}</template
          >
        </p>

        <template v-if="!row.hired && !row.eligible">
          <p class="hs-tool-desc">{{ t('games.homestead.apprentice.lockedNeed', { n: row.requiredAcademy || 1 }) }}</p>
        </template>

        <template v-else>
          <template v-if="row.hired">
            <div class="trainee-effects">
              <span v-for="line in effectsOf(row.effects)" :key="line" class="trainee-chip">{{ line }}</span>
            </div>

            <label v-if="row.options.length" class="hs-recipe-line trainee-target">
              <span>{{ t('games.homestead.apprentice.workTarget') }}</span>
              <select :value="row.selectedAction" :disabled="busy" @change="selectWork(row, $event)">
                <option
                  v-if="row.selectedAction && !row.options.some((opt) => opt.action === row.selectedAction)"
                  :value="row.selectedAction"
                >
                  {{ row.selectedLabel || row.selectedAction }}
                </option>
                <option v-for="opt in row.options" :key="opt.action" :value="opt.action" :disabled="!opt.unlock">
                  {{ optionLabel(opt) }}
                </option>
              </select>
            </label>
            <p v-else class="hs-tool-desc">{{ t('games.homestead.apprentice.noOptions') }}</p>

            <div v-if="row.selectedOption?.kind === 'ENHANCE' && row.enhance" class="trainee-enhance">
              <label>
                <span>{{ t('games.homestead.apprentice.enhance.target') }}</span>
                <input
                  v-model.number="row.enhance.targetLevel"
                  type="number"
                  min="1"
                  :max="row.selectedOption.maxEnhance || 20"
                  :disabled="busy"
                />
              </label>
              <label>
                <input v-model="row.enhance.charm" type="checkbox" :disabled="busy || (!charmQty && !row.enhance.charm)" />
                {{ t('games.homestead.apprentice.enhance.charm') }} ·
                {{ t('games.homestead.apprentice.enhance.charmLeft', { n: charmQty }) }}
              </label>
              <label>
                <span>{{ t('games.homestead.apprentice.enhance.minProtect') }}</span>
                <input
                  v-model.number="row.enhance.minProtectLevel"
                  type="number"
                  min="0"
                  :max="Math.max(0, (Number(row.enhance.targetLevel) || 1) - 1)"
                  :disabled="busy"
                />
              </label>
              <div class="trainee-protect">
                <span>{{ t('games.homestead.apprentice.enhance.protect') }}</span>
                <select
                  v-for="(slot, index) in row.enhance.protect"
                  :key="index"
                  v-model="row.enhance.protect[index]"
                  :disabled="busy || !protectionOptions.length"
                >
                  <option value="">{{ t('games.homestead.apprentice.enhance.protectEmpty') }}</option>
                  <option v-for="opt in protectionOptions" :key="opt.code" :value="opt.code">{{ opt.name }} ×{{ opt.qty }}</option>
                </select>
              </div>
              <button type="button" class="hs-mini is-main" :disabled="busy || !row.action" @click="applyEnhance(row)">
                {{ t('games.homestead.apprentice.enhance.apply') }}
              </button>
            </div>

            <label v-if="apprentice.pipelineOpen && row.pipelines.length" class="hs-recipe-line trainee-target">
              <span>{{ t('games.homestead.apprentice.pipeline.bindLabel') }}</span>
              <select :value="row.pipelineId || ''" :disabled="busy" @change="bindPipeline(row, $event)">
                <option value="">{{ t('games.homestead.apprentice.pipeline.direct') }}</option>
                <option v-for="pipeline in row.pipelines" :key="pipeline.id" :value="pipeline.id">
                  {{ pipeline.name || t('games.homestead.apprentice.pipeline.defaultName') }}
                </option>
              </select>
            </label>

            <div class="trainee-rate">
              <span v-if="row.selectedLabel">{{ row.selectedLabel }}</span>
              <button
                v-for="output in row.plan.outputs"
                :key="output.item"
                type="button"
                class="hs-mini"
                :data-hs-item="output.item"
                @click="$emit('inspect', output.item)"
              >
                <ReferenceIcon :code="output.item" :size="18" />{{ itemName(output.item) }} ×{{ output.qty }} ↗
              </button>
              <span v-if="row.plan.cycleMs">{{ t('games.homestead.apprentice.rate', { s: row.plan.cycleMs / 1000 }) }}</span>
              <span v-if="row.plan.outputs.length === 1">
                {{ t('games.homestead.apprentice.hourly', { n: row.plan.outputs[0].hourly.toLocaleString(locale) }) }}
              </span>
            </div>

            <div v-if="row.quotaMs" class="trainee-quota">
              <progress :value="row.usedMs || 0" :max="row.quotaMs" :aria-label="skillName(row.skill)" />
              <span>{{
                t('games.homestead.apprentice.quota', { used: durationText(row.usedMs || 0), total: durationText(row.quotaMs) })
              }}</span>
              <span v-if="row.cooldownLeftMs > 0" class="hs-short">
                {{ t('games.homestead.apprentice.cooldown', { time: durationText(row.cooldownLeftMs) }) }}
              </span>
              <span v-else-if="row.remainingMs != null">
                {{ t('games.homestead.apprentice.quotaLeft', { time: durationText(row.remainingMs) }) }}
              </span>
            </div>

            <div v-if="row.plan.cycleMs && row.plan.nextMs && !(row.cooldownLeftMs > 0) && row.remainingMs !== 0" class="trainee-time">
              <progress :value="row.plan.cycleMs - row.plan.nextMs" :max="row.plan.cycleMs" :aria-label="skillName(row.skill)" />
              <span>{{ t('games.homestead.apprentice.next', { time: durationText(row.plan.nextMs) }) }}</span>
            </div>

            <p v-if="row.stopReason" class="trainee-stop hs-short">
              {{ t('games.homestead.apprentice.stopTitle') }} · {{ stopText(row.stopReason) }}
            </p>

            <p v-if="row.plan.ready" class="trainee-stock">
              {{ t('games.homestead.apprentice.' + (row.plan.unconfirmed ? 'estimated' : 'stored')) }} ·
              <template v-for="(one, index) in row.plan.stock" :key="one.item">
                <template v-if="index">{{ t('games.homestead.listSep') }}</template
                ><ReferenceIcon :code="one.item" :size="17" :data-hs-item="one.item" />{{ itemName(one.item) }} ×{{ one.qty }}
              </template>
              <span v-if="row.plan.random && row.plan.runs">{{ t('games.homestead.apprentice.random', { n: row.plan.runs }) }}</span>
            </p>

            <div v-if="row.tracks.length" class="trainee-tracks">
              <b>{{ t('games.homestead.apprentice.tracks.title') }}</b>
              <div v-for="track in row.tracks" :key="track.key" class="trainee-track">
                <span
                  ><span class="academy-art" aria-hidden="true" :style="artwork[track.key]"></span
                  >{{ t('games.homestead.apprentice.tracks.' + track.key) }} · {{ trackValue(track.key, row.effects) }}</span
                >
                <span>{{ t('games.homestead.apprentice.tracks.rank', { rank: track.rank, max: track.maxRank }) }}</span>
                <button
                  v-if="!track.maxed"
                  type="button"
                  class="hs-mini"
                  :disabled="busy || !track.affordable"
                  @click="$emit('upgrade', row, track.key)"
                >
                  {{ t('games.homestead.apprentice.tracks.upgrade') }} · <ReferenceIcon code="COIN" :size="16" />
                  {{ t('games.homestead.apprentice.tracks.cost', { coins: track.cost.toLocaleString(locale) }) }}
                </button>
                <span v-else>{{ t('games.homestead.apprentice.tracks.maxed') }}</span>
              </div>
            </div>

            <div class="hs-tool-foot">
              <button type="button" class="hs-mini is-main" :disabled="busy || !row.plan.ready" @click="$emit('collect', row)">
                <span class="academy-art" aria-hidden="true" :style="artwork.collect"></span>{{ t('games.homestead.apprentice.collect') }}
              </button>
              <button type="button" class="hs-mini" :disabled="busy" @click="$emit('dismiss', row)">
                {{ t('games.homestead.apprentice.dismiss') }}
              </button>
            </div>
          </template>

          <template v-else>
            <label v-if="row.options.length" class="hs-recipe-line trainee-target">
              <span>{{ t('games.homestead.apprentice.chooseAction') }}</span>
              <select :value="row.selectedAction" :disabled="busy" @change="changeHireAction(row, $event)">
                <option value="">{{ t('games.homestead.apprentice.noAction') }}</option>
                <option v-for="opt in row.options" :key="opt.action" :value="opt.action" :disabled="!opt.unlock">
                  {{ optionLabel(opt) }}
                </option>
              </select>
            </label>

            <div class="trainee-rate">
              <span v-if="row.selectedLabel">{{ row.selectedLabel }}</span>
              <button
                v-for="output in row.plan.outputs"
                :key="output.item"
                type="button"
                class="hs-mini"
                :data-hs-item="output.item"
                @click="$emit('inspect', output.item)"
              >
                <ReferenceIcon :code="output.item" :size="18" />{{ itemName(output.item) }} ×{{ output.qty }} ↗
              </button>
            </div>

            <label class="hs-recipe-line trainee-target">
              <span>{{ t('games.homestead.apprentice.tier') }}</span>
              <select :value="row.selectedTier" :disabled="busy" @change="changeTier(row, $event)">
                <option v-for="tier in row.hireTiers" :key="tier.tier" :value="tier.tier">
                  {{ t('games.homestead.apprentice.tierOption', { tier: tier.tier, coins: tier.coins, free: tier.freeRanks }) }}
                </option>
              </select>
            </label>

            <div class="hs-tool-foot">
              <span class="hs-tool-cost hs-token" data-hs-item="COIN" :class="{ 'hs-short': coins < row.hireTier.coins }">
                {{ t('games.homestead.apprentice.hireCost', { coins: row.hireTier.coins }) }}
              </span>
              <button
                type="button"
                class="hs-mini is-main"
                :disabled="busy || !row.eligible || slotsFull || coins < row.hireTier.coins"
                @click="doHire(row)"
              >
                {{ t('games.homestead.apprentice.hire') }}
              </button>
            </div>
          </template>
        </template>
      </article>
    </div>

    <section v-if="apprentice.pipelineOpen" class="trainee-pipelines">
      <div class="trainee-pipeline-head">
        <h3>
          <span class="academy-art" aria-hidden="true" :style="artwork.pipeline"></span>{{ t('games.homestead.apprentice.pipeline.title') }}
        </h3>
        <span>{{ t('games.homestead.apprentice.pipeline.summary', { used: pipelines.length, max: apprentice.pipelineSlots }) }}</span>
        <button
          type="button"
          class="hs-mini"
          :disabled="busy || !apprentice.pipelineExpandCost || coins < apprentice.pipelineExpandCost"
          @click="$emit('expand-pipeline')"
        >
          {{
            apprentice.pipelineExpandCost
              ? t('games.homestead.apprentice.pipeline.expand', { coins: apprentice.pipelineExpandCost })
              : t('games.homestead.apprentice.pipeline.expandMax')
          }}
        </button>
        <button
          type="button"
          class="hs-mini is-main"
          :disabled="busy || pipelines.length >= apprentice.pipelineSlots"
          @click="startNewPipeline"
        >
          {{ t('games.homestead.apprentice.pipeline.add') }}
        </button>
      </div>
      <p v-if="!pipelines.length" class="hs-tool-desc">{{ t('games.homestead.apprentice.pipeline.empty') }}</p>
      <div v-for="pipeline in pipelines" :key="pipeline.id" class="trainee-pipeline-row">
        <b>{{ pipeline.name || t('games.homestead.apprentice.pipeline.defaultName') }}</b>
        <ol>
          <li v-for="(step, index) in pipeline.steps || []" :key="index">{{ pipelineStepText(step) }}</li>
        </ol>
        <div class="hs-tool-foot">
          <button type="button" class="hs-mini" :disabled="busy" @click="startEditPipeline(pipeline)">
            {{ t('games.homestead.apprentice.pipeline.edit') }}
          </button>
          <button type="button" class="hs-mini" :disabled="busy" @click="deletePipeline(pipeline)">
            {{ t('games.homestead.apprentice.pipeline.delete') }}
          </button>
        </div>
      </div>

      <div v-if="editing" class="trainee-pipeline-form">
        <label>
          <span>{{ t('games.homestead.apprentice.pipeline.name') }}</span>
          <input
            v-model="editing.name"
            maxlength="40"
            :placeholder="t('games.homestead.apprentice.pipeline.defaultName')"
            :disabled="busy"
          />
        </label>
        <div v-for="(step, index) in editing.steps" :key="index" class="trainee-pipeline-step">
          <span>{{ t('games.homestead.apprentice.pipeline.step', { n: index + 1 }) }}</span>
          <select :value="step.skill" :disabled="busy || !skillChoices.length" @change="changePipelineSkill(index, $event)">
            <option value="">{{ t('games.homestead.apprentice.pipeline.pickSkill') }}</option>
            <option v-for="skill in skillChoices" :key="skill.skill" :value="skill.skill">{{ skillName(skill.skill) }}</option>
          </select>
          <select v-model="step.action" :disabled="busy || !step.skill" @change="changePipelineAction(index, $event)">
            <option value="">{{ t('games.homestead.apprentice.pipeline.pickAction') }}</option>
            <option v-for="opt in stepOptions(step.skill)" :key="opt.action" :value="opt.action" :disabled="!opt.unlock">
              {{ optionLabel(opt) }}
            </option>
          </select>
          <template v-if="stepOption(step)?.kind === 'ENHANCE'">
            <label>
              <span>{{ t('games.homestead.apprentice.enhance.target') }}</span>
              <input
                v-model.number="step.config.targetLevel"
                type="number"
                min="1"
                :max="stepOption(step).maxEnhance || 20"
                :disabled="busy"
              />
            </label>
            <label>
              <input v-model="step.config.charm" type="checkbox" :disabled="busy" />
              {{ t('games.homestead.apprentice.enhance.charm') }}
            </label>
          </template>
          <button type="button" class="hs-mini" :disabled="busy" @click="removeStep(index)">
            {{ t('games.homestead.apprentice.pipeline.removeStep') }}
          </button>
        </div>
        <div class="hs-tool-foot">
          <button type="button" class="hs-mini" :disabled="busy || editing.steps.length >= 12" @click="addStep">
            {{ t('games.homestead.apprentice.pipeline.addStep') }}
          </button>
          <button type="button" class="hs-mini is-main" :disabled="busy" @click="savePipelineForm">
            {{ editing.id ? t('games.homestead.apprentice.pipeline.update') : t('games.homestead.apprentice.pipeline.save') }}
          </button>
          <button type="button" class="hs-mini" :disabled="busy" @click="editing = null">
            {{ t('games.homestead.apprentice.pipeline.cancel') }}
          </button>
        </div>
        <p v-if="pipelineError" class="hs-short">{{ pipelineError }}</p>
      </div>
    </section>
    <p v-else class="hs-pane-hint">{{ t('games.homestead.apprentice.pipeline.locked') }}</p>
  </template>
</template>

<script setup>
import { sprite } from './yardLandmark'
import PageHead from './PageHead.vue'
import ReferenceIcon from './ReferenceIcon.vue'
import { yardPageArt } from './yardPageArt'
import { computed, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { apprenticeProjection } from '@/utils/games/homesteadApprentice'

const artwork = Object.fromEntries(
  ['GATHER', 'PROCESS', 'SERVICE', 'DURATION', 'COOLDOWN', 'QUANTITY', 'SPEED', 'EFFICIENCY', 'INSIGHT', 'pipeline', 'collect'].map(
    (key, i) => [key, sprite('ACADEMY', i + 5, 4, 4)],
  ),
)
const emit = defineEmits([
  'academy',
  'hire',
  'collect',
  'dismiss',
  'assign',
  'inspect',
  'upgrade',
  'pipeline-assign',
  'save-pipeline',
  'delete-pipeline',
  'expand-pipeline',
])
const props = defineProps({
  apprentice: { type: Object, required: true },
  busy: Boolean,
  coins: Number,
  nowMs: Number,
  durationText: Function,
  jobs: { type: Array, default: () => [] },
  skills: { type: Array, default: () => [] },
  actions: { type: Object, required: true },
  skillName: { type: Function, required: true },
  itemName: { type: Function, required: true },
  protectionOptions: { type: Array, default: () => [] },
  protectionRules: Object,
  charmQty: { type: Number, default: 0 },
})

const { t, te, locale } = useI18n()
const tierDraft = reactive({})
const actionDraft = reactive({})
const enhanceDrafts = reactive({})
const editing = ref(null)
const pipelineError = ref('')

const pipelines = computed(() => props.apprentice.pipelines || [])
const skillChoices = computed(() => (props.apprentice.rows || []).filter((row) => (row.options || []).length > 0))
const hiredCount = computed(() => (props.apprentice.rows || []).filter((row) => row.hired).length)
const slotsFull = computed(() => Number(props.apprentice.slotsUsed) >= Number(props.apprentice.slots))

function optionName(opt) {
  if (!opt) return ''
  return locale.value.toLowerCase().startsWith('zh') ? opt.name : opt.nameEn || opt.name
}

function optionLabel(opt) {
  if (!opt) return ''
  const name = optionName(opt)
  const kind = opt.kind ? t('games.homestead.apprentice.kinds.' + opt.kind) : ''
  if (opt.kind === 'SELL') {
    return `${kind} · ${name} ×1 · +${t('games.homestead.apprentice.hireCost', { coins: opt.price })}`
  }
  if (opt.kind === 'CONVERT') {
    return `${kind} · ${props.itemName(opt.source)} ×${opt.sourceQty} → ${name} ×${opt.targetQty} · ${t('games.homestead.apprentice.hireCost', { coins: opt.coins })}`
  }
  if (opt.kind === 'ENHANCE') {
    return `${kind} · ${name} +${opt.enhance}`
  }
  return `${kind ? kind + ' · ' : ''}T${opt.tier || 1} · ${name}`
}

function defaultEnhanceDraft(row, opt) {
  const spec = row?.workSpec
  const maxLevel = Number(opt?.maxEnhance) || 20
  const protectItems = (spec?.protect || []).map((one) => one.item).filter(Boolean)
  return {
    targetLevel: Number(spec?.targetLevel) || maxLevel,
    charm: !!spec?.charm,
    minProtectLevel: Number(spec?.minProtectLevel) || 0,
    protect: [protectItems[0] || '', protectItems[1] || '', protectItems[2] || ''],
  }
}

function configFrom(skill, fallback) {
  const draft = enhanceDrafts[skill] || fallback || {}
  const counts = new Map()
  for (const item of draft.protect || []) {
    if (item) counts.set(item, (counts.get(item) || 0) + 1)
  }
  return {
    targetLevel: Math.max(1, Number(draft.targetLevel) || 1),
    charm: !!draft.charm,
    minProtectLevel: Math.max(0, Number(draft.minProtectLevel) || 0),
    protect: [...counts].map(([item, qty]) => ({ item, qty })),
  }
}

function effectsOf(effects) {
  if (!effects) return []
  return [
    t('games.homestead.apprentice.effectDuration', { h: effects.durationHours }),
    t('games.homestead.apprentice.effectCooldown', { h: effects.cooldownHours }),
    t('games.homestead.apprentice.effectQuantity', { p: effects.quantityBp / 100 }),
    t('games.homestead.apprentice.effectSpeed', { p: effects.speedBp / 100 }),
    t('games.homestead.apprentice.effectEfficiency', { p: effects.efficiencyBp / 100 }),
    t('games.homestead.apprentice.effectInsight', { p: effects.insightBp / 100 }),
  ]
}

function trackValue(key, effects) {
  if (!effects) return '—'
  switch (key) {
    case 'DURATION':
      return `${effects.durationHours}h`
    case 'COOLDOWN':
      return `${effects.cooldownHours}h`
    case 'QUANTITY':
      return `${effects.quantityBp / 100}%`
    case 'SPEED':
      return `${effects.speedBp / 100}%`
    case 'EFFICIENCY':
      return `+${effects.efficiencyBp / 100}%`
    case 'INSIGHT':
      return `+${effects.insightBp / 100}%`
    default:
      return '—'
  }
}

function stopText(reason) {
  const key = 'games.homestead.apprentice.stop.' + reason
  return te(key) ? t(key) : reason
}

const rows = computed(() =>
  (props.apprentice.rows || [])
    .map((row) => {
      const options = row.options || []
      const selectedAction = row.hired ? row.action || '' : (actionDraft[row.skill] ?? row.action ?? '')
      const selectedOption = options.find((opt) => opt.action === selectedAction) || null
      const contentAction = selectedAction ? props.actions?.[selectedAction] : null
      const projectionAction = selectedAction
        ? {
            ...(contentAction || {}),
            code: selectedAction,
            perMs: selectedOption?.perMs ?? row.perMs,
            kind: selectedOption?.kind || row.workKind,
            target: selectedOption?.target,
            targetQty: selectedOption?.targetQty,
            randomPool: selectedOption?.randomPool ?? row.randomPool,
          }
        : null
      const plan = apprenticeProjection(row, projectionAction, props.apprentice.keepBp, props.nowMs)
      const tier = Number(tierDraft[row.skill] ?? 1)
      const hireTiers = props.apprentice.hireTiers?.length
        ? props.apprentice.hireTiers
        : [{ tier: 1, coins: props.apprentice.hireCoins || 0, freeRanks: 0 }]
      const hireTier = hireTiers.find((one) => Number(one.tier) === tier) || hireTiers[0]
      const tracks = (props.apprentice.upgradeTracks || []).map((track) => {
        const rank = Number(row.upgrades?.[track.key]) || 0
        const maxRank = Number(track.maxRank) || 0
        const cost = rank < maxRank ? Number(track.costs?.[rank]) || 0 : null
        return { ...track, rank, cost, maxed: rank >= maxRank, affordable: cost != null && props.coins >= cost }
      })
      const rowPipelines = (props.apprentice.pipelines || []).filter((pipeline) =>
        (pipeline.steps || []).some((step) => step.skill === row.skill),
      )
      const enhance =
        selectedOption?.kind === 'ENHANCE' && row.hired ? enhanceDrafts[row.skill] || defaultEnhanceDraft(row, selectedOption) : null
      return {
        ...row,
        options,
        selectedAction,
        selectedOption,
        plan,
        selectedTier: Number(hireTier.tier) || 1,
        hireTiers,
        hireTier,
        tracks,
        pipelines: rowPipelines,
        enhance,
        selectedLabel: optionLabel(selectedOption),
        status: row.hired ? 'hired' : row.eligible ? 'hireable' : 'locked',
      }
    })
    .sort((a, b) => ({ hired: 0, hireable: 1, locked: 2 })[a.status] - { hired: 0, hireable: 1, locked: 2 }[b.status]),
)

const readyCount = computed(() => rows.value.filter((row) => row.hired && row.plan.ready).length)

watch(
  () => props.apprentice.rows,
  (list) => {
    for (const row of list || []) {
      if (!row.hired) {
        delete enhanceDrafts[row.skill]
        continue
      }
      const opt = (row.options || []).find((one) => one.action === row.action)
      if ((opt?.kind === 'ENHANCE' || row.workKind === 'ENHANCE') && !enhanceDrafts[row.skill]) {
        enhanceDrafts[row.skill] = defaultEnhanceDraft(row, opt)
      }
    }
  },
  { immediate: true },
)

function selectWork(row, event) {
  const next = event.target.value
  if (!row.hired) {
    actionDraft[row.skill] = next
    return
  }
  event.target.value = row.action || ''
  if (!next || next === row.action) return
  const opt = row.options.find((one) => one.action === next)
  if (opt?.kind === 'ENHANCE') {
    enhanceDrafts[row.skill] = defaultEnhanceDraft(null, opt)
    emit('assign', row.skill, next, configFrom(row.skill))
  } else {
    emit('assign', row.skill, next, {})
  }
}

function applyEnhance(row) {
  if (!row.action) return
  emit('assign', row.skill, row.action, configFrom(row.skill, row.enhance))
}

function changeHireAction(row, event) {
  actionDraft[row.skill] = event.target.value
}

function changeTier(row, event) {
  tierDraft[row.skill] = Number(event.target.value) || 1
}

function doHire(row) {
  emit('hire', row, row.selectedAction || undefined, row.selectedTier)
}

function bindPipeline(row, event) {
  const value = event.target.value
  event.target.value = row.pipelineId || ''
  if (value) {
    emit('pipeline-assign', row, Number(value))
    return
  }
  if (row.action) {
    emit('assign', row.skill, row.action, row.selectedOption?.kind === 'ENHANCE' ? configFrom(row.skill, row.enhance) : {})
  }
}

function stepOptions(skill) {
  return (props.apprentice.rows || []).find((row) => row.skill === skill)?.options || []
}

function stepOption(step) {
  return step ? stepOptions(step.skill).find((opt) => opt.action === step.action) || null : null
}

function normalizeStep(step) {
  const config = { ...(step?.config || {}) }
  const opt = stepOption(step)
  if (opt?.kind === 'ENHANCE' && config.targetLevel == null) config.targetLevel = opt.maxEnhance || 20
  return { skill: step?.skill || '', action: step?.action || '', config }
}

function defaultStep() {
  const first = skillChoices.value[0]
  const opt = (first?.options || []).find((one) => one.unlock) || first?.options?.[0]
  return normalizeStep({ skill: first?.skill || '', action: opt?.action || '', config: {} })
}

function startNewPipeline() {
  pipelineError.value = ''
  editing.value = { id: null, name: '', steps: [defaultStep()] }
}

function startEditPipeline(pipeline) {
  pipelineError.value = ''
  editing.value = {
    id: pipeline.id,
    name: pipeline.name || '',
    steps: (pipeline.steps || []).map(normalizeStep),
  }
}

function changePipelineSkill(index, event) {
  const step = editing.value?.steps?.[index]
  if (!step) return
  step.skill = event.target.value
  const opts = stepOptions(step.skill)
  const opt = opts.find((one) => one.unlock) || opts[0]
  step.action = opt?.action || ''
  step.config = opt?.kind === 'ENHANCE' ? { targetLevel: opt.maxEnhance || 20 } : {}
}

function changePipelineAction(index, event) {
  const step = editing.value?.steps?.[index]
  if (!step) return
  step.action = event.target.value
  const opt = stepOption(step)
  if (opt?.kind === 'ENHANCE') {
    if (step.config.targetLevel == null) step.config.targetLevel = opt.maxEnhance || 20
  } else {
    step.config = {}
  }
}

function addStep() {
  if (!editing.value) return
  if (editing.value.steps.length >= 12) {
    pipelineError.value = t('games.homestead.apprentice.pipeline.maxStep')
    return
  }
  pipelineError.value = ''
  editing.value.steps.push(defaultStep())
}

function removeStep(index) {
  editing.value?.steps?.splice(index, 1)
}

function savePipelineForm() {
  const form = editing.value
  if (!form) return
  if (!form.steps.length) {
    pipelineError.value = t('games.homestead.apprentice.pipeline.needStep')
    return
  }
  if (form.steps.some((step) => !step.skill || !step.action)) {
    pipelineError.value = t('games.homestead.apprentice.pipeline.stepNeedAction')
    return
  }
  pipelineError.value = ''
  emit('save-pipeline', {
    id: form.id || undefined,
    name: form.name || '',
    steps: form.steps.map((step) => ({ skill: step.skill, action: step.action, config: { ...(step.config || {}) } })),
  })
  editing.value = null
}

function deletePipeline(pipeline) {
  emit('delete-pipeline', pipeline)
}

function pipelineStepText(step) {
  const opt = stepOption(step)
  return `${props.skillName(step.skill)} · ${opt ? optionLabel(opt) : step.action}`
}
</script>

<style scoped>
.academy-art {
  display: inline-block;
  width: 19px;
  height: 19px;
  vertical-align: middle;
  margin-right: 4px;
  flex: none;
}
.academy-art.portrait {
  width: 28px;
  height: 28px;
}
html.ht-mode .academy-art {
  display: none;
}
.hs-pane-hint {
  margin-block: 8px 12px;
}
.trainee-summary,
.trainee-effects,
.trainee-rate,
.trainee-time,
.trainee-target,
.trainee-quota,
.trainee-protect,
.trainee-enhance,
.trainee-enhance label {
  display: flex;
  align-items: center;
  gap: 4px 8px;
  flex-wrap: wrap;
  font-size: 12px;
}
.trainee-summary {
  margin-block: 8px 12px;
}
.trainee-chip {
  padding: 2px 7px;
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--color-text-secondary);
  font-size: 12px;
}
.trainee {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}
.trainee .hs-tool-foot {
  margin-top: auto;
}
.trainee.can-collect {
  border-color: var(--gs-accent);
}
.trainee-meta {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 12px;
}
.trainee-target select,
.trainee-protect select,
.trainee-enhance input[type='number'],
.trainee-pipeline-form select,
.trainee-pipeline-form input {
  min-height: 30px;
  max-width: 100%;
}
.trainee-target select,
.trainee-pipeline-form select {
  flex: auto;
  min-width: 0;
}
.trainee-rate,
.trainee-time,
.trainee-quota {
  color: var(--color-text-secondary);
}
.trainee-time progress,
.trainee-quota progress {
  flex: 1;
  min-width: 48px;
  height: 7px;
  accent-color: var(--gs-accent);
}
.trainee-stock {
  margin: 0;
  color: var(--color-text);
  font-size: 13px;
  font-weight: 600;
  overflow-wrap: anywhere;
}
.trainee-stop {
  margin: 0;
  font-size: 12px;
}
.trainee-enhance {
  align-items: flex-start;
  flex-direction: column;
  padding: 8px;
  border-radius: 8px;
  background: var(--hs-tone);
}
.trainee-enhance input[type='number'] {
  width: 72px;
  margin-left: 4px;
}
.trainee-enhance label {
  font-weight: 400;
}
.trainee-protect select {
  min-width: 0;
  max-width: 160px;
}
.trainee-tracks {
  display: grid;
  gap: 4px;
  padding-top: 6px;
  border-top: 1px dashed var(--color-border, rgba(127, 127, 127, 0.25));
  font-size: 12px;
}
.trainee-track {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  flex-wrap: wrap;
}
.trainee-pipelines {
  margin-top: 16px;
  padding: 12px;
  border: 1px solid var(--color-border, rgba(127, 127, 127, 0.25));
  border-radius: 10px;
}
.trainee-pipeline-head,
.trainee-pipeline-row,
.trainee-pipeline-form,
.trainee-pipeline-step {
  display: flex;
  align-items: center;
  gap: 6px 8px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}
.trainee-pipeline-head h3 {
  margin: 0;
  font-size: 15px;
}
.trainee-pipeline-row {
  justify-content: space-between;
  padding-block: 6px;
  border-top: 1px dashed var(--color-border, rgba(127, 127, 127, 0.25));
}
.trainee-pipeline-row ol {
  margin: 0;
  padding-left: 20px;
  font-size: 12px;
}
.trainee-pipeline-row .hs-tool-foot {
  margin-top: 0;
}
.trainee-pipeline-form {
  align-items: stretch;
  flex-direction: column;
  padding: 10px;
  border-radius: 8px;
  background: var(--hs-tone);
}
.trainee-pipeline-step {
  padding-block: 6px;
  border-top: 1px dashed var(--color-border, rgba(127, 127, 127, 0.25));
}
</style>
