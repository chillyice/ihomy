<template>
  <header class="hs-pane-title">
    <h2>{{ $t('games.homestead.weekly.title') }}</h2>
    <span>{{ $t('games.homestead.growth.summary', { done, ready, total: rows.length }) }}</span>
    <button v-if="ready > 1" type="button" class="hs-mini is-main" :disabled="busy" @click="$emit('claim', { skill: 'ALL' })">
      {{ $t('games.homestead.weekly.all', { n: ready }) }}
    </button>
  </header>
  <p class="hs-tool-desc hs-pane-hint">
    {{ $t('games.homestead.growth.reset', { week: weekly.weekKey, time: resetText }) }}
  </p>
  <details v-if="rows.some((row) => row.extraXp > 0 && !row.claimed)" class="weekly-catch">
    <summary>{{ $t('games.homestead.weekly.catchUp') }}</summary>
    {{ $t('games.homestead.weekly.catchUpHint') }}
  </details>
  <div class="hs-yard-grid">
    <article v-for="row in rows" :key="row.skill" class="hs-tool" :class="{ 'is-maxed': row.claimed }">
      <div class="hs-tool-head">
        <span class="hs-tool-name"
          ><ReferenceIcon :code="row.skill" :size="22" />{{ skillName(row.skill) }}
          <small
            v-if="row.extraXp > 0 && !row.claimed"
            class="weekly-extra"
            :title="$t('games.homestead.weekly.included', { n: row.extraXp.toLocaleString() })"
            >{{ $t('games.homestead.weekly.bonus') }}</small
          >
        </span>
        <b class="hs-tool-tier">{{ row.progress }}/{{ row.target }}</b>
      </div>
      <div class="hs-progress">
        <i class="hs-progress-fill" :style="{ width: percent(row) + '%' }" />
      </div>
      <p v-if="!row.claimed" class="hs-tool-desc">
        {{
          row.xp
            ? $t('games.homestead.weekly.reward', { xp: Number(row.xp).toLocaleString(), crystal: weekly.crystal })
            : $t('games.homestead.growth.bonusOnly', { n: weekly.crystal })
        }}
        <template v-if="row.item">
          · <span :data-hs-item="row.item"><ReferenceIcon :code="row.item" :size="17" />{{ itemName(row.item) }} ×1</span></template
        >
      </p>
      <div class="hs-tool-foot">
        <span class="hs-tool-cost">{{ statusText(row) }}</span>
        <button
          v-if="!row.claimed && row.progress >= row.target"
          type="button"
          class="hs-mini is-main"
          :disabled="busy"
          :aria-label="skillName(row.skill) + ' · ' + $t('games.homestead.weekly.claim')"
          @click="$emit('claim', row)"
        >
          {{ $t('games.homestead.weekly.claim') }}
        </button>
        <button
          v-else-if="!row.claimed"
          type="button"
          class="hs-mini"
          :disabled="busy"
          @click="$emit('go', row)"
          :aria-label="skillName(row.skill) + ' · ' + $t('games.homestead.growth.doWeekly')"
        >
          {{ $t('games.homestead.growth.doWeekly') }} ↗
        </button>
      </div>
    </article>
  </div>
</template>

<script setup>
// 周常页:只列现役技能，本周做完目标即可领经验 + 任务水晶(采集/加工再带一件稀有引子)。
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import ReferenceIcon from './ReferenceIcon.vue'

defineEmits(['claim', 'go'])
const props = defineProps({
  weekly: { type: Object, required: true },
  resetText: { type: String, default: '' },
  busy: Boolean,
  skillName: { type: Function, required: true },
  itemName: { type: Function, required: true },
})
const { t } = useI18n()
const rank = (row) => (row.claimed ? 3 : row.progress >= row.target ? 0 : row.progress > 0 ? 1 : 2)
const rows = computed(() => [...(props.weekly?.rows || [])].sort((a, b) => rank(a) - rank(b)))
const ready = computed(() => rows.value.filter((row) => rank(row) === 0).length)
const done = computed(() => rows.value.filter((row) => row.claimed).length)
const percent = (row) => {
  const target = Math.max(1, Number(row.target) || 1)
  return Math.min(100, Math.max(0, ((Number(row.progress) || 0) * 100) / target))
}
function statusText(row) {
  if (row.claimed) return t('games.homestead.weekly.claimed')
  const left = Math.max(0, (Number(row.target) || 0) - (Number(row.progress) || 0))
  return left > 0 ? t('games.homestead.weekly.left', { n: left }) : t('games.homestead.weekly.ready')
}
</script>

<style scoped>
.weekly-catch {
  color: var(--gs-accent);
  font-size: 13px;
  margin-bottom: 10px;
}
.weekly-catch summary {
  cursor: pointer;
}
.weekly-extra {
  color: var(--gs-accent);
  font-size: 12px;
}
.hs-pane-title {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 6px;
  flex-wrap: wrap;
}
.hs-pane-title h2 {
  margin: 0;
  font: inherit;
}
.hs-pane-title span {
  font-size: 13px;
  font-weight: 500;
  color: var(--gs-accent);
}
.hs-pane-hint {
  margin-bottom: 12px;
}
</style>
