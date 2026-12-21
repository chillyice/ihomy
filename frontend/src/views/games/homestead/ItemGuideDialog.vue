<template>
  <el-dialog
    :model-value="!!guide"
    class="dialog-md"
    modal-class="hs-guide-overlay"
    :title="guide?.name"
    append-to="#homestead-action-layer"
    @update:model-value="$emit('dismiss')"
  >
    <template v-if="guide">
      <button v-if="canBack" type="button" class="hs-mini" @click="$emit('back')">
        ← {{ $t('games.homestead.materialsPlan.prevGuide') }}
      </button>
      <p class="hs-guide-head">
        <span class="hs-guide-icon" aria-hidden="true">
          <GearIcon v-if="guide.category === 'TOOL' || gearArtwork(guide.code)" :code="guide.code" :fallback="guide.icon" />
          <MaterialIcon v-else-if="itemArt(guide.code)" :code="guide.code" />
          <span v-else class="hs-guide-glyph">{{ guide.icon }}</span>
        </span>
        <span class="hs-guide-kind">{{ $t('games.homestead.category.' + guide.category) }}</span>
        <span v-if="guide.owned" class="hs-guide-owned">{{ guide.owned }}</span>
      </p>
      <ToolGallery v-if="guide.category === 'TOOL'" :code="guide.code" />
      <p v-if="guide.desc" class="hs-guide-desc">{{ guide.desc }}</p>
      <dl v-if="guide.meta?.length" class="hs-guide-meta">
        <div v-for="row in guide.meta" :key="row.label">
          <dt>{{ row.label }}</dt>
          <dd>{{ row.value }}</dd>
        </div>
      </dl>
      <template v-if="guide.stats?.length">
        <h3 class="hs-guide-title">{{ $t('games.homestead.codex.stats') }}</h3>
        <ul class="hs-guide-list">
          <li v-for="line in guide.stats" :key="line.code || line">
            <StatIcon v-if="line.code" :code="line.code" :size="16" /> {{ line.text ?? line }}
          </li>
        </ul>
      </template>
      <template v-for="group in ['sources', 'uses']" :key="group">
        <template v-if="guide[group].length">
          <h3 class="hs-guide-title">{{ $t('games.homestead.guide.' + group) }}</h3>
          <ul class="hs-guide-list">
            <li v-for="line in expanded[group] ? guide[group] : guide[group].slice(0, 4)" :key="line.text">
              <button
                v-if="line.target"
                type="button"
                class="hs-guide-link"
                :title="$t('games.homestead.guide.jumpHint')"
                @click="$emit('jump', line.target)"
              >
                <ReferenceIcon
                  :code="line.target.output || line.target.item || line.target.focus || line.target.code"
                  :skill="line.target.code || line.target.skill"
                  :monster="line.target.monster"
                  :size="18"
                />{{ line.text }}<span class="hs-guide-arrow" aria-hidden="true">›</span>
              </button>
              <span v-else>{{ line.text }}</span>
            </li>
          </ul>
          <button
            v-if="guide[group].length > 4"
            type="button"
            class="hs-mini"
            :aria-expanded="!!expanded[group]"
            @click="expanded[group] = !expanded[group]"
          >
            {{ expanded[group] ? $t('games.homestead.codex.less') : $t('games.homestead.codex.more', { n: guide[group].length - 4 }) }}
          </button>
        </template>
      </template>
      <template v-if="guide.related?.length">
        <h3 class="hs-guide-title">{{ $t('games.homestead.guide.related') }}</h3>
        <div v-for="group in guide.related" :key="group.label" class="hs-guide-related">
          <p class="hs-guide-related-label">{{ group.label }}</p>
          <div class="hs-recipe-line">
            <button v-for="row in group.rows" :key="row.code" type="button" class="hs-mini" @click="$emit('inspect', row.code)">
              <ReferenceIcon :code="row.code" />{{ row.name }}<template v-if="row.qty"> ×{{ row.qty }}</template>
            </button>
          </div>
        </div>
      </template>
      <div v-if="hasChain" class="hs-guide-chain">
        <button type="button" class="hs-mini" @click="$emit('chain', guide.code)">
          {{ $t('games.homestead.chain.open') }}
        </button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup>
import ReferenceIcon from './ReferenceIcon.vue'
import { ref, watch } from 'vue'
import GearIcon from './GearIcon.vue'
import StatIcon from './StatIcon.vue'
import MaterialIcon from './MaterialIcon.vue'
import { gearArtwork } from './gearArt'
import { itemArt } from './productionArt'
import ToolGallery from './ToolGallery.vue'

const props = defineProps({ guide: Object, hasChain: Boolean, canBack: Boolean })
const expanded = ref({})
watch(
  () => props.guide?.code,
  () => {
    expanded.value = {}
  },
)
defineEmits(['dismiss', 'jump', 'inspect', 'chain', 'back'])
</script>

<style>
/* 和工作弹窗共用全屏挂载点。全站遮罩固定在同一层，图鉴只上移一层，仍低于确认框。 */
.el-overlay.hs-guide-overlay {
  z-index: calc(var(--z-overlay) + 1) !important;
}
/* 物品详情:抬头一行品类/英文名/持有,元信息小卡,来源与用途可点着跳转 */
.hs-guide-desc {
  margin: 0 0 10px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--color-text-secondary);
}
.hs-guide-title {
  margin: 12px 0 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text);
}
.hs-guide-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin: 0 0 8px;
}
/* 详情抬头的大图标:装备/工具用拼贴图,物品用材料图,都没有时退回品类符号 */
.hs-guide-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  width: 44px;
  height: 44px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: var(--color-card-2);
  --hs-material-size: 34px;
  font-size: 26px;
  line-height: 1;
}
.hs-guide-icon .hs-material-icon {
  --hs-material-size: 34px;
}
.hs-guide-glyph {
  font-size: 24px;
}
.hs-guide-kind {
  padding: 1px 8px;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.hs-guide-owned {
  margin-left: auto;
  font-size: 12px;
  color: var(--gs-accent);
}
.hs-guide-meta {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(110px, 1fr));
  gap: 8px;
  margin: 0 0 10px;
}
.hs-guide-meta div {
  padding: 6px 10px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
}
.hs-guide-meta dt {
  font-size: 11px;
  color: var(--color-text-tertiary);
}
.hs-guide-meta dd {
  margin: 2px 0 0;
  font-size: 13px;
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
}
.hs-guide-list {
  display: grid;
  gap: 4px;
  margin: 0 0 10px;
  padding-left: 16px;
}
.hs-guide-link {
  padding: 0;
  border: 0;
  border-bottom: 1px dashed currentColor;
  background: none;
  font: inherit;
  text-align: left;
  color: var(--gs-accent);
  cursor: pointer;
}
.hs-guide-link:hover {
  border-bottom-style: solid;
}
.hs-guide-arrow {
  margin-left: 2px;
}
.hs-guide-related {
  margin: 0 0 8px;
}
.hs-guide-related-label {
  margin: 0 0 4px;
  font-size: 12px;
  color: var(--color-text-tertiary);
}
.hs-guide-chain {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed var(--hs-line-soft);
}
</style>
