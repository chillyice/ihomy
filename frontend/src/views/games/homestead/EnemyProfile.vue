<template>
  <section v-if="battle?.stats" class="enemy-profile">
    <div class="enemy-stats">
      <span v-for="row in lines" :key="row[0]">
        <StatIcon :code="row[1]" :size="14" />{{ $t('games.homestead.arena.profile.' + row[0]) }}
        <b>{{ row[2] }}</b>
      </span>
    </div>
    <details v-for="skill in battle.skills" :key="skill.code">
      <summary>
        <CombatSkillIcon :code="skill.code" :fallback="skill.icon" />
        <strong>{{ english ? skill.nameEn : skill.name }}</strong>
        <small v-if="skill.type === 'PASSIVE'">{{ $t('games.homestead.arena.profile.passive') }}</small>
        <small v-else>{{ $t('games.homestead.arena.profile.cost', { mp: skill.mp, cd: skill.cdMs / 1000 }) }}</small>
      </summary>
      <p>
        {{ english ? skill.descEn : skill.desc }}
        <span v-if="skill.type !== 'PASSIVE'">{{ $t('games.homestead.arena.profile.cast', { n: skill.castMs / 1000 }) }}</span>
      </p>
    </details>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import StatIcon from './StatIcon.vue'
import CombatSkillIcon from './CombatSkillIcon.vue'
const props = defineProps({ battle: Object })
const { locale } = useI18n()
const english = computed(() => locale.value.startsWith('en'))
const lines = computed(() => {
  const stats = props.battle.stats
  return [
    ['hp', 'HP', stats.hp],
    ['mp', 'MP', stats.mp],
    ['attack', 'ATK', stats.attack],
    ['interval', 'intervalMs', props.battle.intervalMs / 1000 + 's'],
    ['accuracy', 'ACCURACY', stats.accuracy / 100 + '%'],
    ['crit', 'CRIT', stats.crit / 100 + '%'],
  ]
})
</script>
<style scoped>
.enemy-profile {
  margin: 8px 0;
  font-size: 12px;
  line-height: 1.4;
}
.enemy-stats {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(98px, 1fr));
  gap: 4px 10px;
  margin-bottom: 6px;
}
.enemy-stats span,
summary {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}
.enemy-stats b,
summary small {
  margin-left: auto;
  font-variant-numeric: tabular-nums;
}
summary {
  cursor: pointer;
  min-height: 32px;
  border-top: 1px solid color-mix(in srgb, currentColor 14%, transparent);
}
summary::-webkit-details-marker {
  display: none;
}
summary::after {
  content: '›';
  font-size: 16px;
  margin-left: 4px;
}
details[open] summary::after {
  transform: rotate(90deg);
}
summary small {
  font-size: 11px;
  opacity: 0.8;
}
.cs-icon {
  width: 22px;
  height: 22px;
  flex-shrink: 0;
}
p {
  margin: 2px 0 7px;
  opacity: 0.86;
}
</style>
