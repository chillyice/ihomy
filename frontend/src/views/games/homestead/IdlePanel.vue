<template>
  <section class="village">
    <header class="idle-title">
      <div v-if="landmarks.length" class="village-sites">
        <button
          v-for="site in landmarks"
          :key="site.code"
          type="button"
          :title="site.name"
          :aria-label="site.name"
          @click="$emit('site', site.code)"
        >
          <YardLandmark :code="site.code" :level="site.level" :max-level="site.maxLevel" />
        </button>
      </div>
      <h2>{{ $t('games.homestead.village.map') }}</h2>
      <span class="idle-status" :class="{ 'is-running': activity && !activity.paused }">{{ status }}</span>
    </header>
    <slot name="guide" />

    <div v-if="!activity && choices.length" class="idle-skills" role="group" :aria-label="$t('games.homestead.village.choose')">
      <button v-for="row in choices" :key="row.skill" type="button" aria-haspopup="dialog" @click="$emit('prepare', row)">
        <img v-if="skillArt[row.skill]" class="idle-art" :src="skillArt[row.skill]" alt="" width="112" height="112" />
        <el-icon v-else class="idle-fallback" aria-hidden="true"><Timer /></el-icon>
        <span class="idle-caption">
          <strong>{{ row.name }}</strong>
          <small>{{ skillName(row.skill) }}</small>
        </span>
      </button>
    </div>

    <button v-else-if="!activity" type="button" class="hearth-primary" @click="$emit('select', 'WORK')">
      {{ $t('games.homestead.village.choose') }}
    </button>

    <article v-if="queueRows.length" class="idle-queue">
      <h3>{{ $t('games.homestead.queue.workTitle', { n: queueRows.length }) }}</h3>
      <ol class="idle-queue-list">
        <li
          v-for="(item, index) in queueRows"
          :key="item.index ?? index"
          :data-hs-item="!item.monster && !item.skill ? item.artCode : undefined"
        >
          <span class="idle-queue-order" aria-hidden="true">{{ index + 1 }}</span>
          <b class="idle-queue-name"><ReferenceIcon :code="item.artCode" :monster="item.monster" :skill="item.skill" />{{ item.name }}</b>
          <small v-if="item.loadoutName" class="idle-queue-loadout">
            {{ $t('games.homestead.gear.loadouts') }} · {{ item.loadoutName }}
          </small>
          <em class="idle-queue-meta">{{ queueText(item) }}</em>
        </li>
      </ol>
    </article>

    <section class="idle-visitor">
      <h3 class="idle-visitor-title">
        <span>{{ $t('games.homestead.quest.visitor') }}</span>
        <em>{{ $t('games.homestead.quest.visitorHint', { min: visitor.min, max: visitor.max }) }}</em>
      </h3>
      <div class="hs-visitor">
        <span v-for="gift in visitor.gift" :key="gift.item" class="hs-visitor-item" :data-hs-item="gift.item">
          <ReferenceIcon :code="gift.item" />{{ itemName(gift.item) }} ×{{ gift.qty }}
        </span>
        <button type="button" class="hs-mini is-main" :disabled="busy || visitor.claimed" @click="$emit('claim-visitor')">
          {{ visitor.claimed ? $t('games.homestead.quest.visitorClaimed') : $t('games.homestead.quest.visitorClaim') }}
        </button>
      </div>
    </section>

    <footer class="village-foot">
      <nav :aria-label="$t('games.homestead.workshop.yard')">
        <button type="button" @click="$emit('select', 'BAG')">
          <el-icon aria-hidden="true"><Handbag /></el-icon>{{ $t('games.homestead.tabBag') }}
        </button>
        <button type="button" @click="$emit('enter')">
          {{ $t('games.homestead.village.enter') }}<el-icon aria-hidden="true"><ArrowRight /></el-icon>
        </button>
      </nav>
    </footer>
  </section>
</template>

<script setup>
import YardLandmark from './YardLandmark.vue'
import { hasArt } from './yardLandmark'
import ReferenceIcon from './ReferenceIcon.vue'
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { ArrowRight, Handbag, Timer } from '@element-plus/icons-vue'
import { skillArt } from './skillArt.js'

const props = defineProps({
  sites: { type: Array, default: () => [] },
  choices: { type: Array, required: true },
  skillName: { type: Function, required: true },
  itemName: { type: Function, required: true },
  activity: Object,
  busy: Boolean,
  questInfo: Object,
  /** 排在工作位后面等待的队列项(队头就是上面那张「当前工作」卡) */
  queueRows: { type: Array, default: () => [] },
})
const landmarks = computed(() =>
  props.sites
    .filter((site) => site.group !== 'DECOR' && hasArt(site.code))
    .sort((a, b) => b.level - a.level)
    .slice(0, 3),
)
defineEmits(['site', 'prepare', 'select', 'enter', 'claim-visitor'])
const { t } = useI18n()
const visitor = computed(() => props.questInfo?.visitor || { min: 1, max: 3, claimed: true, gift: [] })
const status = computed(() => {
  if (props.activity) return t(props.activity.paused ? 'games.homestead.actionLack' : 'games.homestead.current')
  return t(props.choices.some((row) => row.state === 'READY') ? 'games.homestead.village.ready' : 'games.homestead.idle')
})
/** 队列项的进度文案:战斗按场、服务按件、挂机动作按次;不限次数显示「一直做」 */
function queueText(item) {
  if (!item?.times) return t('games.homestead.queue.endless')
  const key = item.battle ? 'battleProgress' : item.service ? 'serviceProgress' : 'progress'
  return t('games.homestead.queue.' + key, { done: item.done || 0, n: item.times })
}
</script>

<style scoped>
.village {
  flex: none;
  width: min(100%, 800px);
  margin: clamp(0px, 2cqh, 20px) auto 0;
  padding: clamp(6px, 2cqw, 20px);
  box-sizing: border-box;
  container-type: inline-size;
  color: var(--color-text);
}
.village button {
  font: inherit;
  color: inherit;
  cursor: pointer;
}
.village button:focus-visible {
  outline: 2px solid var(--gs-accent);
  outline-offset: -3px;
}
.village button:disabled {
  opacity: 0.55;
  cursor: default;
}
.idle-title,
.village-foot,
.village-foot nav,
.village-foot button,
.hearth-primary {
  display: flex;
  align-items: center;
}
.idle-title {
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}
.idle-title h2 {
  margin: 0;
  line-height: 1.25;
}
.idle-title h2 {
  font-size: clamp(20px, 3cqw, 27px);
}
.idle-status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.idle-status::before {
  content: '';
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: currentColor;
}
.idle-status.is-running {
  color: var(--color-green);
}
.idle-skills {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 6px;
  margin-bottom: 12px;
}
.idle-skills button {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 6px;
  padding: 4px 7px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-card);
  font-size: 14px;
}
.idle-caption {
  display: grid;
  gap: 2px;
  text-align: start;
  overflow-wrap: anywhere;
}
.idle-caption small {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.idle-art,
.village .idle-fallback {
  display: block;
  flex: none;
  width: clamp(44px, 8cqw, 54px);
  height: clamp(44px, 8cqw, 54px);
  object-fit: contain;
}
.village .idle-fallback {
  display: grid;
  place-items: center;
  font-size: 24px;
  color: var(--color-text-secondary);
}
.village .hearth-primary {
  flex: none;
  justify-content: center;
  gap: 5px;
  min-height: 44px;
  margin-inline-start: auto;
  padding: 6px 16px;
  border: 0;
  border-radius: 9px;
  background: var(--color-brand);
  color: var(--color-brand-text);
  font-weight: 700;
}
/* 队列里等待中的工作:当前工作卡下面只列「接下来」几件 */
.idle-queue {
  margin-top: 12px;
  padding: clamp(10px, 2.4cqw, 18px) clamp(12px, 3cqw, 22px);
  border: 1px solid var(--color-border);
  border-radius: 12px;
  background: var(--color-card);
}
.idle-queue h3 {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text-secondary);
}
.idle-queue-list {
  display: grid;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.idle-queue-list li {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
  font-size: clamp(13px, 2.4cqw, 15px);
}
.idle-queue-order {
  flex: none;
  display: grid;
  place-items: center;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--color-border);
  color: var(--color-text-secondary);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  align-self: center;
}
.idle-queue-name {
  font-weight: 600;
  overflow-wrap: anywhere;
}
.idle-queue-loadout {
  flex: none;
  color: var(--color-text-secondary);
  font-size: 12px;
}
.idle-queue-meta {
  flex: none;
  margin-inline-start: auto;
  font-style: normal;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.idle-visitor {
  margin-top: 12px;
}
.idle-visitor-title {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin: 0 0 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text-secondary);
}
.idle-visitor-title em {
  font-style: normal;
  font-size: 12px;
  color: var(--color-text-tertiary);
}
.village-foot {
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 0 8px;
  margin-top: 5px;
}
.village-foot nav {
  gap: 9px;
}
.village-foot button {
  min-height: 40px;
  padding: 3px;
  border: 0;
  background: transparent;
  gap: 5px;
  font-size: 13px;
}
@media (hover: hover) {
  .village .hearth-primary:hover:enabled {
    background: var(--color-brand-hover);
  }
  .idle-skills button:hover {
    border-color: var(--gs-accent);
  }
  .village-foot button:hover {
    text-decoration: underline;
  }
}
@container (max-width: 540px) {
  .idle-title {
    margin-bottom: 10px;
  }
  .idle-skills button {
    flex-direction: column;
    gap: 2px;
    padding: 4px 2px 6px;
    font-size: 12px;
  }
  .idle-caption {
    text-align: center;
  }
  .village .hearth-primary {
    padding-inline: 9px;
  }
}
</style>
