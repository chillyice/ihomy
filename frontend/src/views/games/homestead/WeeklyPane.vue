<template>
  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.weekly.title') }}</span>
  </h2>
  <p class="hs-tool-desc hs-pane-hint">
    {{ $t('games.homestead.weekly.intro', { week: weekly.weekKey, time: resetText, crystal: weekly.crystal }) }}
  </p>
  <div class="hs-yard-grid">
    <article v-for="row in rows" :key="row.skill" class="hs-tool" :class="{ 'is-maxed': row.claimed }">
      <div class="hs-tool-head">
        <span class="hs-tool-name">{{ skillName(row.skill) }}</span>
        <b class="hs-tool-tier">{{ row.progress }}/{{ row.target }}</b>
      </div>
      <div class="hs-progress">
        <i class="hs-progress-fill" :style="{ width: percent(row) + '%' }" />
      </div>
      <p class="hs-tool-desc">
        {{ $t('games.homestead.weekly.reward', { xp: row.xp, crystal: weekly.crystal }) }}
        <template v-if="row.item"> · {{ itemName(row.item) }} ×1</template>
      </p>
      <div class="hs-tool-foot">
        <span class="hs-tool-cost">{{ statusText(row) }}</span>
        <button
          type="button"
          class="hs-mini is-main"
          :disabled="busy || row.claimed || row.progress < row.target"
          @click="$emit('claim', row)"
        >
          {{ row.claimed ? $t('games.homestead.weekly.claimed') : $t('games.homestead.weekly.claim') }}
        </button>
      </div>
    </article>
  </div>
</template>

<script setup>
// 周常页:19 门技能各一行,本周做完目标即可领经验 + 任务水晶(采集/加工再带一件稀有引子)。
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

defineEmits(['claim'])
const props = defineProps({
  weekly: { type: Object, required: true },
  resetText: { type: String, default: '' },
  busy: Boolean,
  skillName: { type: Function, required: true },
  itemName: { type: Function, required: true },
})
const { t } = useI18n()
const rows = computed(() => props.weekly?.rows || [])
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
.hs-pane-hint {
  margin-bottom: 12px;
}
</style>
