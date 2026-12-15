<template>
  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.apprentice.title') }}</span>
  </h2>
  <p class="hs-tool-desc hs-pane-hint">
    {{ $t('games.homestead.apprentice.intro', { h: apprentice.capHours, coins: apprentice.hireCoins }) }}
  </p>
  <div class="hs-yard-grid">
    <article v-for="row in rows" :key="row.skill" class="hs-tool">
      <div class="hs-tool-head">
        <span class="hs-tool-name">{{ skillName(row.skill) }}</span>
        <b class="hs-tool-tier">{{ statusText(row) }}</b>
      </div>
      <p v-if="row.eligible" class="hs-tool-desc">
        {{ $t('games.homestead.apprentice.rate', { s: perSec(row.perMs) }) }}
      </p>
      <p v-else class="hs-tool-desc">{{ $t('games.homestead.apprentice.ineligible') }}</p>
      <template v-if="row.hired">
        <label v-if="targets[row.skill]?.length" class="hs-recipe-line">
          {{ $t('games.homestead.remake.apprenticeTarget') }}
          <select :value="row.action" :disabled="busy" @change="$emit('assign', row.skill, $event.target.value)">
            <option v-for="target in targets[row.skill]" :key="target.action" :value="target.action">
              T{{ target.tier }} · {{ itemName(target.item) }}
            </option>
          </select>
        </label>
        <p class="hs-tool-desc">
          {{ row.pending?.length ? pendingText(row) : $t('games.homestead.apprentice.notYet') }}
        </p>
        <div class="hs-tool-foot">
          <button type="button" class="hs-mini is-main" :disabled="busy || !row.pending?.length" @click="$emit('collect', row)">
            {{ $t('games.homestead.apprentice.collect') }}
          </button>
          <button type="button" class="hs-mini" :disabled="busy" @click="$emit('dismiss', row)">
            {{ $t('games.homestead.apprentice.dismiss') }}
          </button>
        </div>
      </template>
      <div v-else class="hs-tool-foot">
        <span class="hs-tool-cost">{{ $t('games.homestead.apprentice.hireCost', { coins: apprentice.hireCoins }) }}</span>
        <button type="button" class="hs-mini is-main" :disabled="busy || !row.eligible" @click="$emit('hire', row)">
          {{ $t('games.homestead.apprentice.hire') }}
        </button>
      </div>
    </article>
  </div>
</template>

<script setup>
// 学徒页:一门技艺一名,离线按该门最低阶活计的四成产量攒在待领取里(最多 12 小时)。
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

defineEmits(['hire', 'collect', 'dismiss', 'assign'])
const props = defineProps({
  apprentice: { type: Object, required: true },
  busy: Boolean,
  jobs: { type: Array, default: () => [] },
  skills: { type: Array, default: () => [] },
  skillName: { type: Function, required: true },
  itemName: { type: Function, required: true },
})
const { t } = useI18n()
const targets = computed(() => {
  const result = {}
  const levels = Object.fromEntries(props.skills.map((row) => [row.code, row.level]))
  for (const job of props.jobs) {
    if (job.level > (levels[job.skill] || 1)) continue
    ;(result[job.skill] ||= []).push(...job.targets.map((target) => ({ ...target, tier: job.tier })))
  }
  return result
})
const rows = computed(() => props.apprentice?.rows || [])
const perSec = (ms) => Math.max(1, Math.round((Number(ms) || 0) / 100)) / 10
const statusText = (row) =>
  row.hired
    ? t('games.homestead.apprentice.hired')
    : row.eligible
      ? t('games.homestead.apprentice.hireable')
      : t('games.homestead.apprentice.unsuited')
function pendingText(row) {
  return (row.pending || []).map((one) => `${props.itemName(one.item)} ×${one.qty}`).join('、')
}
</script>

<style scoped>
.hs-pane-hint {
  margin-bottom: 12px;
}
</style>
