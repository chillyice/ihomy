<template>
  <GameShell
    ref="shellEl"
    class="hs-shell"
    :title="$t('games.homestead.title')"
    :rules-pages="[
      $t('games.homestead.rules.pagePlay'),
      $t('games.homestead.rules.pageSkill'),
      $t('games.homestead.rules.pageGear'),
      $t('games.homestead.rules.pageNum'),
    ]"
    body-align="stretch"
    @back="goBack"
  >
    <template #stats>
      <span class="gh-chip"
        ><span>{{ $t('games.homestead.coins') }}</span
        ><b>{{ compact(coins) }}</b></span
      >
      <span class="gh-chip"
        ><span>{{ $t('games.homestead.points') }}</span
        ><b>{{ compact(points) }}</b></span
      >
      <span class="gh-chip"
        ><span>{{ $t('games.homestead.power') }}</span
        ><b>{{ power }}</b></span
      >
      <span class="gh-chip"
        ><span>{{ $t('games.homestead.index') }}</span
        ><b>{{ compact(index) }}</b></span
      >
      <span class="gh-chip"
        ><span>{{ $t('games.homestead.speed') }}</span
        ><b>{{ currentCode ? speedPercent + '%' : '—' }}</b></span
      >
    </template>

    <template #actions>
      <el-button size="small" round :title="$t('games.homestead.ranking.title')" @click="openRanking">
        <el-icon><Trophy /></el-icon>
        <span class="hs-btn-label">{{ $t('games.homestead.ranking.title') }}</span>
      </el-button>
    </template>

    <template #head>
      <!-- 文字 / 图形切换(计划 §12.4):偏好跨设备同步,Alt+T 与 Esc 也在页面内 -->
      <el-button
        class="hs-mode-btn"
        size="small"
        round
        :type="textMode ? 'primary' : 'default'"
        :title="textMode ? $t('games.homestead.textMode.off') : $t('games.homestead.textMode.on')"
        :aria-label="textMode ? $t('games.homestead.textMode.off') : $t('games.homestead.textMode.on')"
        :aria-pressed="textMode"
        @click="setTextMode(!textMode)"
      >
        {{ textMode ? $t('games.homestead.textMode.off') : $t('games.homestead.textMode.on') }}
      </el-button>
    </template>

    <template #rules="{ page }">
      <ul v-if="page === 0">
        <li>{{ $t('games.homestead.rules.play1') }}</li>
        <li>{{ $t('games.homestead.rules.play2') }}</li>
        <li>{{ $t('games.homestead.rules.play3') }}</li>
        <li>{{ $t('games.homestead.rules.play4') }}</li>
        <li>{{ $t('games.homestead.rules.play5') }}</li>
        <li>{{ $t('games.homestead.rules.play6') }}</li>
      </ul>
      <ul v-else-if="page === 1">
        <li>{{ $t('games.homestead.rules.skill1') }}</li>
        <li>{{ $t('games.homestead.rules.skill2') }}</li>
        <li>{{ $t('games.homestead.rules.skill3') }}</li>
        <li>{{ $t('games.homestead.rules.skill4') }}</li>
      </ul>
      <ul v-else-if="page === 2">
        <li>{{ $t('games.homestead.rules.gear1') }}</li>
        <li>{{ $t('games.homestead.rules.gear2') }}</li>
        <li>{{ $t('games.homestead.rules.gear3') }}</li>
        <li>{{ $t('games.homestead.rules.gear4') }}</li>
        <li>{{ $t('games.homestead.rules.gear5') }}</li>
        <li>{{ $t('games.homestead.rules.gear6') }}</li>
        <li>{{ $t('games.homestead.rules.gear7') }}</li>
      </ul>
      <ul v-else>
        <li>{{ $t('games.homestead.rules.num1') }}</li>
        <li>{{ $t('games.homestead.rules.num2') }}</li>
        <li>{{ $t('games.homestead.rules.num3') }}</li>
        <li>{{ $t('games.homestead.rules.num4') }}</li>
      </ul>
    </template>

    <template #overlay>
      <HomesteadDialogs
        v-model:offline-open="offlineOpen"
        v-model:report-open="reportOpen"
        v-model:opened-open="openedOpen"
        v-model:rank-open="rankOpen"
        v-bind="{
          offlineInfo,
          offlineTime,
          offlineItemRows,
          offlineXpRows,
          isFullscreen,
          reportInfo,
          reportName,
          reportSteps,
          reportItems,
          reportGear,
          openedRows,
          rankLoading,
          rankFailed,
          rankRows,
          openRanking,
          compact,
          power,
          index,
          points,
        }"
      />
      <!-- 窄屏右栏:同一份五段组件,抽屉里滚动 -->
      <el-drawer v-model="dockOpen" class="hs-dock-drawer" direction="rtl" size="300px" :append-to-body="!isFullscreen">
        <template #header>
          <span class="hs-dock-drawer-title">{{ $t('games.homestead.dock.title') }}</span>
        </template>
        <SideDock
          v-bind="{
            bagGroups,
            itemKinds,
            compact,
            carryBags,
            carryables,
            carryAutoText,
            busy,
            packCarry,
            unpackCarry,
            useCarry,
            taskGearRows,
            wearTaskGear,
            unwearTaskGear,
            slotRows,
            attrsNow,
            power,
            questInfo,
            bpToPercent,
          }"
          @open-qty="onDockQty"
          @open-pane="openDockPane"
        />
      </el-drawer>
    </template>

    <div class="hs-wrap" :data-pane="pane" :class="{ 'is-text': textMode }">
      <nav v-if="!textMode" class="hs-tabs" role="tablist">
        <button
          v-for="tab in TABS"
          :key="tab.value"
          type="button"
          class="hs-tab"
          role="tab"
          :class="{ 'is-on': pane === tab.value }"
          :aria-selected="pane === tab.value"
          @click="pane = tab.value"
        >
          {{ $t(tab.key) }}
        </button>
        <button type="button" class="hs-tab hs-dock-btn" :aria-label="$t('games.homestead.dock.title')" @click="dockOpen = true">
          {{ $t('games.homestead.dock.title') }}
        </button>
      </nav>

      <div v-if="loading" class="hs-state"><el-skeleton :rows="6" animated /></div>
      <div v-else-if="loadError" class="hs-state">
        <p>{{ $t('games.homestead.loadFailed') }}</p>
        <el-button type="primary" @click="loadState">{{ $t('games.homestead.retry') }}</el-button>
      </div>

      <!-- 文字模式:与图形模式共用同一份 state / 轮询 / 接口,只换渲染层 -->
      <TextMode
        v-else-if="textMode"
        class="hs-text"
        :blocks="textBlocks"
        :log-rows="textLogRows"
        :log-title="$t('games.homestead.textMode.log')"
        :log-empty="$t('games.homestead.textMode.emptyLog')"
        :placeholder="$t('games.homestead.textMode.placeholder')"
        :help="$t('games.homestead.textMode.help')"
        @run="runTextCommand"
        @pick="onTextPick"
        @exit="setTextMode(false)"
      />

      <div v-else class="hs-grid" :class="{ 'is-solo': !withRail }">
        <!-- 左栏技能门类(工作/工具两页才有) -->
        <SkillRail v-if="withRail" v-bind="{ skillRows, activeSkill, workingSkill, selectedSkill }" @select="selectedSkill = $event" />

        <section class="hs-main">
          <WorkPane
            v-if="pane === 'WORK'"
            v-bind="{
              actionRows,
              bonusChips,
              bpToPercent,
              buffRows,
              busy,
              combat,
              combatWinPercent,
              currentAction,
              currentIcon,
              currentMaterialsOut,
              currentPerMs,
              currentXp,
              currentYieldText,
              locale,
              perText,
              pickName,
              progressStyle,
              remainingSec,
              startAction,
              stopAction,
            }"
          />
          <BagPane
            v-else-if="pane === 'BAG'"
            v-bind="{
              bagGroups,
              busy,
              carryAutoText,
              carryBags,
              carryables,
              coins,
              compact,
              confirmQty,
              itemKinds,
              market,
              marketBonusPercent,
              marketOrders,
              marketResetText,
              openQty,
              packCarry,
              qtyMax,
              qtyPanel,
              qtyValue,
              unpackCarry,
              useCarry,
            }"
            v-model:qty-value="qtyValue"
          />
          <ToolPane
            v-else-if="pane === 'TOOLS'"
            v-bind="{ busy, charmQty, craftTool, crownTool, crownToolCostText, enhanceToolRow, isCharm, repairTool, toggleCharm, toolRows }"
          />
          <GearPane
            v-else-if="pane === 'GEAR'"
            v-bind="{
              AUTO_FOCUS,
              applyLoadout,
              ascendCostText,
              ascendPads,
              ascendPanel,
              ascendPick,
              autoWear,
              busy,
              buyLoadout,
              charmQty,
              coins,
              compact,
              confirmAscend,
              craftGear,
              craftRows,
              crownMeta,
              crownSet,
              crownSetCostText,
              dismantleGear,
              enhanceGear,
              filterFamily,
              gearFamilies,
              gearRows,
              index,
              isCharm,
              loadoutFree,
              loadoutNames,
              loadoutRows,
              openAscend,
              power,
              refineCostText,
              refineGear,
              repairGear,
              rerollCostText,
              rerollGear,
              saveLoadout,
              setLoadoutName,
              setRows,
              slotName,
              slotRows,
              toggleCharm,
              toggleLock,
              togglePad,
              unwearInstance,
              unwearSlot,
              wearGear,
            }"
            v-model:filter-family="filterFamily"
            v-model:ascend-panel="ascendPanel"
          />
          <ExplorePane
            v-else-if="pane === 'EXPLORE'"
            v-bind="{
              activeLeft,
              activeRegionName,
              activeTrip,
              busy,
              compact,
              confirmExchange,
              dispatch,
              expResetText,
              expedition,
              openReport,
              openShopQty,
              pad2,
              points,
              power,
              regionRows,
              shopMax,
              shopPanel,
              shopQty,
              shopRows,
              tripHistory,
            }"
            v-model:shop-qty="shopQty"
          />
          <QuestPane
            v-else-if="pane === 'QUEST'"
            v-bind="{
              abandonQuest,
              acceptQuest,
              blockQuest,
              bpToPercent,
              busy,
              claimQuest,
              claimVisitorRow,
              coins,
              compact,
              exchangeQuestRow,
              exchangeRows,
              index,
              itemName,
              questInfo,
              questResetText,
              questSlotRows,
              refreshQuest,
              slotName,
              taskGearRows,
              unwearTaskGear,
              wearTaskGear,
            }"
          />
          <YardPane v-else-if="pane === 'YARD'" v-bind="{ buildingRows, busy, upgradeBuilding }" />
        </section>

        <!-- 右栏常驻五段:桌面够宽时是第三列,窄屏由顶部「行囊」键拉出抽屉 -->
        <SideDock
          v-if="!textMode"
          v-bind="{
            bagGroups,
            itemKinds,
            compact,
            carryBags,
            carryables,
            carryAutoText,
            busy,
            packCarry,
            unpackCarry,
            useCarry,
            taskGearRows,
            wearTaskGear,
            unwearTaskGear,
            slotRows,
            attrsNow,
            power,
            questInfo,
            bpToPercent,
          }"
          @open-qty="onDockQty"
          @open-pane="pane = $event"
        />
      </div>
    </div>
  </GameShell>
</template>

<script setup>
// 小院慢生活(放置):页面只做外壳与页签编排,状态与展示行全部来自 useHomestead。
import { Trophy } from '@element-plus/icons-vue'
import GameShell from '@/components/games/GameShell.vue'
import TextMode from '@/components/games/TextMode.vue'
import { useHomestead } from './homestead/useHomestead.js'
import SkillRail from './homestead/SkillRail.vue'
import WorkPane from './homestead/WorkPane.vue'
import BagPane from './homestead/BagPane.vue'
import ToolPane from './homestead/ToolPane.vue'
import GearPane from './homestead/GearPane.vue'
import ExplorePane from './homestead/ExplorePane.vue'
import QuestPane from './homestead/QuestPane.vue'
import YardPane from './homestead/YardPane.vue'
import SideDock from './homestead/SideDock.vue'
import HomesteadDialogs from './homestead/HomesteadDialogs.vue'
import { ref } from 'vue'

const {
  AUTO_FOCUS,
  openRanking,
  loadState,
  pickName,
  bpToPercent,
  dismantleGear,
  TABS,
  locale,
  shellEl,
  isFullscreen,
  loading,
  loadError,
  busy,
  pane,
  selectedSkill,
  filterFamily,
  offlineOpen,
  offlineInfo,
  reportOpen,
  reportInfo,
  openedOpen,
  loadoutNames,
  setLoadoutName,
  rankOpen,
  rankLoading,
  rankFailed,
  rankRows,
  coins,
  points,
  power,
  attrsNow,
  combat,
  combatWinPercent,
  index,
  currentCode,
  compact,
  withRail,
  gearFamilies,
  loadoutFree,
  rerollCostText,
  refineCostText,
  crownMeta,
  crownToolCostText,
  crownSetCostText,
  itemName,
  slotName,
  skillRows,
  currentAction,
  workingSkill,
  activeSkill,
  currentIcon,
  perText,
  pad2,
  currentPerMs,
  currentXp,
  currentYieldText,
  currentMaterialsOut,
  remainingSec,
  speedPercent,
  progressStyle,
  bonusChips,
  buffRows,
  actionRows,
  market,
  marketBonusPercent,
  marketOrders,
  marketResetText,
  bagGroups,
  itemKinds,
  carryBags,
  carryables,
  carryAutoText,
  toolRows,
  slotRows,
  setRows,
  loadoutRows,
  charmQty,
  isCharm,
  toggleCharm,
  gearRows,
  ascendPanel,
  ascendPick,
  ascendPads,
  openAscend,
  togglePad,
  ascendCostText,
  confirmAscend,
  craftRows,
  buildingRows,
  expedition,
  activeTrip,
  activeRegionName,
  activeLeft,
  expResetText,
  questInfo,
  questResetText,
  questSlotRows,
  taskGearRows,
  exchangeRows,
  acceptQuest,
  claimQuest,
  abandonQuest,
  refreshQuest,
  blockQuest,
  claimVisitorRow,
  exchangeQuestRow,
  wearTaskGear,
  unwearTaskGear,
  regionRows,
  shopRows,
  tripHistory,
  reportName,
  reportSteps,
  reportItems,
  reportGear,
  openedRows,
  offlineTime,
  offlineItemRows,
  offlineXpRows,
  startAction,
  stopAction,
  qtyPanel,
  qtyValue,
  shopPanel,
  shopQty,
  openQty,
  qtyMax,
  confirmQty,
  openShopQty,
  shopMax,
  confirmExchange,
  useCarry,
  craftTool,
  upgradeBuilding,
  craftGear,
  enhanceGear,
  repairGear,
  enhanceToolRow,
  repairTool,
  wearGear,
  unwearSlot,
  unwearInstance,
  toggleLock,
  rerollGear,
  refineGear,
  crownTool,
  crownSet,
  autoWear,
  saveLoadout,
  applyLoadout,
  buyLoadout,
  dispatch,
  openReport,
  goBack,
  packCarry,
  unpackCarry,
  textMode,
  setTextMode,
  textBlocks,
  textLogRows,
  onTextPick,
  runTextCommand,
} = useHomestead()

/** 右栏「卖/用」:跳到物品页并直接展开该物品的数量选择器 */
const dockOpen = ref(false)
const onDockQty = (item, mode) => {
  pane.value = 'BAG'
  openQty(item, mode)
  dockOpen.value = false
}
/** 抽屉里的「去穿戴/换页」:收起抽屉再显示主区,否则点完看不到结果 */
const openDockPane = (next) => {
  pane.value = next
  dockOpen.value = false
}
</script>

<style>
/* 页面结构:六个页签(工作/物品/工具/装备/探险/场地)常驻顶部;
   工作与工具两页左侧挂技能门类栏,其余四页整幅铺开(12 槽网格与区域卡都需要宽度)。 */
.hs-wrap {
  display: flex;
  flex-direction: column;
  gap: var(--gs-gap);
  width: 100%;
  height: 100%;
  min-height: 0;
}
.hs-tabs {
  flex: 0 0 auto;
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
/* 文字/图形切换:文字按钮,不能套 .gs-icon-btn(那个是正方形图标键) */
.hs-mode-btn {
  flex: 0 0 auto;
}
.hs-wrap.is-text {
  gap: 0;
}
.hs-text {
  flex: 1 1 auto;
  min-height: 0;
}
.hs-tab {
  flex: 1 1 0;
  min-width: 62px;
  height: var(--gs-control-h);
  padding: 0 8px;
  border: 1px solid var(--color-border);
  border-radius: var(--gs-radius);
  background: none;
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 13px;
  cursor: pointer;
}
.hs-tab.is-on {
  border-color: var(--gs-accent);
  background: rgb(var(--color-brand-rgb) / 10%);
  color: var(--gs-accent);
  font-weight: 600;
}
/* 头部「家庭榜」键:窄屏只留图标(与规则键同口径) */
.hs-btn-label {
  margin-left: 4px;
}
@media (max-width: 480px) {
  .hs-btn-label {
    display: none;
  }
}
.hs-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  width: 100%;
  height: 100%;
  padding: 12px;
  color: var(--color-text-secondary);
  font-size: 13px;
}
.hs-grid {
  flex: 1 1 auto;
  min-height: 0;
  display: grid;
  /* 站点内容列最宽 836px:168 门类 + 其余留给主区(装备 12 槽 / 探险区域卡都在主区里) */
  grid-template-columns: 168px minmax(0, 1fr);
  gap: var(--gs-gap);
}
.hs-grid.is-solo {
  grid-template-columns: minmax(0, 1fr);
}
/* 右栏常驻五段(行囊):默认收起,容器够宽才升成第三列(见文件末 @container 1000px) */
.hs-dock {
  display: none;
}
.hs-tab.hs-dock-btn {
  margin-left: auto;
}
/* 抽屉里同一份组件必须显示:抽屉 teleport 到 body,不受上面容器规则约束 */
.hs-dock-drawer .hs-dock {
  display: flex;
}
.hs-dock {
  flex-direction: column;
  gap: 8px;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
}
.hs-dock-sec {
  flex: 0 0 auto;
  border: 1px solid var(--color-border);
  border-radius: var(--gs-radius);
  background: rgb(var(--color-card-rgb) / 45%);
  overflow: hidden;
}
.hs-dock-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  padding: 6px 8px;
  border: 0;
  background: none;
  color: inherit;
  font: inherit;
  font-size: 12.5px;
  font-weight: 600;
  text-align: left;
  cursor: pointer;
}
.hs-dock-head em {
  flex: 0 0 auto;
  color: var(--color-text-secondary);
  font-size: 11.5px;
  font-style: normal;
  font-weight: 400;
}
.hs-dock-body {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-height: 210px;
  padding: 0 8px 8px;
  overflow-y: auto;
  overscroll-behavior: contain;
}
.hs-dock-empty {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 12px;
}
.hs-dock-sub {
  margin: 2px 0 0;
  color: var(--color-text-secondary);
  font-size: 11px;
  font-weight: 500;
}
.hs-dock-row {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 6px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgb(var(--color-card-rgb) / 55%);
  color: inherit;
  font: inherit;
  font-size: 12px;
  text-align: left;
}
button.hs-dock-row {
  cursor: pointer;
}
.hs-dock-name {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-dock-qty {
  flex: 0 0 auto;
  font-variant-numeric: tabular-nums;
}
.hs-dock-acts {
  flex: 0 0 auto;
  display: flex;
  gap: 3px;
}
.hs-dock-act {
  padding: 1px 5px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: none;
  color: var(--gs-accent);
  font: inherit;
  font-size: 11px;
  cursor: pointer;
}
.hs-dock-act.is-pack {
  color: var(--color-text-secondary);
}
.hs-dock-act:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.hs-dock-gear {
  flex: 0 0 auto;
  max-width: 96px;
  overflow: hidden;
  font-size: 11.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-dock-gear.is-uncommon {
  color: #4f9d69;
}
.hs-dock-gear.is-rare {
  color: #4a7fd4;
}
.hs-dock-gear.is-epic {
  color: #a05ad4;
}
.hs-dock-gear.is-legendary {
  color: #d9903a;
}
.hs-dock-power {
  flex: 0 0 auto;
  color: var(--color-text-secondary);
  font-size: 11px;
  font-style: normal;
  font-variant-numeric: tabular-nums;
}
.hs-dock-none {
  color: var(--color-text-secondary);
  font-size: 11.5px;
}
.hs-dock-jump {
  margin-top: 2px;
  padding: 4px 6px;
  border: 1px dashed var(--color-border);
  border-radius: 8px;
  background: none;
  color: var(--gs-accent);
  font: inherit;
  font-size: 11.5px;
  cursor: pointer;
}
.hs-dock-stat {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 12px;
}
.hs-dock-stat b {
  color: inherit;
  font-variant-numeric: tabular-nums;
}
.hs-dock-carry {
  font-size: 12px;
}
.hs-dock-drawer-title {
  font-size: 14px;
  font-weight: 600;
}

/* --- 技能门类 --- */
.hs-rail {
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 5px;
  overflow-y: auto;
  overscroll-behavior: contain;
}
.hs-skill {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 8px;
  border: 1px solid var(--color-border);
  border-radius: var(--gs-radius);
  background: rgb(var(--color-card-rgb) / 45%);
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
  transition:
    border-color 0.15s ease,
    background-color 0.15s ease;
}
.hs-skill.is-on {
  border-color: var(--gs-accent);
  background: rgb(var(--color-brand-rgb) / 9%);
}
.hs-skill-icon {
  flex: 0 0 auto;
  font-size: 15px;
  line-height: 1;
}
.hs-skill-body {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.hs-skill-name {
  overflow: hidden;
  font-size: 12.5px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-skill.is-working .hs-skill-name::after {
  content: '';
  display: inline-block;
  width: 5px;
  height: 5px;
  margin-left: 4px;
  border-radius: 50%;
  background: var(--gs-accent);
  vertical-align: middle;
  animation: hs-pulse 1.8s ease-in-out infinite;
}
@keyframes hs-pulse {
  50% {
    opacity: 0.25;
  }
}
.hs-skill-bar {
  display: block;
  height: 3px;
  border-radius: 2px;
  background: rgb(var(--color-brand-rgb) / 14%);
  overflow: hidden;
}
.hs-skill-bar b {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--gs-accent);
  transition: width 0.4s ease;
}
.hs-skill-lv {
  flex: 0 0 auto;
  font-size: 10.5px;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-secondary);
}

/* --- 主区:当前工作 + 各页签内容 --- */
.hs-main {
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: var(--gs-gap);
  overflow-y: auto;
  overscroll-behavior: contain;
}
.hs-now {
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 9px 11px;
  border: 1px solid var(--color-border);
  border-radius: var(--gs-radius);
  background: rgb(var(--color-card-rgb) / 55%);
}
.hs-now.is-warn {
  border-color: rgb(var(--color-danger-rgb) / 35%);
}
.hs-now.is-trip {
  border-color: var(--gs-accent);
  background: rgb(var(--color-brand-rgb) / 8%);
}
.hs-now-top {
  display: flex;
  align-items: center;
  gap: 8px;
}
.hs-now-icon {
  flex: 0 0 auto;
  font-size: 20px;
  line-height: 1;
}
.hs-now-text {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.hs-now-title {
  overflow: hidden;
  font-size: 13.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-now-sub {
  overflow: hidden;
  font-size: 11px;
  color: var(--color-text-tertiary);
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-progress {
  position: relative;
  height: 6px;
  border-radius: 4px;
  background: rgb(var(--color-brand-rgb) / 14%);
  overflow: hidden;
}
/* 连续进度:一个循环的 scaleX 动画,时长=单次耗时、负延迟=已走部分;不占 JS 帧 */
.hs-progress-fill {
  display: block;
  width: 100%;
  height: 100%;
  border-radius: inherit;
  background: var(--gs-accent);
  transform-origin: left center;
  animation: hs-sweep var(--hs-per, 3000ms) linear infinite;
  animation-delay: var(--hs-delay, 0ms);
}
@keyframes hs-sweep {
  from {
    transform: scaleX(0);
  }
  to {
    transform: scaleX(1);
  }
}
.hs-now-foot {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  min-height: 14px;
  font-size: 11px;
  color: var(--color-text-secondary);
}
.hs-now-left {
  flex: 0 0 auto;
  font-variant-numeric: tabular-nums;
}
.hs-now-out {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--color-text-tertiary);
}
.hs-now-hint {
  min-width: 0;
  color: var(--color-danger);
}
.hs-now-bonus {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.hs-bonus {
  padding: 0 6px;
  border-radius: 4px;
  background: rgb(var(--color-brand-rgb) / 12%);
  color: var(--gs-accent);
  font-size: 10.5px;
  line-height: 17px;
  font-weight: 600;
}
.hs-buffs {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 5px;
  font-size: 10.5px;
  color: var(--color-text-tertiary);
}
.hs-buffs-label {
  flex: 0 0 auto;
  font-weight: 600;
}
.hs-buff {
  display: inline-flex;
  align-items: baseline;
  gap: 4px;
  padding: 0 6px;
  border-radius: 4px;
  background: rgb(var(--color-card-rgb) / 60%);
  border: 1px solid var(--color-border);
  line-height: 17px;
}
.hs-buff em {
  font-style: normal;
  font-variant-numeric: tabular-nums;
  color: var(--gs-accent);
}
.hs-buff.is-xp {
  color: var(--color-text-secondary);
}
.hs-buff-empty {
  opacity: 0.75;
}
.hs-cards {
  flex: 1 1 auto;
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(156px, 1fr));
  align-content: start;
  gap: 6px;
}
.hs-card {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 8px 9px;
  border: 1px solid var(--color-border);
  border-radius: var(--gs-radius);
  background: rgb(var(--color-card-rgb) / 45%);
}
.hs-card.is-current {
  border-color: var(--gs-accent);
  background: rgb(var(--color-brand-rgb) / 8%);
}
.hs-card.is-locked,
.hs-card.is-building {
  opacity: 0.66;
}
.hs-card-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
}
.hs-card-name {
  font-size: 12.5px;
  font-weight: 600;
}
.hs-card-lv {
  flex: 0 0 auto;
  font-size: 10.5px;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.hs-card-tag {
  align-self: flex-start;
  margin: 0;
  padding: 0 5px;
  border-radius: 4px;
  font-size: 10px;
  line-height: 16px;
  background: rgb(var(--color-brand-rgb) / 12%);
  color: var(--color-text-secondary);
}
.hs-card-tag.is-materials {
  background: rgb(var(--color-danger-rgb) / 12%);
  color: var(--color-danger);
}
.hs-card-line {
  margin: 0;
  font-size: 10.5px;
  line-height: 1.45;
  color: var(--color-text-tertiary);
}
.hs-card-line.is-rare {
  color: var(--color-warning);
}
.hs-card-line.is-warn {
  color: var(--color-danger);
}
.hs-card-line.is-tool {
  color: var(--color-text-secondary);
}
/* 战斗动作:对手战力与胜率同一行,胜率用次要色跟读 */
.hs-card-line.is-battle {
  color: var(--color-text-secondary);
}
.hs-card-win {
  font-style: normal;
  color: var(--color-text-tertiary);
}
.hs-now-battle {
  margin: 4px 0 0;
  font-size: 11px;
  color: var(--color-text-secondary);
}
.hs-card-go {
  margin-top: 2px;
  height: 26px;
  border: 0;
  border-radius: 8px;
  background: var(--gs-accent);
  color: var(--color-brand-text);
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}
.hs-card-go.is-stop {
  background: none;
  border: 1px solid var(--color-border);
  color: var(--color-text-secondary);
}
.hs-card-go:disabled {
  cursor: not-allowed;
  opacity: 0.45;
}

.hs-pane-title {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin: 0 0 2px;
  font-size: 12.5px;
  font-weight: 700;
}
.hs-pane-title em {
  font-size: 10px;
  font-style: normal;
  font-weight: 400;
  line-height: 1.35;
  text-align: right;
  color: var(--color-text-tertiary);
}
.hs-sub {
  margin: 4px 0 0;
  font-size: 10.5px;
  font-weight: 600;
  letter-spacing: 0.06em;
  color: var(--color-text-tertiary);
}
.hs-empty {
  margin: 0;
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--color-text-tertiary);
}

/* --- 赶集日 --- */
.hs-market {
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 7px 9px;
  border: 1px dashed var(--color-border);
  border-radius: 10px;
  background: rgb(var(--color-card-rgb) / 35%);
}
.hs-market-hint {
  margin: 0 0 1px;
  font-size: 10.5px;
  line-height: 1.55;
  color: var(--color-text-tertiary);
}
.hs-market-row {
  display: flex;
  align-items: baseline;
  gap: 6px;
  font-size: 12px;
}
.hs-market-row.is-done {
  opacity: 0.55;
}
.hs-market-name {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-market-price {
  flex: 0 0 auto;
  color: var(--color-warning);
  font-variant-numeric: tabular-nums;
}
.hs-market-left {
  flex: 0 0 auto;
  font-size: 10.5px;
  color: var(--color-text-tertiary);
  font-variant-numeric: tabular-nums;
}

/* --- 物品 --- */
.hs-bag-group {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.hs-bag-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(210px, 1fr));
  gap: 5px;
}
.hs-item {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 5px 8px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgb(var(--color-card-rgb) / 40%);
  font-size: 12px;
}
.hs-item-top {
  display: flex;
  align-items: baseline;
  gap: 6px;
}
.hs-item-name {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-item-qty {
  flex: 0 0 auto;
  font-variant-numeric: tabular-nums;
}
.hs-item-price {
  flex: 0 0 auto;
  font-size: 10.5px;
  color: var(--color-text-tertiary);
  font-variant-numeric: tabular-nums;
}
.hs-item-price.is-market {
  color: var(--color-warning);
  font-weight: 600;
}
.hs-item-buff {
  margin: 0;
  font-size: 10px;
  line-height: 1.4;
  color: var(--gs-accent);
}
.hs-item-acts {
  display: flex;
  justify-content: flex-end;
  gap: 4px;
}
/* 数量面板:开在物品卡里,行内展开不再弹二次框 */
.hs-qty-panel {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 6px;
  padding-top: 4px;
  border-top: 1px dashed var(--color-border);
}

/* --- 工具 / 场地(同一张紧凑卡) --- */
.hs-tools,
.hs-gear,
.hs-craft {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.hs-tools {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 5px;
}
.hs-yard-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(210px, 1fr));
  gap: 5px;
}
.hs-tool {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 7px 9px;
  border: 1px solid var(--color-border);
  border-radius: var(--gs-radius);
  background: rgb(var(--color-card-rgb) / 40%);
}
.hs-tool.is-maxed {
  background: rgb(var(--color-brand-rgb) / 7%);
}
.hs-tool-head {
  display: flex;
  align-items: baseline;
  gap: 6px;
}
.hs-tool-icon {
  flex: 0 0 auto;
  font-size: 14px;
  line-height: 1;
}
.hs-tool-name {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  font-size: 12.5px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-tool-tier {
  flex: 0 0 auto;
  font-size: 10.5px;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.hs-tool-sub {
  margin: 0;
  font-size: 10px;
  color: var(--color-text-tertiary);
}
.hs-steps {
  display: flex;
  gap: 3px;
}
.hs-steps b {
  flex: 1 1 0;
  height: 3px;
  border-radius: 2px;
  background: rgb(var(--color-brand-rgb) / 14%);
}
.hs-steps b.is-on {
  background: var(--gs-accent);
}
.hs-tool-effect {
  margin: 0;
  font-size: 10.5px;
  line-height: 1.5;
  color: var(--gs-accent);
}
.hs-tool-desc {
  margin: 0;
  font-size: 10px;
  line-height: 1.45;
  color: var(--color-text-tertiary);
}
.hs-tool-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}
.hs-tool-cost {
  min-width: 0;
  font-size: 10px;
  line-height: 1.45;
  color: var(--color-text-secondary);
}
.hs-tool-cost em {
  display: block;
  font-style: normal;
  color: var(--color-danger);
}
/* 工具强化行:成功率和磨损都不是「缺料」,别沿用红色 */
.hs-tool-enhance {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 4px 6px;
  padding-top: 4px;
  border-top: 1px dashed var(--color-border);
}
.hs-tool-enhance .hs-tool-cost em {
  display: inline;
  color: var(--gs-accent);
}
.hs-tool-acts {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
/* 工具加冕:满阶后多出的一行(花费 + 按钮),与「制造/升级」行同布局 */
.hs-tool-crown-row {
  align-items: center;
  padding-top: 4px;
  border-top: 1px dashed var(--color-border);
}
.hs-tool-crown {
  flex: 0 0 auto;
  font-size: 10px;
  color: var(--gs-accent);
}
.hs-mini {
  height: 22px;
  padding: 0 7px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: none;
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 11px;
  white-space: nowrap;
  cursor: pointer;
}
.hs-mini.is-main {
  border-color: transparent;
  background: rgb(var(--color-brand-rgb) / 12%);
  color: var(--gs-accent);
  font-weight: 600;
}
.hs-mini.is-danger {
  border-color: rgb(var(--color-danger-rgb) / 30%);
  color: var(--color-danger);
}
.hs-mini:disabled {
  cursor: not-allowed;
  opacity: 0.45;
}

/* --- 装备:战力头 + 一键最优 --- */
.hs-gear-head .hs-now-top {
  align-items: flex-start;
}
.hs-auto {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
}
.hs-auto-label {
  font-size: 10.5px;
  color: var(--color-text-tertiary);
}

/* 12 个穿戴格:品质色只上在名字上,格子本身保持纸面 */
.hs-slots {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(86px, 1fr));
  gap: 5px;
}
.hs-slot {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  min-height: 54px;
  padding: 5px 7px;
  border: 1px dashed var(--color-border);
  border-radius: 8px;
  background: rgb(var(--color-card-rgb) / 35%);
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
}
.hs-slot.is-filled {
  border-style: solid;
  border-color: var(--gs-accent);
  background: rgb(var(--color-brand-rgb) / 8%);
}
.hs-slot-name {
  font-size: 10px;
  color: var(--color-text-tertiary);
}
.hs-slot-gear {
  max-width: 100%;
  overflow: hidden;
  font-size: 11.5px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-slot-power {
  font-size: 10px;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.hs-slot-empty {
  font-size: 11px;
  color: var(--color-text-tertiary);
}
/* 品质色板:普通到秘闻五档,只用既有语义色,不新增自定义属性 */
.hs-q.is-common,
.hs-slot-gear.is-common {
  color: var(--color-text-secondary);
}
.hs-q.is-fine,
.hs-slot-gear.is-fine {
  color: var(--color-green);
}
.hs-q.is-rare,
.hs-slot-gear.is-rare {
  color: var(--gs-accent);
}
.hs-q.is-epic,
.hs-slot-gear.is-epic {
  color: var(--color-warning);
}
.hs-q.is-legendary,
.hs-slot-gear.is-legendary {
  color: var(--color-danger);
}

/* 预设换装 */
.hs-loadouts,
.hs-sets,
.hs-gear {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.hs-loadout-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
  gap: 5px;
}
.hs-loadout {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 6px 8px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgb(var(--color-card-rgb) / 40%);
}
.hs-loadout.is-locked {
  border-style: dashed;
  opacity: 0.8;
}
.hs-loadout-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
  font-size: 11.5px;
}
.hs-loadout-head span {
  font-size: 10px;
  color: var(--color-text-tertiary);
}
.hs-loadout-name {
  height: 24px;
  padding: 0 6px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: rgb(var(--color-card-rgb) / 60%);
  color: inherit;
  font: inherit;
  font-size: 11.5px;
}
.hs-loadout-acts {
  display: flex;
  gap: 4px;
}
.hs-loadout-acts .hs-mini {
  flex: 1 1 0;
}

/* 套装进度 */
.hs-set-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 5px;
}
.hs-set {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 6px 8px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgb(var(--color-card-rgb) / 35%);
}
.hs-set.is-on {
  border-color: rgb(var(--color-brand-rgb) / 45%);
}
.hs-set-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
  font-size: 11.5px;
}
.hs-set-head span {
  font-size: 10px;
  color: var(--color-text-tertiary);
}
.hs-set-step {
  display: flex;
  align-items: baseline;
  gap: 5px;
  margin: 0;
  font-size: 10.5px;
  line-height: 1.45;
  color: var(--color-text-tertiary);
}
.hs-set-step i {
  flex: 0 0 16px;
  height: 16px;
  border-radius: 4px;
  background: rgb(var(--color-brand-rgb) / 12%);
  font-style: normal;
  font-size: 10px;
  line-height: 16px;
  text-align: center;
  color: var(--color-text-secondary);
}
.hs-set-step.is-on {
  color: var(--color-text-primary);
}
.hs-set-step.is-on i {
  background: var(--gs-accent);
  color: var(--color-brand-text);
  font-weight: 600;
}
/* 加冕态:名字下方一行「已加冕」/花费,按钮与说明同一行 */
.hs-set-crown {
  margin: 0;
  font-size: 10px;
  color: var(--gs-accent);
  font-weight: 600;
}
.hs-set-crown-act {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}
.hs-set-crown-cost {
  margin: 0;
  font-size: 10px;
  line-height: 1.45;
  color: var(--color-text-tertiary);
}

/* 部位筛选 */
.hs-filter {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.hs-filter-chip {
  height: 22px;
  padding: 0 8px;
  border: 1px solid var(--color-border);
  border-radius: 11px;
  background: none;
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 11px;
  cursor: pointer;
}
.hs-filter-chip.is-on {
  border-color: var(--gs-accent);
  background: rgb(var(--color-brand-rgb) / 12%);
  color: var(--gs-accent);
  font-weight: 600;
}

/* 我的装备(实例卡) */
.hs-inst-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(232px, 1fr));
  gap: 5px;
}
.hs-inst {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 7px 9px;
  border: 1px solid var(--color-border);
  border-left-width: 3px;
  border-radius: var(--gs-radius);
  background: rgb(var(--color-card-rgb) / 40%);
}
.hs-inst.is-common {
  border-left-color: rgb(var(--color-brand-rgb) / 25%);
}
.hs-inst.is-fine {
  border-left-color: var(--color-green);
}
.hs-inst.is-rare {
  border-left-color: var(--gs-accent);
}
.hs-inst.is-epic {
  border-left-color: var(--color-warning);
}
.hs-inst.is-legendary {
  border-left-color: var(--color-danger);
}
.hs-inst.is-worn {
  background: rgb(var(--color-brand-rgb) / 9%);
}
.hs-inst.is-locked {
  border-style: dashed;
}
.hs-inst-head {
  display: flex;
  align-items: baseline;
  gap: 6px;
}
.hs-inst-name {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  font-size: 12.5px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-q {
  flex: 0 0 auto;
  padding: 0 5px;
  border-radius: 4px;
  background: rgb(var(--color-brand-rgb) / 10%);
  font-size: 10px;
  font-weight: 600;
  line-height: 16px;
}
.hs-inst-power {
  flex: 0 0 auto;
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}
.hs-inst-meta,
.hs-inst-affix,
.hs-inst-attrs,
.hs-inst-set,
.hs-inst-cost {
  margin: 0;
  font-size: 10.5px;
  line-height: 1.45;
}
.hs-inst-meta {
  color: var(--color-text-tertiary);
}
.hs-inst-affix {
  color: var(--gs-accent);
}
.hs-inst-attrs {
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.hs-inst-set {
  color: var(--color-text-secondary);
}
.hs-inst-cost {
  color: var(--color-text-secondary);
}
.hs-inst-cost em {
  margin-left: 3px;
  font-style: normal;
  color: var(--color-danger);
}
.hs-inst-acts {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 2px;
}
/* 成功率是中性信息,不沿用缺料的红色 */
.hs-inst-cost em.hs-rate {
  color: var(--gs-accent);
}
/* 护符开关:开着表示「失败只掉 1 级」,用描边而不是实心,和主按钮区分 */
.hs-mini.is-charm {
  border-color: var(--gs-accent);
  background: rgb(var(--color-brand-rgb) / 10%);
  color: var(--gs-accent);
}
.hs-ascend {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 4px;
  padding-top: 4px;
  border-top: 1px dashed var(--color-border);
}
.hs-ascend-cost {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 10.5px;
}
.hs-ascend-list,
.hs-ascend-acts {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

/* 制造图鉴 */
.hs-craft-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(188px, 1fr));
  gap: 5px;
}
.hs-craft-card {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 7px 9px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgb(var(--color-card-rgb) / 40%);
}
.hs-craft-card.is-drop {
  border-style: dashed;
  background: none;
}
.hs-craft-head {
  display: flex;
  align-items: baseline;
  gap: 6px;
  font-size: 12px;
}
.hs-craft-head b {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-craft-slot {
  flex: 0 0 auto;
  font-size: 10px;
  color: var(--color-text-tertiary);
}
.hs-craft-line {
  margin: 0;
  font-size: 10.5px;
  line-height: 1.45;
  color: var(--color-text-tertiary);
}
.hs-craft-line.is-effect {
  color: var(--gs-accent);
}
.hs-craft-line.is-drop {
  color: var(--color-warning);
}
.hs-craft-cost {
  margin: 0;
  font-size: 10px;
  line-height: 1.45;
  color: var(--color-text-secondary);
}
.hs-craft-cost em {
  display: block;
  font-style: normal;
  color: var(--color-danger);
}
.hs-craft-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  min-height: 22px;
}
.hs-craft-foot span {
  font-size: 10px;
  color: var(--color-text-tertiary);
}

/* --- 探险:余次头 + 区域卡 + 商店 + 手记列表 --- */
.hs-exp-points {
  flex: 0 0 auto;
  padding: 0 7px;
  border-radius: 6px;
  background: rgb(var(--color-brand-rgb) / 12%);
  color: var(--gs-accent);
  font-size: 11px;
  font-weight: 600;
  line-height: 20px;
  font-variant-numeric: tabular-nums;
}
.hs-region-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(206px, 1fr));
  gap: 5px;
}
.hs-region {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 7px 9px;
  border: 1px solid var(--color-border);
  border-radius: var(--gs-radius);
  background: rgb(var(--color-card-rgb) / 40%);
}
.hs-region.is-blocked {
  opacity: 0.75;
}
.hs-region-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
  font-size: 12.5px;
}
.hs-region-head span {
  flex: 0 0 auto;
  font-size: 10px;
  color: var(--color-text-tertiary);
}
.hs-region-line {
  margin: 0;
  font-size: 10.5px;
  line-height: 1.45;
  color: var(--color-text-tertiary);
}
.hs-region-events {
  display: flex;
  flex-wrap: wrap;
  gap: 3px;
}
.hs-ev {
  padding: 0 5px;
  border-radius: 4px;
  background: rgb(var(--color-brand-rgb) / 10%);
  font-size: 10px;
  line-height: 16px;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.hs-region-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  margin-top: 2px;
}
.hs-region-reason {
  min-width: 0;
  font-size: 10px;
  line-height: 1.4;
  color: var(--color-danger);
}
.hs-shop-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 5px;
}
.hs-shop-item {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 7px 9px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgb(var(--color-card-rgb) / 40%);
}
.hs-shop-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
  font-size: 12px;
}
.hs-shop-head em {
  flex: 0 0 auto;
  font-style: normal;
  font-size: 10.5px;
  font-weight: 600;
  color: var(--color-warning);
  font-variant-numeric: tabular-nums;
}
.hs-history {
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.hs-history-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  padding: 5px 9px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgb(var(--color-card-rgb) / 35%);
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
}
.hs-history-name {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-history-meta {
  flex: 0 0 auto;
  font-size: 10.5px;
  color: var(--color-text-tertiary);
  font-variant-numeric: tabular-nums;
}

/* --- 探险手记弹窗 --- */
.hs-report {
  display: flex;
  flex-direction: column;
  gap: 5px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.hs-report-step {
  padding: 6px 9px;
  border: 1px solid var(--color-border);
  border-left: 3px solid var(--color-danger);
  border-radius: 8px;
  background: rgb(var(--color-card-rgb) / 40%);
}
.hs-report-step.is-pass {
  border-left-color: var(--color-green);
}
.hs-report-head {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 12px;
}
.hs-report-head em {
  font-style: normal;
  font-size: 10.5px;
  color: var(--color-text-tertiary);
  font-variant-numeric: tabular-nums;
}
.hs-report-tag {
  margin-left: auto;
  padding: 0 5px;
  border-radius: 4px;
  background: rgb(var(--color-danger-rgb) / 12%);
  font-size: 10px;
  line-height: 16px;
  color: var(--color-danger);
}
.hs-report-step.is-pass .hs-report-tag {
  background: rgb(var(--color-brand-rgb) / 14%);
  color: var(--gs-accent);
}
.hs-report-gain {
  margin: 2px 0 0;
  font-size: 10.5px;
  line-height: 1.5;
  color: var(--color-text-secondary);
}
.hs-report-affix {
  margin-left: 5px;
  font-style: normal;
  font-size: 10.5px;
  color: var(--gs-accent);
}

/* --- 弹窗 --- */
.hs-dialog-lead {
  margin: 0 0 8px;
  font-size: 13px;
  line-height: 1.6;
}
.hs-dialog-note {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--color-text-secondary);
}
.hs-dialog-note.is-warn {
  color: var(--color-danger);
}
.hs-offline-list {
  margin: 0;
  padding-left: 18px;
  font-size: 12.5px;
  line-height: 1.8;
}
/* 回院结算明细:图标位(行首小方块)预留,先放符号/技能图标占位 */
.hs-settle {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 12.5px;
  line-height: 1.6;
}
.hs-settle-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 26px;
}
.hs-settle-icon {
  flex: 0 0 22px;
  width: 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 6px;
  background: rgb(var(--color-brand-rgb) / 10%);
  font-size: 12px;
  line-height: 1;
}
.hs-settle-row.is-lead .hs-settle-icon {
  background: rgb(var(--color-brand-rgb) / 16%);
}
.hs-settle-label {
  color: var(--color-text-secondary);
}
.hs-settle-name {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-settle-value {
  flex: 0 0 auto;
  font-variant-numeric: tabular-nums;
}
.hs-settle-value.is-xp {
  color: var(--gs-accent);
}
.hs-settle-up {
  flex: 0 0 auto;
  padding: 0 5px;
  border-radius: 4px;
  background: rgb(var(--color-brand-rgb) / 14%);
  font-size: 10px;
  font-style: normal;
  line-height: 16px;
  color: var(--gs-accent);
}
.hs-settle-title {
  margin: 8px 0 2px;
  padding-left: 30px;
  font-size: 11px;
  font-weight: 600;
  line-height: 1.4;
  color: var(--color-text-secondary);
}
.hs-settle-note {
  margin: 0 0 0 30px;
  font-size: 11px;
  line-height: 1.5;
  color: var(--color-text-tertiary);
}
.hs-settle-list {
  margin: 0;
  padding: 0;
  list-style: none;
}
.hs-rank {
  margin: 8px 0 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.hs-rank-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 5px 9px;
  border-radius: 8px;
  font-size: 12.5px;
}
.hs-rank-row.is-me {
  background: rgb(var(--color-brand-rgb) / 10%);
  font-weight: 600;
}
.hs-rank-no {
  flex: 0 0 22px;
  color: var(--color-text-tertiary);
  font-variant-numeric: tabular-nums;
}
.hs-rank-name {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-rank-name em {
  margin-left: 5px;
  font-size: 10.5px;
  font-style: normal;
  font-weight: 400;
  color: var(--gs-accent);
}
.hs-rank-score {
  flex: 0 0 auto;
  font-variant-numeric: tabular-nums;
}
.hs-rank-loading {
  padding: 6px 0;
}

/* 任务板 */
.hs-quest-token {
  flex: 0 0 auto;
  padding: 2px 8px;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  background: rgb(var(--color-card-rgb) / 55%);
  font-size: 11.5px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.hs-taskgear {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 5px;
}
.hs-taskgear-slot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  padding: 6px 9px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgb(var(--color-card-rgb) / 35%);
  font-size: 12px;
}
.hs-taskgear-worn {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-taskgear-empty {
  flex: 1 1 auto;
  font-size: 11px;
  color: var(--color-text-tertiary);
}
.hs-quest-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(210px, 1fr));
  gap: 5px;
}
.hs-quest {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 7px 9px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgb(var(--color-card-rgb) / 40%);
}
.hs-quest.is-claim {
  border-color: var(--gs-accent);
  background: rgb(var(--color-brand-rgb) / 8%);
}
.hs-quest.is-cooldown {
  opacity: 0.72;
}
.hs-quest-head {
  display: flex;
  align-items: baseline;
  gap: 6px;
  font-size: 12px;
}
.hs-quest-index {
  flex: 0 0 auto;
  width: 16px;
  height: 16px;
  display: grid;
  place-items: center;
  border-radius: 5px;
  background: rgb(var(--color-card-rgb) / 60%);
  font-size: 10.5px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.hs-quest-name {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-quest-rarity {
  flex: 0 0 auto;
  padding: 0 6px;
  border: 1px solid currentcolor;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 600;
}
.hs-quest-rarity.is-common {
  color: var(--color-text-secondary);
}
.hs-quest-rarity.is-fine {
  color: var(--color-green);
}
.hs-quest-rarity.is-rare {
  color: var(--gs-accent);
}
.hs-quest-rarity.is-epic {
  color: var(--color-warning);
}
.hs-quest-target {
  font-size: 12px;
  font-weight: 600;
}
.hs-quest-line {
  font-size: 11px;
  color: var(--color-text-secondary);
}
.hs-quest-bar {
  position: relative;
  height: 12px;
  overflow: hidden;
  border-radius: 6px;
  background: rgb(var(--color-brand-rgb) / 14%);
}
.hs-quest-bar i {
  display: block;
  height: 100%;
  background: var(--gs-accent);
  opacity: 0.55;
}
.hs-quest-bar span {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  font-size: 10px;
  font-variant-numeric: tabular-nums;
}
.hs-quest-foot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
  margin-top: auto;
}
.hs-quest-note {
  flex: 1 1 auto;
  font-size: 11px;
  color: var(--color-text-tertiary);
}
.hs-visitor {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding: 7px 9px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgb(var(--color-card-rgb) / 40%);
  font-size: 12px;
}
.hs-visitor-item {
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.hs-shop-item.is-sold {
  opacity: 0.72;
}

/* --- 中等宽度(容器 <780):门类变顶部横条,主区整块纵向滚动 ---
   断点按游戏区实际宽度定而不是视口:站点内容列最宽 836px,写 979 的话桌面永远进不了两栏 */
@container (max-width: 779px) {
  .hs-grid {
    display: block;
    overflow-y: auto;
    overscroll-behavior: contain;
  }
  .hs-rail {
    /* 换行而不是横向滚动条:窄桌面/平板上滚轮推不动横条(UI §11b 也不鼓励裸横滚) */
    flex-direction: row;
    flex-wrap: wrap;
    gap: 6px;
    margin-bottom: var(--gs-gap);
    overflow: visible;
  }
  .hs-skill {
    flex: 1 1 128px;
  }
  .hs-main {
    overflow: visible;
  }
  .hs-cards {
    grid-template-columns: repeat(auto-fill, minmax(172px, 1fr));
  }
  .hs-inst-grid,
  .hs-craft-grid,
  .hs-region-grid,
  .hs-shop-grid,
  .hs-set-grid,
  .hs-quest-grid {
    grid-template-columns: repeat(auto-fill, minmax(210px, 1fr));
  }
}

/* --- 手机(容器 <660):页签换行,门类收成一行可横划的条 --- */
@container (max-width: 659px) {
  .hs-tab {
    flex: 1 1 calc(33% - 6px);
    min-width: 0;
  }
  /* 工作页高度有限,门类回一行可横划的条(触屏习惯动作);隐藏原生滚动条,不占布局盒 */
  .hs-rail {
    flex-direction: row;
    flex-wrap: nowrap;
    gap: 6px;
    margin-bottom: var(--gs-gap);
    overflow-x: auto;
    overflow-y: hidden;
    scrollbar-width: none;
  }
  .hs-rail::-webkit-scrollbar {
    display: none;
  }
  .hs-skill {
    flex: 0 0 138px;
  }
  .hs-slots {
    grid-template-columns: repeat(auto-fill, minmax(74px, 1fr));
  }
  .hs-bag-grid,
  .hs-inst-grid,
  .hs-craft-grid,
  .hs-region-grid,
  .hs-shop-grid,
  .hs-set-grid,
  .hs-loadout-grid,
  .hs-tools,
  .hs-yard-grid,
  .hs-quest-grid,
  .hs-taskgear {
    grid-template-columns: 1fr;
  }
}

/* --- 宽容器(容器 >=1000):右栏行囊升为第三列,页签上的「行囊」键让位 --- */
@container (min-width: 1000px) {
  .hs-grid {
    grid-template-columns: 168px minmax(0, 1fr) 232px;
  }
  .hs-grid.is-solo {
    grid-template-columns: minmax(0, 1fr) 232px;
  }
  .hs-dock {
    display: flex;
  }
  .hs-tab.hs-dock-btn {
    display: none;
  }
}

/* 鼠标设备(含窄窗口的桌面)不靠横划取门类:把门类条换成换行铺开,滚轮即可看到全部 */
@media (hover: hover) {
  @container (max-width: 659px) {
    .hs-rail {
      flex-wrap: wrap;
      overflow: visible;
    }
    .hs-skill {
      flex: 1 1 128px;
    }
  }
}
</style>
