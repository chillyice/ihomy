<template>
  <!-- 离线结算:离开够久且有实际产出才弹,把补了多少、封顶没有、材料停在哪一步写清楚 -->
  <el-dialog
    :model-value="offlineOpen"
    @update:model-value="$emit('update:offlineOpen', $event)"
    class="dialog-sm"
    :append-to-body="!isFullscreen"
    :title="$t('games.homestead.offline.title')"
    :lock-scroll="false"
  >
    <!-- 明细自上而下:离线时长 → 收集物品 → 各工作经验;行首方块是图标位,后续换真图标,先放符号/技能图标占位 -->
    <div v-if="offlineInfo" class="hs-settle">
      <div class="hs-settle-row is-lead">
        <span class="hs-settle-icon" aria-hidden="true">⏱</span>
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
            <span class="hs-settle-icon" aria-hidden="true">🎒</span>
            <span class="hs-settle-name">{{ row.name }}</span>
            <b class="hs-settle-value">×{{ compact(row.qty) }}</b>
          </li>
        </ul>
      </template>

      <template v-if="offlineXpRows.length">
        <h4 class="hs-settle-title">{{ $t('games.homestead.offline.xpLabel') }}</h4>
        <ul class="hs-settle-list">
          <li v-for="row in offlineXpRows" :key="row.skill" class="hs-settle-row">
            <span class="hs-settle-icon" aria-hidden="true">{{ row.icon }}</span>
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
    class="dialog-md"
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
    class="dialog-sm"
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
  <el-dialog
    :model-value="rankOpen"
    @update:model-value="$emit('update:rankOpen', $event)"
    class="dialog-sm"
    :append-to-body="!isFullscreen"
    :title="$t('games.homestead.ranking.title')"
    :lock-scroll="false"
  >
    <p class="hs-dialog-note">{{ $t('games.homestead.ranking.hint') }}</p>
    <div v-if="rankLoading" class="hs-rank-loading"><el-skeleton :rows="4" animated /></div>
    <p v-else-if="rankFailed" class="hs-dialog-note is-warn">{{ $t('games.homestead.ranking.failed') }}</p>
    <p v-else-if="!rankRows.length" class="hs-dialog-note">{{ $t('games.homestead.ranking.empty') }}</p>
    <ol v-else class="hs-rank">
      <li v-for="(row, i) in rankRows" :key="row.userId" class="hs-rank-row" :class="{ 'is-me': row.isMe }">
        <span class="hs-rank-no">{{ row.rank || i + 1 }}</span>
        <span class="hs-rank-name">
          {{ row.name }}
          <em v-if="row.isMe">{{ $t('games.homestead.ranking.me') }}</em>
        </span>
        <b class="hs-rank-score">{{ compact(row.score) }}</b>
      </li>
    </ol>
    <template #footer>
      <el-button :loading="rankLoading" @click="openRanking">{{ $t('games.homestead.ranking.refresh') }}</el-button>
      <el-button type="primary" @click="$emit('update:rankOpen', false)">{{ $t('games.rulesAck') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
// 页面级弹窗:离线结算 / 探险手记 / 开箱结果 / 家庭小院指数榜。
// 开关状态由页面持有(update:* 事件写回),弹窗只负责展示。
defineEmits(['update:offlineOpen', 'update:reportOpen', 'update:openedOpen', 'update:rankOpen'])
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
  openRanking: null,
  openedOpen: null,
  openedRows: null,
  points: null,
  power: null,
  rankFailed: null,
  rankLoading: null,
  rankOpen: null,
  rankRows: null,
  reportGear: null,
  reportInfo: null,
  reportItems: null,
  reportName: null,
  reportOpen: null,
  reportSteps: null,
})
</script>
