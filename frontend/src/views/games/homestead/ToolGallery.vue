<template>
  <section v-if="isTieredTool(code)" class="tool-gallery" :aria-label="t('compare')">
    <div class="tool-pair">
      <figure v-for="(n, i) in [tier, preview]" :key="i">
        <small>{{ i ? t('preview') : t('now') }} · T{{ n }}</small>
        <ToolArt :code="code" :tier="n" :crowned="!i && crowned" />
        <figcaption :aria-live="i ? 'polite' : undefined">
          {{ label(n) }}<template v-if="!i && crowned"> · {{ $t('games.homestead.gear.crowned') }}</template>
        </figcaption>
      </figure>
    </div>
    <div role="group" :aria-label="t('compare')" class="tool-stages">
      <button
        v-for="n in max + 1"
        :key="n"
        type="button"
        :title="stageLabel(n - 1)"
        :aria-label="stageLabel(n - 1)"
        :aria-pressed="n - 1 === preview"
        :class="{ 'is-current': n - 1 === tier }"
        :disabled="n - 1 === tier"
        @click="picked = n - 1"
      >
        {{ n - 1 }}
      </button>
    </div>
    <span v-if="crafting && tier < max && preview !== tier + 1" class="tool-milestone">{{
      t('target', { n: tier + 1, name: label(tier + 1) })
    }}</span>
    <span v-else-if="milestone" class="tool-milestone">
      {{ t('unlock', { n: milestone.tier }) }} · {{ milestone.names.map((key) => $t(key)).join(' · ') }}
    </span>
  </section>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import ToolArt, { isTieredTool } from './ToolArt'
import { useToolGrowth } from './toolGrowth'

const props = defineProps({ code: String, tier: Number, crafting: Boolean })
const { locale, t } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      compare: '工具各阶外观对照',
      preview: '外观预览',
      now: '当前',
      sketch: '未制作',
      unlock: 'T{n} 新增效果',
      target: '本次制作 · T{n} {name}',
    },
    en: {
      compare: 'Compare tool tiers',
      preview: 'Preview',
      now: 'Current',
      sketch: 'Uncrafted',
      unlock: 'New at T{n}',
      target: 'Crafting target · T{n} {name}',
    },
  },
})
const { tool, tier, crowned } = useToolGrowth(props)
const max = computed(() => tool.value?.steps?.length || 9)
const picked = ref(null)
// 始终保留左栏实物。右栏只是看图，绝不写回配方和制作阶数。
const preview = computed(() => picked.value ?? (tier.value < max.value ? tier.value + 1 : tier.value - 1))
watch([() => props.code, tier], () => {
  picked.value = null
})
function label(n) {
  if (!n) return t('sketch')
  const row = tool.value
  const en = locale.value.startsWith('en')
  return (en ? row?.namesEn : row?.names)?.[n - 1] || (en ? row?.nameEn : row?.name) || 'T' + n
}
const stageLabel = (n) => (n === tier.value ? t('now') : t('preview')) + ' · T' + n + ' · ' + label(n)
// 只给出内容表实际增加的效果门类，倍率和强化仍由详情的原有口径展示。
const milestone = computed(() => {
  const effects = tool.value?.effects || []
  const future = effects.filter((effect) => effect.minTier > tier.value)
  const stage = effects.some((effect) => effect.minTier === preview.value)
    ? preview.value
    : future.length
      ? Math.min(...future.map((effect) => effect.minTier))
      : null
  const names = effects.filter((effect) => effect.minTier === stage).map((effect) => 'games.homestead.bonus.' + effect.kind.toLowerCase())
  return names.length ? { tier: stage, names } : null
})
</script>
<style scoped>
.tool-gallery {
  display: grid;
  min-width: 0;
  gap: 8px;
  margin: 8px 0 12px;
  padding: 10px;
  border: 1px solid var(--hs-line);
  border-radius: var(--hs-radius);
  background: var(--hs-grain), var(--hs-paper);
  color: var(--color-text);
  container-type: inline-size;
}
.tool-pair {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  text-align: center;
}
.tool-pair figure {
  display: grid;
  grid-template-rows: auto auto 1fr;
  justify-items: center;
  gap: 4px;
  margin: 0;
  padding: 0 6px;
  overflow-wrap: anywhere;
  font-size: 13px;
  font-weight: 650;
}
.tool-pair figure + figure {
  border-inline-start: 1px dashed var(--hs-line);
}
.tool-pair .tool-sprite {
  display: block;
  width: min(90px, 75%);
  aspect-ratio: 1;
  background: radial-gradient(circle, color-mix(in srgb, var(--color-brand) 15%, transparent), transparent 72%);
}
.tool-pair small,
.tool-milestone {
  font-size: 12px;
  color: var(--hs-wood-ink);
  text-align: center;
}
.tool-stages {
  display: grid;
  grid-template-columns: repeat(10, minmax(0, 1fr));
  gap: 4px;
}
.tool-stages button {
  min-width: 0;
  min-height: 32px;
  padding: 2px;
  border: 1px solid var(--hs-line);
  background: var(--color-card);
  color: var(--color-text);
  font-size: 13px;
  font-weight: 650;
  border-radius: 7px;
  cursor: pointer;
}
.tool-stages button.is-current {
  background: var(--hs-wood);
  color: var(--hs-wood-ink);
  box-shadow: var(--hs-inset);
  cursor: default;
}
.tool-stages button[aria-pressed='true'] {
  background: var(--color-brand);
  color: var(--color-brand-text);
  box-shadow: var(--hs-press);
}
.tool-stages button:focus-visible,
.tool-stages button:hover:enabled {
  outline: 2px solid var(--color-brand);
  outline-offset: 1px;
}
@container (max-width:325px) {
  .tool-stages {
    grid-template-columns: repeat(5, minmax(0, 1fr));
  }
}
html.ht-mode .tool-pair .tool-sprite {
  display: none;
}
</style>
