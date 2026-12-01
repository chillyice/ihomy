<template>
  <article class="cs-school">
    <h3>
      {{ title }} · {{ $t('games.homestead.battle.schoolLevel', { n: row.level }) }}
      <small v-if="row.xpToNext != null" class="cs-note">{{
        row.xpToNext > 0 ? $t('games.homestead.professions.progress', { xp: row.xp, next: row.xpToNext }) : $t('games.homestead.skillXpMax')
      }}</small>
    </h3>
    <p class="cs-note">{{ $t('games.homestead.battle.slotHint', { n: maxSlots }) }}</p>
    <ol class="cs-order">
      <li v-for="(code, index) in draft" :key="code">
        <span>{{ index + 1 }}. {{ skillTitleOf(code) }}</span>
        <button type="button" class="hs-mini" :disabled="index === 0" @click="$emit('move', index, -1)">↑</button>
        <button type="button" class="hs-mini" :disabled="index === draft.length - 1" @click="$emit('move', index, 1)">↓</button>
        <button type="button" class="hs-mini" @click="$emit('remove', index)">×</button>
      </li>
    </ol>
    <p v-if="!draft.length" class="cs-note">{{ $t('games.homestead.battle.defaultOrder') }}</p>
    <div class="cs-pool">
      <div v-for="one in row.skills" :key="one.code" class="cs-cell">
        <button
          type="button"
          class="cs-pick"
          :class="{ on: draft.includes(one.code) }"
          :disabled="!canPick(one) || (full && !draft.includes(one.code))"
          @click="$emit('toggle', one)"
        >
          <b>{{ skillTitleOf(one.code) }}</b>
          <em v-if="!one.unlocked">{{ $t('games.homestead.battle.needLevel', { n: one.reqLevel }) }}</em>
          <em v-else-if="!one.learned">
            {{ $t('games.homestead.battle.needBook') }}
            <template v-if="one.bookQty">{{ ' · ' + $t('games.homestead.battle.bookQty', { n: one.bookQty }) }}</template>
          </em>
          <em v-else-if="one.xpToNext">
            {{ $t('games.homestead.battle.proficiency', { level: one.level, max: maxLevel }) }} · {{ one.xp }}/{{ one.xpToNext }}
          </em>
          <em v-else>{{ $t('games.homestead.battle.proficiencyMax', { n: maxLevel }) }}</em>
        </button>
        <button
          v-if="one.unlocked && !one.learned"
          type="button"
          class="hs-mini cs-learn"
          :disabled="busy || !one.bookQty"
          :title="one.bookQty ? $t('games.homestead.battle.learnHint') : $t('games.homestead.battle.noBook')"
          @click="$emit('learn', one.code)"
        >
          {{ $t('games.homestead.battle.learn') }}
        </button>
      </div>
    </div>
    <div class="hs-recipe-line">
      <button type="button" class="hs-card-go" :disabled="!dirty" @click="$emit('save')">
        {{ $t('games.homestead.battle.saveOrder') }}
      </button>
      <button type="button" class="hs-mini" :disabled="!draft.length" @click="$emit('reset')">
        {{ $t('games.homestead.battle.resetOrder') }}
      </button>
    </div>
  </article>
</template>
<script setup>
// 战斗技能栏编排:备战页只编当前副本那一流派,技能页三个流派都列;草稿状态由页面持有
import { computed } from 'vue'
const props = defineProps({
  row: { type: Object, required: true },
  title: { type: String, default: '' },
  draft: { type: Array, default: () => [] },
  saved: { type: Array, default: () => [] },
  maxSlots: { type: Number, default: 5 },
  maxLevel: { type: Number, default: 1 },
  skillTitleOf: { type: Function, required: true },
  busy: Boolean,
})
defineEmits(['move', 'remove', 'toggle', 'save', 'reset', 'learn'])
const full = computed(() => props.draft.length >= props.maxSlots)
/** 排进技能栏要同时满足:流派等级到了、也学过那本技能书 */
const canPick = (one) => !!one.unlocked && !!one.learned
const dirty = computed(() => {
  const now = props.draft
  const before = props.saved
  return now.length !== before.length || now.some((code, i) => code !== before[i])
})
</script>
<style scoped>
.cs-school {
  display: grid;
  gap: 8px;
  min-width: 0;
}
.cs-school h3 {
  margin: 0;
}
.cs-note {
  margin: 0;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.cs-order {
  display: grid;
  gap: 4px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.cs-order li {
  display: flex;
  gap: 6px;
  align-items: center;
  min-width: 0;
}
.cs-order li span {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cs-pool {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.cs-cell {
  display: inline-flex;
  gap: 4px;
  align-items: stretch;
  min-width: 0;
}
.cs-learn {
  align-self: center;
}
.cs-pick {
  display: inline-grid;
  gap: 1px;
  padding: 4px 10px;
  font-size: 12px;
  text-align: start;
  color: var(--color-text);
  background: var(--color-card);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  cursor: pointer;
}
.cs-pick em {
  font-style: normal;
  color: var(--color-text-tertiary);
}
.cs-pick.on {
  border-color: var(--gs-accent);
}
.cs-pick:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
</style>
