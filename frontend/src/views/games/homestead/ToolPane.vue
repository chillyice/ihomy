<template>
  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.tools') }}</span>
    <em>{{ $t('games.homestead.toolHint') }}</em>
  </h2>
  <div class="hs-tools">
    <article v-for="tool in toolRows" :key="tool.code" class="hs-tool" :class="{ 'is-maxed': tool.maxed }">
      <div class="hs-tool-head">
        <span class="hs-tool-name">{{ tool.name }}</span>
        <b class="hs-tool-tier">
          {{ tool.maxed ? $t('games.homestead.toolMaxed') : $t('games.homestead.toolTier', { n: tool.tier, max: tool.max }) }}
        </b>
        <b v-if="tool.crowned" class="hs-tool-crown">{{ $t('games.homestead.gear.crowned') }}</b>
      </div>
      <p class="hs-tool-sub">{{ tool.subText }}</p>
      <i class="hs-steps"><b v-for="step in tool.max" :key="step" :class="{ 'is-on': step <= tool.tier }"></b></i>
      <p v-if="tool.effectText" class="hs-tool-effect">{{ tool.effectText }}</p>
      <!-- 工具强化:与装备同一张曲线表,按本门场地等级修正成功率 -->
      <div v-if="tool.tier > 0" class="hs-tool-enhance">
        <span class="hs-tool-cost">
          {{ $t('games.homestead.enhance.level', { n: tool.enhance, max: tool.maxEnhance }) }}
          <em v-if="tool.wornText"> · {{ tool.wornText }}</em>
          <em v-else-if="tool.rateText"> · {{ tool.rateText }}</em>
        </span>
        <span class="hs-tool-acts">
          <button type="button" class="hs-mini" :disabled="busy || !tool.canEnhance" :title="tool.rateText" @click="enhanceToolRow(tool)">
            {{ $t('games.homestead.gear.enhance') }}
          </button>
          <button
            v-if="tool.canEnhance && tool.enhanceRate > 0 && tool.enhanceRate < 10000"
            type="button"
            class="hs-mini"
            :class="{ 'is-charm': isCharm('TOOL:' + tool.code) }"
            :disabled="busy || !charmQty"
            :title="$t('games.homestead.enhance.charmHint', { n: charmQty })"
            :aria-pressed="isCharm('TOOL:' + tool.code)"
            @click="toggleCharm('TOOL:' + tool.code)"
          >
            {{ $t('games.homestead.enhance.charm', { n: charmQty }) }}
          </button>
          <button
            v-if="tool.wornDown > 0"
            type="button"
            class="hs-mini"
            :disabled="busy || !tool.canRepair"
            :title="tool.repairHint"
            @click="repairTool(tool)"
          >
            {{ $t('games.homestead.enhance.repair') }}
          </button>
        </span>
      </div>
      <!-- 加冕:满阶后一次性投入,永久提速 2% 且磨损阈值翻倍;不加冕也能正常玩 -->
      <div v-if="tool.canCrown" class="hs-tool-foot hs-tool-crown-row">
        <span class="hs-tool-cost">{{ crownToolCostText }}</span>
        <button type="button" class="hs-mini" :disabled="busy || !tool.crownOk" @click="crownTool(tool)">
          {{ $t('games.homestead.gear.crownTool') }}
        </button>
      </div>
      <div class="hs-tool-foot">
        <span class="hs-tool-cost">
          {{ tool.costText }}
          <em v-if="tool.lackText">{{ $t('games.homestead.costLack', { list: tool.lackText }) }}</em>
          <em v-else-if="!tool.levelOk">{{ $t('games.homestead.toolRequireLevel', { n: tool.requireLevel }) }}</em>
        </span>
        <button type="button" class="hs-mini is-main" :disabled="busy || !tool.ok" @click="craftTool(tool.code)">
          {{
            tool.maxed
              ? $t('games.homestead.toolMaxed')
              : tool.tier > 0
                ? $t('games.homestead.toolUpgrade')
                : $t('games.homestead.toolCraft')
          }}
        </button>
      </div>
    </article>
  </div>
</template>

<script setup>
// 工具页:17 件工具按技能一技能一件,强化/修复/加冕都在行内完成。

defineProps({
  busy: null,
  charmQty: null,
  craftTool: null,
  crownTool: null,
  crownToolCostText: null,
  enhanceToolRow: null,
  isCharm: null,
  pane: null,
  repairTool: null,
  toggleCharm: null,
  toolRows: null,
})
</script>
