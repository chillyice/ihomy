<template>
  <!-- 离线结算:离开够久且有实际产出才弹,把补了多少、封顶没有、材料停在哪一步写清楚 -->
  <el-dialog
    :model-value="offlineOpen"
    @update:model-value="$emit('update:offlineOpen', $event)"
    class="dialog-sm hs-dialog"
    :append-to-body="!isFullscreen"
    :title="$t('games.homestead.offline.title')"
    :lock-scroll="false"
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
          <li v-for="row in offlineItemRows" :key="row.code" class="hs-settle-row">
            <span class="hs-settle-icon" aria-hidden="true">
              <MaterialIcon v-if="itemArt(row.code)" :code="row.code" />
              <GearIcon v-else-if="isTieredTool(row.code) || gearArt.has(row.code)" :code="row.code" />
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
      <el-button type="primary" @click="$emit('update:offlineOpen', false)">{{ $t('games.homestead.offline.ack') }}</el-button>
    </template>
  </el-dialog>

  <!-- 探险手记:一趟跑完由服务端落库的报告,逐事件写清判定分与到手的东西 -->
  <el-dialog
    :model-value="reportOpen"
    @update:model-value="$emit('update:reportOpen', $event)"
    class="dialog-md hs-dialog"
    :append-to-body="!isFullscreen"
    :title="$t('games.homestead.explore.reportTitle')"
    :lock-scroll="false"
  >
    <template v-if="reportInfo">
      <p class="hs-dialog-lead">
        {{
          $t('games.homestead.explore.reportLead', {
            name: reportName,
            p: reportInfo.power,
            n: reportSteps.length,
          })
        }}
      </p>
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
      <p class="hs-dialog-note">{{ $t('games.homestead.explore.reportPoints', { n: reportInfo.points }) }}</p>
      <p v-for="name in reportBlueprints" :key="name" class="hs-report-gain">{{ $t('games.homestead.remake.learnedPattern', { name }) }}</p>
      <ul v-if="reportItems.length" class="hs-offline-list">
        <li v-for="row in reportItems" :key="row.code">
          {{ $t('games.homestead.explore.reportItem', { name: row.name, n: row.qty }) }}
        </li>
      </ul>
      <ul v-if="reportGear.length" class="hs-offline-list">
        <li v-for="(row, i) in reportGear" :key="'g' + i">
          {{ $t('games.homestead.explore.reportGear', { name: row.name, q: row.quality }) }}
          <em v-if="row.affixText" class="hs-report-affix">{{ row.affixText }}</em>
        </li>
      </ul>
    </template>
    <template #footer>
      <el-button type="primary" @click="$emit('update:reportOpen', false)">{{ $t('games.homestead.explore.ack') }}</el-button>
    </template>
  </el-dialog>

  <!-- 开箱结果:宝箱与直接兑换都在这里亮底 -->
  <el-dialog
    :model-value="openedOpen"
    @update:model-value="$emit('update:openedOpen', $event)"
    class="dialog-sm hs-dialog"
    :append-to-body="!isFullscreen"
    :title="$t('games.homestead.explore.openedTitle')"
    :lock-scroll="false"
  >
    <ul v-if="openedRows.length" class="hs-offline-list">
      <li v-for="row in openedRows" :key="row.key">{{ row.text }}</li>
    </ul>
    <p v-else class="hs-dialog-note">{{ $t('games.homestead.explore.openedEmpty') }}</p>
    <template #footer>
      <el-button type="primary" @click="$emit('update:openedOpen', false)">{{ $t('games.homestead.explore.ack') }}</el-button>
    </template>
  </el-dialog>

  <!-- 家庭小院指数榜:指数全在服务端算,这里只展示 -->
</template>

<script setup>
import { Handbag, Timer } from '@element-plus/icons-vue'
import GearIcon from './GearIcon.vue'
import { isTieredTool } from './ToolArt'
import MaterialIcon from './MaterialIcon.vue'
import PlaceArt from './PlaceArt.vue'
import { gearArt } from './gearArt'
import { itemArt } from './productionArt'
import { placeArt } from './placeArt'
import { skillArt } from './skillArt'

// 页面级弹窗:离线结算 / 探险手记 / 开箱结果 / 家庭小院指数榜。
// 开关状态由页面持有(update:* 事件写回),弹窗只负责展示。
defineEmits(['update:offlineOpen', 'update:reportOpen', 'update:openedOpen'])
defineProps({
  compact: null,
  index: null,
  isFullscreen: null,
  loading: null,
  offlineInfo: null,
  offlineItemRows: null,
  offlineOpen: null,
  offlineTime: null,
  offlineXpRows: null,
  openedOpen: null,
  openedRows: null,
  points: null,
  power: null,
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
