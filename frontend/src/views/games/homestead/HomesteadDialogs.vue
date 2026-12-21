<template>
  <!-- 离线结算:离开够久且有实际产出才弹,把补了多少、封顶没有、材料停在哪一步写清楚 -->
  <ActionDialog
    sheet
    :model-value="offlineOpen"
    @update:model-value="$emit('update:offlineOpen', $event)"
    :title="$t('games.homestead.offline.title')"
  >
    <div v-if="offlineInfo" class="hs-settle">
      <div class="hs-settle-row is-lead">
        <span class="hs-settle-icon" aria-hidden="true"
          ><el-icon><Timer /></el-icon
        ></span>
        <span class="hs-settle-label">{{ $t('games.homestead.offline.durationLabel') }}</span>
        <b class="hs-settle-value">{{ offlineTime }}</b>
      </div>
      <p class="hs-settle-note">
        {{ $t('games.homestead.offline.completions', { n: compact(offlineInfo.completions) }) }}
      </p>

      <template v-if="offlineItemRows.length">
        <h4 class="hs-settle-title">{{ $t('games.homestead.offline.itemsLabel') }}</h4>
        <ul class="hs-settle-list">
          <li v-for="row in offlineItemRows" :key="row.code" class="hs-settle-row" :data-hs-item="row.code">
            <span class="hs-settle-icon" aria-hidden="true">
              <MaterialIcon v-if="itemArt(row.code)" :code="row.code" />
              <GearIcon v-else-if="isTieredTool(row.code) || gearArtwork(row.code)" :code="row.code" />
              <el-icon v-else><Handbag /></el-icon>
            </span>
            <span class="hs-settle-name"
              >{{ row.name }}
              <small v-if="row.extraYield">{{ $t('games.homestead.offline.includedYield', { n: row.extraYield }) }}</small>
            </span>
            <b class="hs-settle-value">×{{ compact(row.qty) }}</b>
          </li>
        </ul>
      </template>

      <template v-if="offlineXpRows.length">
        <h4 class="hs-settle-title">{{ $t('games.homestead.offline.xpLabel') }}</h4>
        <ul class="hs-settle-list">
          <li v-for="row in offlineXpRows" :key="row.skill" class="hs-settle-row">
            <span class="hs-settle-icon" aria-hidden="true">
              <img v-if="skillArt[row.skill]" :src="skillArt[row.skill]" alt="" width="22" height="22" />
              <PlaceArt v-else-if="placeArt[row.skill]" :code="row.skill" :size="22" />
              <span v-else>{{ row.icon }}</span>
            </span>
            <span class="hs-settle-name">{{ row.name }}</span>
            <em v-if="row.levelUps > 0" class="hs-settle-up">
              {{ $t('games.homestead.offline.levels', { n: row.levelUps }) }}
            </em>
            <b class="hs-settle-value is-xp">+{{ compact(row.xp) }}</b>
          </li>
        </ul>
      </template>
    </div>
    <p v-if="offlineInfo && offlineInfo.capped" class="hs-dialog-note">{{ $t('games.homestead.offline.capped') }}</p>
    <p v-if="offlineInfo && offlineInfo.stopped" class="hs-dialog-note">{{ $t('games.homestead.offline.stopped') }}</p>
    <template #footer>
      <button type="button" class="hs-card-go" @click="$emit('update:offlineOpen', false)">{{ $t('games.homestead.offline.ack') }}</button>
    </template>
  </ActionDialog>

  <!-- 探险手记:一趟跑完由服务端落库的报告,逐事件写清判定分与到手的东西 -->
  <ActionDialog
    sheet
    :model-value="reportOpen"
    @update:model-value="$emit('update:reportOpen', $event)"
    :title="$t('games.homestead.explore.reportTitle')"
  >
    <template v-if="reportInfo">
      <div class="trip-summary">
        <PlaceArt v-if="reportInfo.region" :code="reportInfo.region" :size="32" />
        <strong>{{ reportName }}</strong>
        <b>{{ $t('games.homestead.explore.reportPointGain', { n: reportInfo.points }) }}</b>
      </div>
      <p v-for="name in reportBlueprints" :key="name" class="pattern-found">{{ $t('games.homestead.remake.learnedPattern', { name }) }}</p>
      <ul v-if="reportItems.length || reportGear.length" class="trip-rewards">
        <li v-for="row in reportItems" :key="row.code" :data-hs-item="row.code">
          <MaterialIcon v-if="itemArt(row.code)" :code="row.code" />
          <el-icon v-else aria-hidden="true"><Handbag /></el-icon>
          <span>{{ row.name }}</span>
          <b>×{{ compact(row.qty) }}</b>
        </li>
        <li v-for="(row, i) in reportGear" :key="'g' + i" class="wide" :data-hs-item="row.code">
          <GearIcon :code="row.code" />
          <span>
            {{ $t('games.homestead.explore.reportGear', { name: row.name, q: row.quality }) }}
            <small v-if="row.affixText">{{ row.affixText }}</small>
          </span>
        </li>
      </ul>
      <details v-if="reportSteps.length" class="trip-details">
        <summary>
          {{ $t('games.homestead.explore.historyPassed', { p: reportSteps.filter((step) => step.passed).length, n: reportSteps.length }) }}
          · {{ $t('games.homestead.gear.powerShort', { n: reportInfo.power }) }}
          <span>{{ $t('games.homestead.workCard.showDetails') }}</span>
        </summary>
        <ol class="hs-report">
          <li v-for="step in reportSteps" :key="step.index" class="hs-report-step" :class="{ 'is-pass': step.passed }">
            <div class="hs-report-head">
              <b>{{ step.label }}</b>
              <em>{{ $t('games.homestead.explore.scoreLine', { s: step.score, d: step.difficulty }) }}</em>
              <span class="hs-report-tag">{{
                step.passed ? $t('games.homestead.explore.passed') : $t('games.homestead.explore.failed')
              }}</span>
            </div>
            <p v-if="step.gainText" class="hs-report-gain">{{ step.gainText }}</p>
          </li>
        </ol>
      </details>
    </template>
    <template #footer>
      <button type="button" class="hs-card-go" @click="$emit('update:reportOpen', false)">{{ $t('common.close') }}</button>
    </template>
  </ActionDialog>

  <!-- 兑换结果由服务器直接入账。 -->
  <ActionDialog
    sheet
    :model-value="openedOpen"
    @update:model-value="$emit('update:openedOpen', $event)"
    :title="$t('games.homestead.explore.openedTitle')"
  >
    <ul v-if="openedRows.length" class="trip-rewards">
      <li v-for="row in openedRows" :key="row.key" :class="{ wide: row.gear }" :data-hs-item="row.gear || row.item || undefined">
        <GearIcon v-if="row.gear" :code="row.gear" />
        <MaterialIcon v-else-if="row.item && itemArt(row.item)" :code="row.item" />
        <el-icon v-else aria-hidden="true"><Handbag /></el-icon>
        <span>{{ row.text }}</span>
      </li>
    </ul>
    <p v-else class="hs-dialog-note">{{ $t('games.homestead.explore.openedEmpty') }}</p>
    <template #footer>
      <button type="button" class="hs-card-go" @click="$emit('update:openedOpen', false)">{{ $t('common.close') }}</button>
    </template>
  </ActionDialog>
</template>

<script setup>
import { Handbag, Timer } from '@element-plus/icons-vue'
import ActionDialog from './ActionDialog.vue'
import GearIcon from './GearIcon.vue'
import { isTieredTool } from './ToolArt'
import MaterialIcon from './MaterialIcon.vue'
import PlaceArt from './PlaceArt.vue'
import { gearArtwork } from './gearArt'
import { itemArt } from './productionArt'
import { placeArt } from './placeArt'
import { skillArt } from './skillArt'

// 页面级弹窗共用游戏内的浮层，全屏和普通窗口使用同一套配色。
// 开关状态由页面持有(update:* 事件写回),弹窗只负责展示。
defineEmits(['update:offlineOpen', 'update:reportOpen', 'update:openedOpen'])
defineProps({
  compact: null,
  offlineInfo: null,
  offlineItemRows: null,
  offlineOpen: null,
  offlineTime: null,
  offlineXpRows: null,
  openedOpen: null,
  openedRows: null,
  reportGear: null,
  reportBlueprints: Array,
  reportInfo: null,
  reportItems: null,
  reportName: null,
  reportOpen: null,
  reportSteps: null,
})
</script>

<style scoped>
.trip-summary,
.trip-rewards li {
  display: flex;
  align-items: center;
  gap: 8px;
  overflow-wrap: anywhere;
}
.trip-summary {
  font-size: 15px;
}
.trip-summary b,
.trip-rewards b {
  margin-left: auto;
  color: var(--gs-accent);
  font-variant-numeric: tabular-nums;
  flex: none;
}
.pattern-found {
  margin: 8px 0;
  color: var(--gs-accent);
}
.trip-rewards {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px;
  list-style: none;
  margin: 10px 0 0;
  padding: 0;
  font-size: 13px;
}
.trip-rewards li {
  background: var(--hs-tone);
  padding: 8px;
  border-radius: 9px;
}
.trip-rewards .wide,
.trip-rewards li:only-child {
  grid-column: 1/-1;
}
.trip-rewards small {
  display: block;
  margin-top: 3px;
  color: var(--color-text-secondary);
}
.trip-details {
  border-top: 1px solid var(--hs-line);
  margin-top: 12px;
}
.trip-details summary {
  padding: 12px 0 4px;
  font-size: 13px;
  cursor: pointer;
  color: var(--color-text-secondary);
}
.trip-details summary span {
  color: var(--gs-accent);
  float: right;
}
.trip-details .hs-report {
  margin-top: 8px;
}
.trip-details .hs-report-gain,
.trip-details .hs-report-tag,
.trip-details .hs-report-head em {
  font-size: 12px;
}
@media (max-width: 339px) {
  .trip-rewards {
    grid-template-columns: 1fr;
  }
}
.hs-settle-icon {
  --hs-material-size: 22px;
}
.hs-settle-icon .gear-icon {
  font-size: 19px;
}
html.ht-mode .hs-settle-icon {
  display: none;
}
</style>
