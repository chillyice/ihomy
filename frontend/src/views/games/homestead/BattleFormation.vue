<template>
  <article class="bf">
    <header class="bf-head">
      <b>{{ title }}</b>
      <span class="bf-badge">{{ $t('games.homestead.battle.foeCount', { n: foes.length }) }}</span>
      <span class="bf-mp" :title="$t('games.homestead.battle.mp')"><StatIcon code="MP" :size="16" />{{ mp }} / {{ mpMax }}</span>
    </header>
    <BattleClock v-if="!individual" :bar="bar" :casting="casting" enemy :paused="paused" />
    <!-- 固定三行三列，左侧是前排。格子始终按服务端 slot 落位，阵亡后保留原位。 -->
    <div class="bf-grid" role="group" :aria-label="title">
      <div
        v-for="cell in cells"
        :key="cell.slot"
        class="bf-cell"
        :data-slot="cell.slot"
        :class="{
          'is-empty': !cell.foe,
          'is-boss': !!cell.foe?.boss,
          'is-dead': !!cell.foe && cell.foe.hp <= 0,
          'is-hit': (cell.foe?.hit || 0) > 0,
        }"
      >
        <template v-if="cell.foe">
          <button
            type="button"
            class="bf-identity"
            :disabled="!cell.foe.code"
            :title="inspectLabel(cell.foe)"
            :aria-label="inspectLabel(cell.foe)"
            aria-haspopup="dialog"
            @click="$emit('inspect-monster', cell.foe.code, cell.foe.index > 0)"
          >
            <BestiaryPortrait :code="cell.foe.code" class="bf-portrait" />
            <b class="bf-name">{{ displayName(cell.foe) }}</b>
            <small class="bf-hp">{{ cell.foe.hp }} / {{ cell.foe.hpMax }}</small>
            <Medal v-if="cell.foe.boss" class="bf-boss" aria-hidden="true" />
          </button>
          <span
            class="bf-gauge"
            role="progressbar"
            :aria-label="displayName(cell.foe) + ' · ' + $t('games.homestead.battle.hp')"
            :aria-valuenow="cell.foe.hp"
            :aria-valuemax="cell.foe.hpMax"
            ><i :style="{ transform: 'scaleX(' + ratio(cell.foe.hp, cell.foe.hpMax) + ')' }"
          /></span>
          <BattleClock v-if="individual" class="bf-charge" :bar="cell.foe.bar" enemy :paused="paused" />
          <small v-if="cell.foe.hit" :key="cell.foe.hit" class="bf-float">-{{ cell.foe.hit }}</small>
        </template>
      </div>
    </div>
  </article>
</template>
<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Medal } from '@element-plus/icons-vue'
import BattleClock from './BattleClock.vue'
import BestiaryPortrait from './BestiaryPortrait.vue'
import StatIcon from './StatIcon.vue'
import { formationCells, ratio } from '@/utils/games/homesteadBattle.js'

const props = defineProps({
  foes: { type: Array, default: () => [] },
  title: { type: String, default: '' },
  nameOf: Function,
  mp: Number,
  mpMax: Number,
  casting: Boolean,
  individual: Boolean,
  // 老战报只有敌方整体的行动条
  bar: { type: Object, default: null },
  paused: Boolean,
})
defineEmits(['inspect-monster'])
const { t } = useI18n()
const cells = computed(() => formationCells(props.foes))
function displayName(foe) {
  return props.nameOf?.(foe.code) || foe.name || foe.code
}
function inspectLabel(foe) {
  return [displayName(foe), foe.boss && t('games.homestead.battle.boss'), t('games.homestead.preparation.drops')]
    .filter(Boolean)
    .join(' · ')
}
</script>
<style scoped>
.bf {
  display: grid;
  gap: 5px;
  min-width: 0;
  container-type: inline-size;
}
.bf-head {
  display: flex;
  gap: 6px;
  align-items: center;
  min-width: 0;
}
.bf-head b {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.bf-badge,
.bf-mp {
  color: var(--color-text-secondary);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.bf-badge {
  padding: 0 6px;
  border: 1px solid var(--hs-line, var(--color-border));
  border-radius: 6px;
}
.bf-mp {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  margin-inline-start: auto;
}
.bf-grid {
  --bf-line: color-mix(in srgb, var(--color-text-secondary) 40%, var(--hs-line, var(--color-border)));
  display: grid;
  grid-template: repeat(3, minmax(0, 1fr)) / repeat(3, minmax(0, 1fr));
  gap: 4px;
  padding: 4px;
  border: 1px solid var(--bf-line);
  border-radius: 10px;
  background: color-mix(in srgb, var(--color-brand) 10%, var(--color-card-2));
}
.bf-cell {
  position: relative;
  display: grid;
  grid-template-rows: 1fr auto auto;
  gap: 3px;
  min-width: 0;
  padding: 4px;
  border: 1px solid var(--bf-line);
  border-radius: 6px;
  background: var(--hs-paper, var(--color-card));
  box-shadow: var(--hs-inset);
  transition: border-color 0.18s ease;
}
.bf-cell.is-empty {
  background: color-mix(in srgb, var(--color-text-secondary) 5%, transparent);
  box-shadow: inset 0 1px 3px rgba(var(--color-brand-rgb), 0.12);
}
.bf-cell.is-empty::before {
  content: '';
  grid-row: 1/-1;
  place-self: center;
  width: 5px;
  height: 5px;
  border: 1px solid var(--bf-line);
  transform: rotate(45deg);
}
.bf-identity {
  position: static;
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  place-items: center;
  gap: 1px;
  padding: 0;
  min-width: 0;
  border: 0;
  color: var(--color-text);
  background: transparent;
  cursor: pointer;
}
.bf-identity::after {
  content: '';
  position: absolute;
  inset: -1px;
  border-radius: 6px;
}
.bf-identity:focus-visible::after,
.bf-identity:hover::after {
  outline: 2px solid var(--gs-accent, var(--color-brand));
}
.bf-cell .bf-portrait {
  width: 32px;
  height: 32px;
}
.bf-cell.is-boss,
.bf-cell.is-hit {
  border-color: var(--color-danger);
}
.bf-boss {
  position: absolute;
  width: 14px;
  top: 2px;
  right: 2px;
  color: var(--color-danger);
}
.bf-cell.is-dead .bf-portrait {
  filter: grayscale(1);
}
.bf-cell.is-dead .bf-identity {
  opacity: 0.62;
}
.bf-cell.is-dead .bf-name {
  text-decoration: line-through;
}
.bf-cell.is-hit {
  background: color-mix(in srgb, var(--color-danger) 14%, var(--color-card));
}
.bf-name,
.bf-hp {
  max-width: 100%;
  overflow: hidden;
  font-size: 12px;
  line-height: 1.2;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.bf-hp {
  color: var(--color-text-secondary);
  font-size: 10px;
  font-variant-numeric: tabular-nums;
}
.bf-gauge,
.bf-grid .bf-charge {
  height: 4px;
  overflow: hidden;
  background: rgba(var(--color-brand-rgb), 0.14);
  border-radius: 3px;
  pointer-events: none;
}
.bf-gauge i {
  display: block;
  height: 100%;
  transform-origin: left;
  background: var(--color-danger);
  transition: transform 0.22s linear;
}
.bf-charge:not(.casting) :deep(i) {
  background: var(--gs-accent, var(--color-brand));
}
.bf-float {
  position: absolute;
  top: 0;
  right: 2px;
  color: var(--color-danger);
  text-shadow:
    0 0 2px var(--color-card),
    0 0 4px var(--color-card);
  font-size: 13px;
  font-weight: 700;
  pointer-events: none;
  animation: bf-float 0.6s ease-out both;
}
@keyframes bf-float {
  from {
    opacity: 1;
    transform: translateY(0);
  }
  to {
    opacity: 0;
    transform: translateY(-10px);
  }
}
@container (min-width: 372px) {
  .bf-identity {
    grid-template-columns: auto minmax(0, 1fr);
    gap: 2px;
  }
  .bf-cell .bf-portrait {
    width: clamp(36px, 10cqi, 50px);
    height: auto;
    aspect-ratio: 1;
    grid-row: 1 / 3;
  }
  .bf-name {
    align-self: end;
  }
  .bf-hp {
    align-self: start;
  }
  .bf-boss {
    left: 2px;
  }
}
@media (max-height: 530px) and (orientation: landscape) {
  .bf {
    gap: 3px;
  }
  .bf-head {
    gap: 4px;
    font-size: 13px;
  }
  .bf-grid {
    gap: 3px;
    padding: 3px;
  }
  .bf-cell {
    gap: 2px;
    padding: 2px 3px;
  }
  .bf-cell .bf-portrait {
    width: 24px;
    height: 24px;
  }
  .bf-name {
    font-size: 11px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .bf-gauge i {
    transition: none;
  }
  .bf-float {
    animation: none;
  }
}
</style>
