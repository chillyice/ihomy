<template>
  <PageHead
    :art="yardPageArt.APPRENTICE"
    :title="t('games.homestead.tabApprentice')"
    :desc="t('games.homestead.pageDesc.APPRENTICE', { h: apprentice.capHours, p: apprentice.keepBp / 100 })"
  >
    <button v-if="hiredCount" type="button" class="hs-mini is-main" :disabled="busy || !readyCount" @click="$emit('collect')">
      {{ t('games.homestead.apprentice.all', { n: readyCount, total: hiredCount }) }}
    </button>
  </PageHead>
  <div class="hs-yard-grid">
    <article v-for="row in rows" :key="row.skill" class="hs-tool trainee" :class="{ 'can-collect': row.plan.ready }">
      <div class="hs-tool-head">
        <span class="hs-tool-name"><ReferenceIcon :code="row.skill" :size="22" />{{ skillName(row.skill) }}</span>
        <b class="hs-tool-tier">{{ t('games.homestead.apprentice.' + (row.hired ? 'hired' : 'hireable')) }}</b>
      </div>
      <label v-if="row.options.length" class="hs-recipe-line trainee-target">
        <span>{{ t('games.homestead.remake.apprenticeTarget') }}</span>
        <select :value="row.selected" :disabled="busy" @change="selectTarget(row, $event)">
          <option v-if="!row.options.some((target) => target.action === row.selected)" :value="row.selected">{{ row.jobName }}</option>
          <option v-for="target in row.options" :key="target.action" :value="target.action">
            T{{ target.tier }} · {{ itemName(target.item) }}
          </option>
        </select>
      </label>
      <div class="trainee-rate">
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
        <span v-if="!row.plan.outputs.length">{{ row.jobName }}</span>
        <span v-if="row.plan.cycleMs">{{ t('games.homestead.apprentice.rate', { s: row.plan.cycleMs / 1000 }) }}</span>
        <span v-if="row.plan.outputs.length === 1">{{
          t('games.homestead.apprentice.hourly', { n: row.plan.outputs[0].hourly.toLocaleString(locale) })
        }}</span>
      </div>
      <template v-if="row.hired">
        <div v-if="row.plan.nextMs" class="trainee-time">
          <progress :value="row.plan.cycleMs - row.plan.nextMs" :max="row.plan.cycleMs" :aria-label="skillName(row.skill)" />
          <span>{{ t('games.homestead.apprentice.next', { time: durationText(row.plan.nextMs) }) }}</span>
        </div>
        <p v-if="row.plan.ready" class="trainee-stock">
          {{ t('games.homestead.apprentice.' + (row.plan.unconfirmed ? 'estimated' : 'stored')) }} ·
          <template v-for="(one, index) in row.plan.stock" :key="one.item">
            <template v-if="index">{{ t('games.homestead.listSep') }}</template><ReferenceIcon
              :code="one.item"
              :size="17"
              :data-hs-item="one.item"
            />{{ itemName(one.item) }} ×{{ one.qty }}
          </template>
          <span v-if="row.plan.random && row.plan.runs">{{ t('games.homestead.apprentice.random', { n: row.plan.runs }) }}</span>
        </p>
        <div class="hs-tool-foot">
          <button type="button" class="hs-mini is-main" :disabled="busy || !row.plan.ready" @click="$emit('collect', row)">
            {{ t('games.homestead.apprentice.collect') }}
          </button>
          <button type="button" class="hs-mini" :disabled="busy" @click="$emit('dismiss', row)">
            {{ t('games.homestead.apprentice.dismiss') }}
          </button>
        </div>
      </template>
      <div v-else class="hs-tool-foot">
        <span class="hs-tool-cost" :class="{ 'hs-short': coins < apprentice.hireCoins }">{{
          t('games.homestead.apprentice.hireCost', { coins: apprentice.hireCoins })
        }}</span>
        <button
          type="button"
          class="hs-mini is-main"
          :disabled="busy || !row.eligible || coins < apprentice.hireCoins"
          @click="$emit('hire', row, row.selected !== row.action ? row.selected : undefined)"
        >
          {{ t('games.homestead.apprentice.hire') }}
        </button>
      </div>
    </article>
  </div>
  <p v-if="ineligible" class="hs-tool-desc hs-pane-hint">{{ t('games.homestead.apprentice.ineligible', { list: ineligible }) }}</p>
</template>

<script setup>
import PageHead from './PageHead.vue'
import ReferenceIcon from './ReferenceIcon.vue'
import { yardPageArt } from './yardPageArt'
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { apprenticeProjection, gatherTargets } from '@/utils/games/homesteadApprentice'
import { pickName } from '@/utils/games/homestead'

const emit = defineEmits(['hire', 'collect', 'dismiss', 'assign', 'inspect'])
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
})
const { t, locale } = useI18n()
const choices = ref({})
const targets = computed(() => gatherTargets(props.jobs, props.skills))
const ineligible = computed(() =>
  props.apprentice.rows
    .filter((row) => !row.hired && !row.eligible)
    .map((row) => props.skillName(row.skill))
    .join(t('games.homestead.listSep')),
)
const rows = computed(() =>
  props.apprentice.rows
    .filter((row) => row.hired || row.eligible)
    .sort((a, b) => Number(b.hired) - Number(a.hired))
    .map((row) => {
      const options = targets.value[row.skill] || []
      const draft = choices.value[row.skill]
      const selected = !row.hired && draft && options.some((entry) => entry.action === draft) ? draft : row.action
      const action = props.actions[selected]
      const plan = apprenticeProjection(row, action, props.apprentice.keepBp, props.nowMs)
      return { ...row, plan, options, selected, jobName: action ? pickName(action, locale.value) : props.skillName(row.skill) }
    }),
)
const hiredCount = computed(() => rows.value.filter((row) => row.hired).length)
const readyCount = computed(() => rows.value.filter((row) => row.hired && row.plan.ready).length)
function selectTarget(row, event) {
  const next = event.target.value
  if (!row.hired) {
    choices.value[row.skill] = next
    return
  }
  // 提交期间或失败时保留服务器当前的目标，成功后快照更新选中值。
  event.target.value = row.action
  if (next !== row.action) emit('assign', row.skill, next)
}
</script>

<style scoped>
.hs-pane-hint {
  margin-block: 8px 12px;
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
.trainee-rate,
.trainee-time,
.trainee-target {
  display: flex;
  align-items: center;
  gap: 4px 8px;
  flex-wrap: wrap;
  font-size: 12px;
}
.trainee-target select {
  flex: auto;
  min-width: 0;
  max-width: 100%;
  min-height: 30px;
}
.trainee-rate,
.trainee-time {
  color: var(--color-text-secondary);
}
.trainee-time progress {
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
</style>
