<template>
  <ActionDialog v-model="open" :title="$t('games.homestead.queue.workTitle', { n: rows.length + '/' + slots })">
    <slot />
    <div class="job-list">
      <p v-if="blocker" class="wait-hint" role="status">{{ $t('games.homestead.queue.blocked', { name: blocker.name }) }}</p>
      <section v-for="(row, i) of rows" :key="row.entryId" class="job" :class="{ active: row.current }" :aria-label="row.name">
        <header class="job-title">
          <span>{{ row.current ? $t('games.homestead.queue.active') : $t('games.homestead.queue.waiting', { n: i }) }}</span>
          <b :data-hs-item="!row.monster && !row.skill ? row.artCode : undefined"
            ><ReferenceIcon :code="row.artCode" :monster="row.monster" :skill="row.skill" :size="23" />{{ row.name }}</b
          >
          <span class="job-progress">{{ progress(row) }}</span>
        </header>
        <div v-if="row.swap && previewCount(row)" class="job-detail">
          {{
            $t('games.homestead.queue.swapBalance', {
              n: previewCount(row),
              source: row.swap.source,
              target: row.swap.target,
              give: previewCount(row) * row.swap.unit,
              get: previewCount(row) * row.swap.output,
              coins: previewCount(row) * row.swap.fee,
            })
          }}
        </div>
        <div v-if="row.batchChoices" class="job-detail">
          {{ $t('games.homestead.queue.craftChoices', { items: row.batchChoices }) }}
        </div>
        <div v-if="row.batchCost" class="job-detail">
          {{ $t('games.homestead.queue.craftCost', { items: row.batchCost, n: row.times - row.done }) }}
        </div>
        <small v-if="row.shortfall" class="wait-hint" role="status">
          {{ $t('games.homestead.queue.missingAtTurn', { n: row.supply.available, items: row.shortfall }) }}
        </small>
        <div v-else-if="row.supply?.waiting" class="job-detail">
          {{ $t('games.homestead.queue.fromPrior') }}
        </div>
        <div v-if="row.loadoutName || (!row.current && row.progressMs)" class="job-detail">
          <span v-if="row.loadoutName">{{ row.loadoutName }}</span>
          <span v-if="!row.current && row.progressMs">{{
            $t('games.homestead.queue.savedProgress', { n: Math.round(row.progressMs / 100) / 10 })
          }}</span>
        </div>
        <div v-if="editing === row.entryId" class="job-editor">
          <form class="job-ops" @submit.prevent="save(row, count)">
            <label>
              {{
                $t(
                  'games.homestead.queue.' +
                    (row.battle ? 'roundsLeft' : row.swap ? 'swapLeft' : row.batchLimit ? 'tradeLeft' : 'remaining'),
                )
              }}
              <input
                v-model="count"
                type="text"
                inputmode="numeric"
                :maxlength="row.battle ? 3 : 4"
                autocomplete="off"
                @keydown.esc.stop.prevent="editing = null"
              />
            </label>
            <button type="submit" class="hs-mini is-main" :disabled="busy || !valid(row, count)">
              {{ $t('games.homestead.queue.save') }}
            </button>
            <button type="button" class="hs-mini" :disabled="busy" @click="editing = null">{{ $t('common.cancel') }}</button>
          </form>
          <small>{{ $t('games.homestead.queue.countHelp', { max: maxRuns(row) }) }}</small>
          <div v-if="row.supply" class="job-detail">
            <span :class="{ 'hs-short': Number(count) > row.supply.available }">{{
              $t('games.homestead.queue.beforeCount', { n: row.supply.available })
            }}</span>
            <button
              v-if="fitAvailable(row) && Number(count) !== fitAvailable(row)"
              type="button"
              class="hs-mini"
              @click="count = String(fitAvailable(row))"
            >
              {{ $t('games.homestead.queue.fitBefore') }}
            </button>
          </div>
          <div class="job-ops">
            <button v-if="row.current" type="button" class="hs-mini" :disabled="busy" @click="save(row, 1)">
              {{ $t('games.homestead.queue.finishOne') }}
            </button>
            <button
              v-for="n in [5, 10, 50].filter((n) => n <= maxRuns(row))"
              :key="n"
              type="button"
              class="hs-mini"
              :disabled="busy"
              @click="count = String(n)"
            >
              {{ n }}
            </button>
            <button v-if="!row.service" type="button" class="hs-mini" :disabled="busy || !row.times" @click="save(row, 0)">
              {{ $t('games.homestead.queue.endless') }}
            </button>
          </div>
        </div>
        <div v-else class="job-ops">
          <button
            v-if="(!row.service || row.batchLimit) && !row.foodOrder"
            type="button"
            class="hs-mini"
            :class="{ 'is-main': row.current }"
            :disabled="busy"
            @click="edit(row)"
          >
            {{ $t('games.homestead.queue.edit') }}
          </button>
          <template v-if="!row.current">
            <button type="button" class="hs-mini is-main" :disabled="busy" @click="move(row, 0)">
              {{ $t('games.homestead.queue.runNow') }}
            </button>
            <button
              v-if="i > 1"
              type="button"
              class="hs-mini order"
              :disabled="busy"
              :title="$t('games.homestead.queue.moveUp')"
              :aria-label="$t('games.homestead.queue.moveUp')"
              @click="move(row, i - 1)"
            >
              ↑
            </button>
            <button
              v-if="i < rows.length - 1"
              type="button"
              class="hs-mini order"
              :disabled="busy"
              :title="$t('games.homestead.queue.moveDown')"
              :aria-label="$t('games.homestead.queue.moveDown')"
              @click="move(row, i + 1)"
            >
              ↓
            </button>
          </template>
          <button type="button" class="hs-mini remove" :disabled="busy" @click="remove(row)">
            {{ $t(row.current ? 'games.homestead.queue.stopHead' : 'games.homestead.queue.remove') }}
          </button>
        </div>
      </section>
    </div>
    <template v-if="cost || rows.length > 1" #footer>
      <div class="job-ops">
        <button v-if="cost" type="button" class="hs-mini hs-token" data-hs-item="COIN" :disabled="busy || coins < cost" @click="expand()">
          {{ $t('games.homestead.queue.expand', { n: cost.toLocaleString(locale) }) }}
        </button>
        <small v-if="cost > coins">{{ $t('games.homestead.queue.shortCoins', { n: cost - coins }) }}</small>
        <button v-if="rows.length > 1" type="button" class="hs-mini remove" :disabled="busy" @click="clear()">
          {{ $t('games.homestead.queue.clear') }}
        </button>
      </div>
    </template>
  </ActionDialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import ActionDialog from './ActionDialog.vue'
import ReferenceIcon from './ReferenceIcon.vue'

const open = defineModel({ type: Boolean, default: false })
const props = defineProps({
  rows: { type: Array, required: true },
  slots: Number,
  busy: Boolean,
  cost: Number,
  coins: Number,
  expand: Function,
  clear: Function,
  move: Function,
  remove: Function,
  changeTimes: Function,
})
const { t, locale } = useI18n()
const editing = ref(null)
const count = ref('')
const blocker = computed(() => props.rows.slice(0, -1).find((row) => !row.times))
const maxRuns = (row) => (row.battle ? 999 : row.batchLimit ? row.batchLimit - row.done : 9999)
const fitAvailable = (row) => Math.min(row.supply.available, maxRuns(row))
const previewCount = (row) => (editing.value === row.entryId ? (valid(row, count.value) ? Number(count.value) : 0) : row.times - row.done)
const valid = (row, value) => /^\d+$/.test(value) && Number(value) >= 1 && Number(value) <= maxRuns(row)
function progress(row) {
  if (!row.times) return t(row.battle ? 'games.homestead.queue.foreverBattle' : 'games.homestead.queue.foreverDone', { n: row.done })
  return t(
    'games.homestead.queue.' + (row.battle ? 'battleProgress' : row.swap ? 'swapProgress' : row.service ? 'serviceProgress' : 'progress'),
    {
      done: row.done,
      n: row.times,
    },
  )
}
function edit(row) {
  editing.value = row.entryId
  count.value = row.times ? String(Math.max(1, row.times - row.done)) : ''
}
async function save(row, value) {
  if (value !== 0 && !valid(row, value)) return
  const result = await props.changeTimes(row, Number(value))
  if (result) editing.value = null
}
watch([open, () => props.rows], ([visible, rows]) => {
  if (!visible || !rows.some((row) => row.entryId === editing.value)) editing.value = null
  if (!rows.length) open.value = false
})
</script>

<style scoped>
.job-list,
.job-editor {
  display: grid;
  gap: 9px;
  min-width: 0;
}
.job {
  display: grid;
  min-width: 0;
  gap: 8px;
  padding: 10px 12px;
  border: 1px solid var(--hs-line);
  border-radius: 10px;
}
.job.active {
  border-color: color-mix(in srgb, var(--gs-accent) 45%, var(--hs-line));
  background: color-mix(in srgb, var(--gs-accent) 6%, transparent);
}
.wait-hint {
  margin: 0;
  padding: 7px 10px;
  font-size: 12px;
  line-height: 1.55;
  border-left: 3px solid var(--el-color-warning);
  background: var(--el-color-warning-light-9);
  color: var(--color-text);
}
.job-title,
.job-ops,
.job-detail {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.job-title,
.job-detail,
.job-editor small,
.job-ops small {
  font-size: 12px;
  color: var(--color-text-secondary);
  line-height: 1.45;
}
.active .job-title > span:first-child {
  color: var(--gs-accent);
  font-weight: 700;
}
.job-title b {
  font-size: 14px;
  color: var(--color-text);
  overflow-wrap: anywhere;
}
.job-progress {
  font-variant-numeric: tabular-nums;
  margin-left: auto;
}
.job-ops .hs-mini {
  min-height: 30px;
  margin: 0;
}
.job-ops .order {
  min-width: 32px;
  font-size: 15px;
}
.job-ops .remove {
  color: var(--el-color-danger);
  margin-left: auto;
}
.job-ops label {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}
.job-ops input {
  font: inherit;
  width: 4.7em;
  height: 30px;
  border: 1px solid var(--color-border);
  border-radius: 7px;
  color: var(--color-text);
  background: var(--color-card);
  text-align: center;
  box-sizing: border-box;
}
.job-ops input:focus {
  outline: 1px solid var(--gs-accent);
}
@media (pointer: coarse) {
  .job-ops .hs-mini,
  .job-ops input {
    min-height: 36px;
  }
}
</style>
