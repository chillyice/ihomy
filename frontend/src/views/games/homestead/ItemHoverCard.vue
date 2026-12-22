<template>
  <div v-if="guide" ref="card" class="hs-hover-card" role="tooltip" :style="style">
    <p class="hs-hover-head">
      <span class="hs-hover-icon" aria-hidden="true">
        <GearIcon v-if="guide.category === 'TOOL' || gearArtwork(guide.code)" :code="guide.code" :fallback="guide.icon" />
        <MaterialIcon v-else-if="itemArt(guide.code)" :code="guide.code" />
        <span v-else class="hs-hover-glyph">{{ guide.icon }}</span>
      </span>
      <span class="hs-hover-title">
        <strong>{{ guide.name }}</strong>
        <span class="hs-hover-sub">
          <span class="hs-hover-kind">{{
            $t('games.homestead.' + (['CHEST', 'CURRENCY'].includes(guide.kind) ? 'bagSection.' : 'category.') + guide.category)
          }}</span>
          <span v-if="guide.owned" class="hs-hover-owned">{{ guide.owned }}</span>
        </span>
      </span>
    </p>
    <p v-if="guide.source" class="hs-hover-source">
      <i>{{ $t('games.homestead.bagWallet.source') }}</i
      >{{ guide.source }}
    </p>
    <p v-if="guide.desc" class="hs-hover-desc">{{ guide.desc }}</p>
    <div v-if="guide.meta?.length" class="hs-hover-meta">
      <span v-for="row in guide.meta" :key="row.label"
        ><i>{{ row.label }}</i
        >{{ row.value }}</span
      >
    </div>
    <ul v-if="stats.length" class="hs-hover-stats">
      <li v-for="(line, i) in stats" :key="line.code || i">
        <StatIcon v-if="line.code" :code="line.code" :size="15" />
        <span>{{ statLineText(line) }}</span>
      </li>
    </ul>
  </div>
</template>

<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import GearIcon from './GearIcon.vue'
import MaterialIcon from './MaterialIcon.vue'
import StatIcon from './StatIcon.vue'
import { gearArtwork } from './gearArt'
import { itemArt } from './productionArt'
import { hoverCardPlacement, hoverStatsOf, statLineText } from './itemHover'

const props = defineProps({ guide: Object, anchor: Object })
const card = ref(null)
const pos = ref(null)
const stats = computed(() => hoverStatsOf(props.guide))
const style = computed(() => (pos.value ? { left: pos.value.left + 'px', top: pos.value.top + 'px' } : { left: '-9999px', top: '-9999px' }))

function update() {
  const el = card.value
  if (!el || !props.anchor) return
  pos.value = hoverCardPlacement(
    props.anchor,
    { width: el.offsetWidth, height: el.offsetHeight },
    { width: window.innerWidth, height: window.innerHeight },
  )
}

watch(
  () => [props.guide?.code, props.anchor],
  () => {
    nextTick(update)
  },
  { immediate: true, flush: 'post' },
)
</script>

<style scoped>
/* 悬停浮卡:只读主要信息(图标/名称/品类/持有/描述/品阶/效果),不拦截指针,点击详情仍走弹窗 */
.hs-hover-card {
  position: fixed;
  z-index: var(--z-popup);
  box-sizing: border-box;
  width: 276px;
  max-width: calc(100vw - 16px);
  padding: 11px 12px;
  border: 1px solid var(--hs-line);
  border-radius: var(--hs-radius);
  background: var(--hs-paper);
  color: var(--color-text);
  box-shadow: var(--hs-lift);
  font-size: 12px;
  line-height: 1.5;
  pointer-events: none;
}
.hs-hover-head {
  display: flex;
  align-items: center;
  gap: 9px;
  margin: 0 0 7px;
}
.hs-hover-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  width: 38px;
  height: 38px;
  border: 1px solid var(--color-border);
  border-radius: 9px;
  background: var(--color-card-2);
  --hs-material-size: 30px;
  font-size: 22px;
  line-height: 1;
}
.hs-hover-icon .hs-material-icon {
  --hs-material-size: 30px;
}
.hs-hover-glyph {
  font-size: 21px;
}
.hs-hover-title {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1 1 auto;
}
.hs-hover-title strong {
  font-size: 14px;
  font-weight: 700;
  line-height: 1.35;
  overflow-wrap: anywhere;
}
.hs-hover-sub {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.hs-hover-kind {
  padding: 1px 7px;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  color: var(--color-text-secondary);
  font-size: 11px;
  line-height: 1.4;
}
.hs-hover-owned {
  color: var(--gs-accent);
  font-size: 11px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.hs-hover-source {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin: 0 0 6px;
  padding: 5px 7px;
  border-radius: 7px;
  background: var(--hs-tone, var(--color-card-2));
  color: var(--color-text);
  line-height: 1.45;
}
.hs-hover-source i {
  flex: 0 0 auto;
  padding: 0 5px;
  border-radius: 5px;
  background: rgba(var(--color-card-rgb), 0.72);
  color: var(--color-text-tertiary);
  font-size: 11px;
  font-style: normal;
}
.hs-hover-desc {
  display: -webkit-box;
  margin: 0 0 7px;
  overflow: hidden;
  color: var(--color-text-secondary);
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
}
.hs-hover-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 5px;
  margin: 0 0 7px;
}
.hs-hover-meta span {
  display: inline-flex;
  align-items: baseline;
  gap: 4px;
  padding: 2px 7px;
  border-radius: 6px;
  background: var(--hs-tone, var(--color-card-2));
  font-size: 11px;
  color: var(--color-text);
}
.hs-hover-meta i {
  font-style: normal;
  color: var(--color-text-tertiary);
}
.hs-hover-stats {
  display: grid;
  gap: 3px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.hs-hover-stats li {
  display: flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  color: var(--color-text);
}
.hs-hover-stats span {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
