<template>
  <GameShell
    ref="shellEl"
    class="hs-shell"
    rules-dialog-class="hs-dialog"
    :title="$t('games.homestead.title')"
    :rules-pages="[
      $t('games.homestead.rules.pagePlay'),
      $t('games.homestead.rules.pageSkill'),
      $t('games.homestead.rules.pageGear'),
      $t('games.homestead.rules.pageNum'),
    ]"
    :fit="false"
    :view-controls="false"
    :head-target="atlasView?.settingsHost"
    body-align="stretch"
  >
    <template #titleExtra>
      <span class="hs-purse hs-token" data-hs-item="COIN" :aria-label="$t('games.homestead.coins') + ' ' + coins.toLocaleString()">
        <span class="hs-purse-unit">{{ $t('games.homestead.coins') }}</span>
        <b>{{ compact(coins) }}</b>
      </span>
      <div id="homestead-nav-dock"></div>
    </template>
    <template #head>
      <el-button
        class="hs-mode-btn hs-sound-button"
        size="small"
        round
        :aria-label="$t('games.homestead.sound.title')"
        :title="$t('games.homestead.sound.title')"
        aria-haspopup="dialog"
        :aria-expanded="soundOpen"
        @click="soundOpen = true"
      >
        <el-icon aria-hidden="true"><Mute v-if="quiet" /><Headset v-else /></el-icon>
        <span class="hs-utility-label">{{ $t('games.homestead.sound.title') }}</span>
      </el-button>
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
        <el-icon aria-hidden="true"><View v-if="textMode" /><Tickets v-else /></el-icon>
        <span class="hs-utility-label">{{ textMode ? $t('games.homestead.textMode.off') : $t('games.homestead.textMode.on') }}</span>
      </el-button>
      <!-- 测试环境调试面板入口(生产 content.devTools=false 时不渲染) -->
      <el-button
        v-if="devTools"
        class="hs-mode-btn"
        size="small"
        round
        type="danger"
        plain
        :title="$t('games.homestead.dev.button')"
        :aria-label="$t('games.homestead.dev.button')"
        @click="devOpen = true"
      >
        <el-icon aria-hidden="true"><Setting /></el-icon>
        <span class="hs-utility-label">{{ $t('games.homestead.dev.button') }}</span>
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
        <li>{{ $t('games.homestead.rules.play7') }}</li>
        <li>{{ $t('games.homestead.rules.play8') }}</li>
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
        <li>{{ $t('games.homestead.workshop.progressHint') }}</li>
        <li>{{ $t('games.homestead.rules.num4') }}</li>
      </ul>
    </template>

    <template #overlay>
      <div id="homestead-action-layer" ref="actionLayer"></div>
      <QueueDialog
        v-if="actionLayer && queueOpen"
        v-model="queueOpen"
        :rows="queueRows"
        :slots="queueSlots"
        :cost="queueExpandCost"
        :coins="coins"
        :busy="busy"
        :move="moveQueueRow"
        :remove="removeQueueRow"
        :change-times="changeQueueTimes"
        :clear="clearQueue"
        :expand="expandQueue"
      >
        <el-button v-if="serviceJob && rushTicket?.qty" :disabled="busy" @click="rushService()">
          {{ $t('games.homestead.serviceJob.rush', { name: rushTicket.name, n: rushTicket.qty }) }}
        </el-button>
      </QueueDialog>
      <MapSiteDialog
        v-if="actionLayer && mapBuilding"
        :row="buildingRows.find((r) => r.code === mapBuilding)"
        :rows="buildingRows"
        v-bind="{ inventory, coins, busy, itemName, upgradeBuilding, hireWorker, investBuilding }"
        @switch="mapBuilding = $event"
        @close="mapBuilding = ''"
        @inspect="inspectItem"
      />
      <SoundSettings v-if="actionLayer" v-model="soundOpen" />
      <HomesteadDialogs
        v-if="actionLayer"
        v-model:offline-open="offlineOpen"
        v-model:report-open="reportOpen"
        v-model:opened-open="openedOpen"
        v-bind="{
          offlineInfo,
          offlineTime,
          offlineItemRows,
          offlineXpRows,
          reportInfo,
          reportName,
          reportSteps,
          reportItems,
          reportGear,
          reportBlueprints,
          openedRows,
          compact,
        }"
      />
      <DevPanel
        v-if="devTools"
        v-model="devOpen"
        v-bind="{
          busy,
          isFullscreen,
          compact,
          coins,
          points,
          maxLevel: devMaxLevel,
          items: devItems,
          skills: devSkills,
          tools: devToolList,
          gears: devGears,
          rarities: devRarities,
          setItem: devSetItem,
          setWallet: devSetWallet,
          setSkill: devSetSkill,
          setTool: devSetTool,
          grantGear: devGrantGear,
          reset: devReset,
        }"
      />
      <ItemGuideDialog
        v-if="actionLayer"
        :guide="guide"
        :item-name="itemName"
        :target-label="targetLabel"
        :has-chain="guideHasChain"
        :can-back="!!guideHistory.length"
        :links="inspection?.links"
        @update:links="inspection.links = $event"
        @choose="choosePiece"
        @back="backToItem"
        @dismiss="dismissGuide"
        @inspect="inspectRelated"
        @jump="guideJump"
        @chain="openChain"
      >
        <GearActions
          v-if="guide?.piece"
          :key="guide.piece.id"
          :inspected="guide.piece"
          :preferred-slot="inspection.slot"
          :now-ms="arenaClock"
          v-bind="{
            itemName,
            inventory,
            upgradeLabel,
            durationText,
            ascendCostText,
            ascendPads,
            ascendPick,
            busy,
            changeStance,
            compact,
            confirmAscend,
            confirmMerge,
            dismantleGear,
            queueFull,
            queueRows,
            gemRows,
            socketGem,
            removeGem,
            mergePick,
            mergePartners,
            openAscend,
            openMerge,
            refineGear,
            rerollCostText,
            rerollGear,
            selectHand,
            sellGear,
            slotRows,
            toggleLock,
            toggleMergePartner,
            togglePad,
            unwearInstance,
            wearGear,
          }"
          v-model:ascend-panel="ascendPanel"
          v-model:merge-panel="mergePanel"
          @supply="openSupply"
          @craft-pad="craftPads"
          @scheduled="viewScheduled"
          @study="studyForTrial"
          @trail="openTrail($event, 'pack')"
          @carry="openCarry"
          @trial="tryEquipment"
          @replace="replaceEquipment"
          @enhance="openGearEnhance"
        />
        <template v-else-if="guide?.tool && guide.tier">
          <p v-if="guide.tool.pending" role="status">{{ guide.tool.pending }}</p>
          <div class="hs-inst-acts">
            <button
              type="button"
              class="hs-mini is-main"
              :disabled="busy"
              @click="guide.wornSlot ? unwearTool(guide.wornSlot) : wearTool(guide.tool, guide.tool.rank ? 'OFF_HAND' : 'WEAPON')"
            >
              {{ $t(guide.wornSlot ? 'games.homestead.guide.unequip' : 'games.homestead.guide.equip') }}
            </button>
            <button
              v-if="guide.tool.maxEnhance > guide.enhance || guide.tool.wornDown"
              class="hs-mini"
              type="button"
              :disabled="busy || !!guide.tool.pending"
              @click="openGearEnhance(guide.code)"
            >
              {{ $t('games.homestead.gear.enhance') }}
            </button>
            <button v-if="guide.wornSlot" class="hs-mini" type="button" @click="replaceEquipment(guide.wornSlot)">
              {{ $t('games.homestead.guide.replace') }}
            </button>
            <button v-if="guide.tool.craftable" class="hs-mini" type="button" @click="guideJump(guide.sources[0].target)">
              {{ $t('games.homestead.gear.craft') }}
            </button>
          </div>
          <details v-if="guide.tool.canCrown">
            <summary>{{ $t('games.homestead.gear.crownTool') }}</summary>
            <button type="button" class="hs-mini" :disabled="busy || !guide.tool.crownOk" @click="crownTool(guide.tool)">
              {{ crownToolCostText }}
            </button>
          </details>
        </template>
        <div v-else-if="guide?.carried" class="hs-inst-acts">
          <button
            type="button"
            class="hs-mini is-main"
            v-if="guide.bag.cap && guide.carried.kind !== 'RESTORE_MP'"
            :disabled="busy || (guide.carried.kind === 'HEAL' && !!aidHint)"
            @click="useCarry(guide.code)"
          >
            {{ guide.carried.kind === 'HEAL' && aidHint ? aidHint : $t('games.homestead.carry.one') }}
          </button>
          <button type="button" class="hs-mini" :disabled="busy" @click="unpackCarry(guide.bag.bag, guide.carried.slot)">
            {{ $t('games.homestead.carry.off') }}
          </button>
          <button v-if="guide.canAdd" type="button" class="hs-mini" :disabled="busy" @click="openCarry(guide.bag.bag, guide.code)">
            {{ $t('games.homestead.carry.add') }}
          </button>
        </div>
        <BagItemActions
          v-else-if="guide?.item"
          :item="guide.item"
          v-bind="{
            aidHint,
            mealQuote,
            bagAvailable,
            mealLimits,
            durationText,
            busy,
            coins,
            compact,
            confirmQty,
            market,
            marketOrders,
            openQty,
            redeemFind,
            qtyMax,
            qtyPanel,
            queueFull,
            serviceEtaText,
          }"
          v-model:qty-value="qtyValue"
          @pack="openCarry"
          @cargo="openCargo"
          @swap-target="qtyPanel.targetItemCode = $event"
        />
        <button
          v-else-if="guide?.kind === 'CURRENCY' && guide.code !== 'COIN'"
          type="button"
          class="hs-mini is-main"
          @click="jumpWallet(guide.code)"
        >
          {{ $t('games.homestead.bagWallet.' + guide.code + '.action') }} ↗
        </button>
        <template v-else-if="guide?.kind === 'CHEST'">
          <p>{{ $t('games.homestead.explore.pointsNow', { n: compact(points) }) }}</p>
          <button type="button" class="hs-mini is-main" @click="openChest(guide.code)">
            {{ $t('games.homestead.bagWallet.CHEST.action') }} ↗
          </button>
        </template>
      </ItemGuideDialog>
      <ItemHoverCard v-if="hoverGuide" :guide="hoverGuide" :anchor="hoverAnchor" />
    </template>

    <div
      class="hs-wrap"
      ref="panelRoot"
      :role="panelKey ? 'dialog' : undefined"
      :aria-modal="panelKey ? 'true' : undefined"
      :aria-label="panelLabel"
      @keydown.tab="cyclePanelFocus"
      :style="headerStyle"
      :data-pane="pane"
      :data-skill="pane === 'WORK' ? activeSkill : undefined"
      :class="{ 'is-text': textMode, 'atlas-ready': atlasReady, 'atlas-open': journalOpen }"
    >
      <SceneAtlas
        :skill-name="skillName"
        v-bind="{ inventory, itemName, bazaarMarkets, regionRows, activeTrip, tripRemaining, questSlotRows }"
        :recipes="content?.actions || []"
        ref="atlasView"
        :buildings="buildingRows"
        :skills="skillRows"
        :pane="pane"
        v-if="atlasReady"
        :open="atlasOpen"
        :queue-count="queueRows.length"
        :queue-slots="queueSlots"
        :repeatable="!!recentWork?.action && !queueRows.length"
        @queue="queueOpen = true"
        @repeat="repeatWork"
        :order-mode="orderMode"
        :field-work="isFieldWork"
        @hide-order="orderMode = ''"
        :activity="villageActivity"
        :player="user.userInfo?.nickname"
        :vitals="workVitals || campaign"
        :arena-clock="arenaClock"
        :gains="workGains"
        :money="compact(coins)"
        :battle="pendingBattle"
        :timer="currentTimer"
        :head="queueRows[0]"
        :buffs="buffRows"
        :action="currentAction"
        :jobs="content?.production?.gatheringJobs || []"
        @visit="visitAtlas"
        @close="atlasOpen = false"
        @resume="resumeAtlas"
      >
        <template #default="{ scene, onSite }">
          <SceneWork
            v-if="!atlasOpen"
            :mode="orderMode"
            :on-site="(onSite && isFieldWork) || !!(lastReceipt && !currentAction && !serviceJob && lastReceipt === scene)"
            :rows="sceneRows"
            :key="orderMode === 'pick' ? pickSession : orderMode"
            :title="skillName(activeSkill)"
            :timer="currentTimer"
            :activity="villageActivity"
            :totals="workTotals"
            :xp="workSkillXp"
            :queue="queueRows"
            :full="queueFull"
            :duration="durationText"
            :start="startAction"
            :enqueue="enqueueAction"
            :stop="stopAction"
            v-bind="{ busy, planWork, skillName }"
            :snapshot="snapshotTime"
            @inspect="inspectWorkItem"
            @details="completeOrder"
            @hide="orderMode = ''"
            @progress="showSceneProgress"
            @pick="stations.includes(activeSkill) ? navigate(activeSkill) : (orderMode = 'pick')"
          />
        </template>
      </SceneAtlas>
      <div v-if="loading" class="hs-state"><el-skeleton :rows="6" animated /></div>
      <div v-else-if="loadError" class="hs-state">
        <p>{{ $t('games.homestead.loadFailed') }}</p>
        <el-button type="primary" @click="loadState">{{ $t('games.homestead.retry') }}</el-button>
      </div>

      <div v-else class="hs-grid" @keydown.esc="closeJournal">
        <button
          v-if="journalOpen"
          data-panel-close
          type="button"
          class="journal-close"
          :aria-label="journalLabels.close"
          @click="atlasOpen = false"
        >
          ×
        </button>
        <SkillRail
          :expansions="expansions"
          :show-village="!textMode"
          :skill-rows="skillRows"
          :professions="professions?.rows"
          :selected="pane === 'DUNGEON' && focusProfession ? 'PROF:' + focusProfession : pane === 'WORK' ? activeSkill : pane"
          :working-skill="workingSkill"
          :badges="navBadges"
          @select="navigate"
        >
          <JobSearch
            v-if="!textMode"
            :content="content"
            :skills="skillRows"
            :tools="toolRows"
            :gear="craftRows"
            :item-name="itemName"
            @choose="locateJob"
          />
        </SkillRail>
        <section :data-pane="pane" class="hs-main" :key="pane === 'WORK' ? activeSkill : pane">
          <JobSearch
            v-if="!textMode"
            :content="content"
            :skills="skillRows"
            :tools="toolRows"
            :gear="craftRows"
            :item-name="itemName"
            @choose="locateJob"
          />
          <IdlePanel
            v-if="pane === 'VILLAGE'"
            :choices="idleChoices"
            :sites="textMode ? [] : buildingRows"
            @site="openSite"
            :skill-name="skillName"
            :item-name="itemName"
            :activity="villageActivity"
            :busy="busy"
            :quest-info="questInfo"
            :queue-rows="queuePending"
            @prepare="prepareVillageWork"
            @select="navigate"
            @enter="enterGame"
            @claim-visitor="claimVisitorRow"
          >
            <template #guide>
              <JourneyGuide v-bind="journeyData" @go="startJourney" />
              <div v-if="villageTrades.length" class="hs-recipe-line village-trades">
                <button type="button" class="hs-mini" v-for="trade in villageTrades" :key="trade.code" @click="navigate(trade.code)">
                  {{ trade.name }} · {{ $t('games.homestead.level', { n: trade.level }) }} ↗
                </button>
                <button type="button" class="hs-mini" :class="{ 'is-main': weeklyReady }" @click="openWeekly">
                  {{ weeklyReady ? $t('games.homestead.growth.allWeeks', { n: weeklyReady }) : $t('games.homestead.tabWeekly') }} ↗
                </button>
              </div>
            </template>
          </IdlePanel>
          <JourneyGuide
            v-else-if="guided && !textMode"
            compact
            :meal-route="guided === 'meal'"
            v-bind="journeyData"
            @go="startJourney"
            @back="navigate('VILLAGE')"
          />
          <details v-if="pane !== 'VILLAGE' && serviceFinds.length" class="hs-inspector">
            <summary>{{ $t('games.homestead.services.findGuide') }}</summary>
            <p>{{ $t('games.homestead.services.findTrigger.' + serviceFinds[0].serviceSkill, { n: serviceFinds[0].interval }) }}</p>
            <div class="hs-recipe-line">
              <button v-for="def in serviceFinds" :key="def.code" class="hs-mini" @click="inspectItem(def.code)">
                {{ itemName(def.code) }}
              </button>
            </div>
          </details>
          <div v-if="pane !== 'WORK' && returnWork && !textMode" class="hs-material-return">
            <button type="button" class="hs-mini" @click="returnToRecipe">
              ← {{ $t('games.homestead.materialsPlan.back', { item: returnWork }) }}
            </button>
          </div>
          <FieldKit
            v-if="['DUNGEON', 'CONVERT', 'TRADE', 'ENHANCE'].includes(pane)"
            v-bind="{
              busy,
              workHands,
              offhandRows,
              slotRows,
              selectHand,
              craftWorkHand,
              loadoutRows,
              skills: skillRows,
              applyLoadout,
            }"
          />
          <template v-if="pane === 'WORK'">
            <div class="hs-work-heading">
              <img
                v-if="!textMode && skillArt[activeSkill]"
                class="hs-heading-art"
                :src="skillArt[activeSkill]"
                alt=""
                width="44"
                height="44"
              />
              <h2>{{ skillRows.find((row) => row.code === activeSkill)?.name }}</h2>
              <span>{{ $t('games.homestead.level', { n: skillRows.find((row) => row.code === activeSkill)?.level }) }}</span>
              <button v-if="riverBenefits" type="button" class="hs-mini" @click="navigate('RIVER')">
                {{ $t('games.homestead.tabRiver') }} · {{ riverBenefits }}
              </button>
              <button
                v-if="skillRows.find((row) => row.code === activeSkill)?.kind === 'GATHER'"
                type="button"
                class="hs-mini"
                @click="openTrail(activeSkill, 'book')"
              >
                {{ $t('games.homestead.tabTrail') }}
                <template v-if="trailSpeeds[activeSkill]">
                  · {{ $t('games.homestead.trailLink.speed', { n: bpToPercent(trailSpeeds[activeSkill]) }) }}</template
                >
                ↗
              </button>
            </div>
            <div v-if="activeTrade && !textMode && (section === 'work' || productionBoard)" class="hs-work-level">
              <progress
                v-if="!activeTrade.maxed"
                :max="activeTrade.need"
                :value="activeTrade.xp"
                :aria-label="$t('games.homestead.growth.fullXp', { xp: activeTrade.xp, total: activeTrade.need })"
              />
              <span>{{
                activeTrade.maxed
                  ? $t('games.homestead.growth.maxed')
                  : $t('games.homestead.growth.next', {
                      n: activeTrade.level + 1,
                      xp: Math.max(0, activeTrade.need - activeTrade.xp).toLocaleString(),
                    })
              }}</span>
            </div>
            <DiscoveryPanel
              v-if="activeTrade?.kind === 'GATHER' && section === 'work' && !textMode"
              :skill="activeSkill"
              :actions="content.actions"
              :progress="discoveryRows"
              :item-name="itemName"
              :busy="busy"
              @claim="claimDiscoveries"
              @work="openDiscoveryJob"
              @inspect="inspectItem"
            />
            <div v-if="returnWork && !textMode" class="hs-material-return">
              <button type="button" class="hs-mini" @click="returnToRecipe">
                ← {{ $t('games.homestead.materialsPlan.back', { item: returnWork }) }}
              </button>
              <button v-if="nextIngredient" type="button" class="hs-mini is-main" @click="openIngredient(nextIngredient)">
                {{ $t('games.homestead.materialsPlan.next', { name: nextIngredient.name, n: Math.min(9999, nextIngredient.remaining) }) }}
              </button>
              <span v-else-if="previousWork?.pane !== 'GEAR' && previousPlan?.bill.length && !previousPlan.steps.length">{{
                $t('games.homestead.materialsPlan.done')
              }}</span>
              <button
                type="button"
                class="hs-mini"
                :aria-label="$t('games.homestead.materialsPlan.clear')"
                :title="$t('games.homestead.materialsPlan.clear')"
                @click="workTrail = []"
              >
                ×
              </button>
            </div>
            <div v-if="sections.length > 1 && !productionBoard" class="hs-work-choices">
              <button
                v-for="part in sections"
                :key="part.key"
                class="hs-filter-chip"
                :aria-pressed="part.key === section"
                :class="{ 'is-on': part.key === section }"
                @click="section = part.key"
              >
                {{ part.name }}
              </button>
            </div>
            <div :class="productionBoard ? 'hs-production' : 'hs-work-host'" :data-focused="!!boardPick || section === 'craft'">
              <ProductionBoard
                v-if="productionBoard"
                :actions="visibleActions"
                :tools="tradeTools"
                :gear="tradeGear"
                :item-name="itemName"
                :selected="boardPick"
                :research="!!research && !!(tradeTools.length || tradeGear.length)"
                @pick="pickProduction"
                @clear="clearProduction"
                :studying="!!craftPane?.studyOpen"
                @study="toggleResearch"
              />
              <div :class="productionBoard ? 'hs-order' : 'hs-work-host'">
                <WorkshopPane
                  :embedded="productionBoard"
                  ref="craftPane"
                  @selection="selectCraft"
                  :item-name="itemName"
                  @inspect="inspectWorkItem"
                  :plan-materials="planMaterials"
                  :restore-craft="restoreCraft"
                  :workshop="activeSkill"
                  @remember="keepOrigin"
                  @supply="openSupply"
                  @trace="traceIngredient"
                  @locate="locateSource"
                  v-if="section === 'craft'"
                  :custom-craft="!!content?.production"
                  :focus="craftFocus"
                  :tools="tradeTools"
                  :gear="tradeGear"
                  :research-focus="researchFocus"
                  :now-ms="arenaClock"
                  v-bind="{
                    busy,
                    craftTool,
                    craftGear,
                    research,
                    researchGear,
                    etaText,
                    queueFull,
                    inventory,
                    coins,
                    durationText,
                    attrsTextOf,
                    skillRows,
                    slotRows,
                    setRows,
                  }"
                />
                <WorkshopPane
                  v-else-if="section === 'gems' || (activeSkill === 'GEMCUTTING' && !actionRows.length)"
                  :tools="[]"
                  :gear="[]"
                  :focus="craftFocus"
                  v-bind="{ itemName, busy, craftGem, gemRows, etaText, queueFull, inventory, coins }"
                  @inspect="inspectItem"
                />
                <template v-else-if="gatheringJobs.length">
                  <GatheringWork
                    :buffs="buffRows"
                    :bonus-provider-names="bonusProviderNames"
                    v-bind="{
                      jobs: gatheringJobs,
                      rows: gatheringRows,
                      itemName,
                      busy,
                      startAction,
                      stopAction,
                      enqueueAction,
                      enqueuePlan,
                      queueSlots,
                      queueFull,
                      queueRows,
                      changeQueueTimes,
                      moveQueueRow,
                      removeQueueRow,
                      initialOrder: pendingOrder,
                      snapshotTime,
                    }"
                    :level="skillRows.find((row) => row.code === activeSkill)?.level"
                    :account="user.userInfo?.id"
                    :materials="content?.production?.materials"
                    :requested-action="pendingWork"
                    :initial-runs="pendingRuns"
                    :initial-seq="pendingSeq"
                    :loadouts="loadoutRows"
                    :initial-loadout="pendingLoadout"
                    :return-work="returnWork"
                    :plan-work="planWork"
                    :eta-text="durationText"
                    @back="returnToRecipe"
                    @trace="traceIngredient"
                    @prepared="pendingWork = ''"
                    @inspect="inspectWorkItem"
                  />
                </template>
                <TextMode
                  v-else-if="textMode"
                  class="hs-text"
                  :blocks="textBlocks"
                  :log-rows="textLogRows"
                  :log-title="$t('games.homestead.textMode.log')"
                  :log-empty="$t('games.homestead.textMode.emptyLog')"
                  @pick="pickText"
                />
                <WorkPane
                  v-else-if="!productionBoard || pendingWork || boardPick"
                  :key="section"
                  :embedded="productionBoard"
                  @selection="boardPick = $event ? 'job:' + $event : ''"
                  :action-rows="visibleActions"
                  :buffs="buffRows"
                  :bonus-provider-names="bonusProviderNames"
                  :initial-work="pendingWork"
                  :initial-runs="pendingRuns"
                  :initial-seq="pendingSeq"
                  :initial-loadout="pendingLoadout"
                  :return-work="returnWork"
                  :plan-work="planWork"
                  :eta-text="durationText"
                  @back="returnToRecipe"
                  @trace="traceIngredient"
                  @prepared="pendingWork = ''"
                  :stage-split="stageSplit"
                  :zone-split="zoneSplit"
                  :loadouts="loadoutRows"
                  :snapshot-time="snapshotTime"
                  :picker="section === 'recycle'"
                  v-bind="{
                    busy,
                    startAction,
                    stopAction,
                    enqueueAction,
                    enqueuePlan,
                    queueSlots,
                    queueFull,
                    queueRows,
                    changeQueueTimes,
                    moveQueueRow,
                    removeQueueRow,
                    initialOrder: pendingOrder,
                  }"
                  @inspect="inspectWorkItem"
                />
              </div>
            </div>
            <StarRoutes
              :pattern-ppm="content?.findRates?.special"
              v-if="activeSkill === 'STARGAZING'"
              :routes="content?.starRoutes || []"
              :progress="starProgress"
              :read="readStars"
              :visit="visitStars"
              v-bind="{ busy, itemName, skillName, expedition }"
            />
          </template>
          <template v-else-if="pane === 'ENHANCE'">
            <h2 class="hs-work-heading">
              <img v-if="!textMode" class="hs-heading-art" :src="skillArt.ENHANCE" alt="" width="44" height="44" />
              {{ skillName('ENHANCE') }}
            </h2>
            <div class="hs-work-choices">
              <button
                v-for="mode in ['enhance', 'salvage']"
                :key="mode"
                class="hs-filter-chip"
                :aria-pressed="serviceMode === mode"
                @click="serviceMode = mode"
              >
                {{ $t('games.homestead.remake.' + mode) }}
              </button>
            </div>
            <WorkshopPane
              v-if="serviceMode !== 'salvage'"
              :item-name="itemName"
              @inspect="inspectItem"
              enhancing
              :focus="enhanceFocus"
              :tools="ownedTools"
              :gear="gearInstRows"
              v-bind="{
                busy,
                queueFull,
                charmQty,
                isCharm,
                toggleCharm,
                enhanceToolRow,
                enhanceGear,
                repairTool,
                repairGear,
                protectionOptions,
                protectionRules,
                serviceEtaText,
              }"
            />
            <template v-else>
              <label class="hs-recipe-line"
                >{{ $t('games.homestead.remake.chooseGear') }}
                <select v-model="salvageId">
                  <option :value="null">—</option>
                  <option v-for="row in salvageGear" :key="row.id" :value="row.id">
                    {{ row.name }} +{{ row.enhance }} · #{{ row.id }}
                  </option>
                </select>
                <button
                  class="hs-mini"
                  type="button"
                  :disabled="busy || !salvageGear.some((row) => row.id === salvageId)"
                  @click="dismantleGear(salvageGear.find((row) => row.id === salvageId))"
                >
                  {{ $t('games.homestead.remake.salvage') }}
                </button>
              </label>
              <WorkPane
                :action-rows="salvageRows"
                :buffs="buffRows"
                :bonus-provider-names="bonusProviderNames"
                :loadouts="loadoutRows"
                picker
                v-bind="{ busy, startAction, stopAction, enqueueAction, queueFull, snapshotTime }"
                @inspect="inspectItem"
              />
            </template>
          </template>
          <div v-if="pane === 'TRADE'" class="hs-work-choices">
            <button
              v-for="mode in ['TRADE', 'CONVERT']"
              :key="mode"
              class="hs-filter-chip"
              :aria-pressed="marketMode === mode"
              @click="changeMarketMode(mode)"
            >
              {{ $t('games.homestead.remake.' + mode) }}
            </button>
          </div>
          <BagPane
            v-if="['BAG', 'CONVERT', 'TRADE'].includes(pane)"
            :key="pane + marketMode"
            :initial-sale="saleFocus"
            :service-mode="pane === 'BAG' ? '' : marketMode"
            :service-art="!textMode && pane !== 'BAG' ? skillArt[pane] : undefined"
            :tool-rows="ownedTools"
            :gear-rows="gearInstRows"
            :service-tool="serviceTool"
            v-bind="{
              bagGroups,
              buffRows,
              mealLimits,
              busy,
              compact,
              itemKinds,
              marketOrders,
              openQty,
              walletRows,
              chestRows,
              offhandRows,
            }"
            @update:qty-value="qtyValue = $event"
            @inspect="inspectItem"
          />
          <WildAdventure
            :find-rates="content?.findRates"
            v-else-if="pane === 'WILD'"
            :key="wildFocus.key"
            :initial-map="wildFocus.map"
            :initial-enemy="wildFocus.enemy"
            :initial-style="wildFocus.style"
            :resume="wildFocus.resume"
            :plan-materials="planMaterials"
            @supply="openSupply"
            @trace="traceIngredient"
            @remember="keepOrigin"
            :revision="wildRevision"
            :trail-revision="trailRevision"
            :resting="campaignResting"
            :gear-name="(code) => pickName(gearMap[code], locale) || code"
            :index="content?.wildIndex"
            :wild-battles="content?.wildBattles"
            v-bind="{ busy, inventory, itemName, skillName, coins, campaign, visitWild, textMode, battleTable, ackBattle }"
            @gear="navigate('GEAR', true)"
            @skills="navigate('SKILLS', true)"
            @trail="openTrail($event || trailSupply?.skill, 'pack', undefined, true)"
            @chain="inspectWorkItem"
            @inspect="inspectWorkItem"
            @work="navigate($event, true)"
            @blueprint="openTrailBlueprint($event, true)"
            @explore="openWildExplore"
          />
          <TrailPane
            :patterns="learnedPatterns"
            :pattern-ppm="content?.findRates?.special"
            v-else-if="pane === 'TRAIL'"
            :key="trailFocus.key"
            @remember="Object.assign(trailFocus, $event)"
            :initial-skill="trailFocus.skill"
            :initial-tab="trailFocus.tab"
            :initial-tier="trailFocus.tab === 'pack' ? trailFocus.step : undefined"
            :initial-chapter="trailFocus.tab === 'book' ? trailFocus.step : undefined"
            :gear-name="(code) => pickName(gearMap[code], locale) || code"
            :stat-name="(code) => t(statKey(code))"
            :monster-name="(code) => pickName(actionMap[code]?.battle, locale) || code"
            v-bind="{ busy, inventory, itemName, skillName, visitTrail, trailRevision, textMode }"
            @inspect="inspectItem"
            @supply="openSupply"
            :initial-batches="trailFocus.batches"
            @work="openTrailWork"
            @hunt="openHunt"
            @gear="navigate('GEAR')"
            @blueprint="openTrailBlueprint"
          />
          <RiverPane
            v-else-if="pane === 'RIVER'"
            :initial-cargo="cargoItem"
            @blueprint="openTrailBlueprint"
            :initial-focus="riverFocus"
            @remember="riverFocus = $event"
            @prepare="({ pane, origin }) => navigate(pane, keepOrigin(origin))"
            v-bind="{ busy, inventory, itemName, skillName, skillRows, visitRiver, riverRevision, snapshotTime, textMode, battleTable }"
            @inspect="inspectItem"
            @chain="openChain"
            @supply="openSupply"
          />
          <template v-else-if="pane === 'CODEX'">
            <PageHead :art="yardPageArt.CODEX" :title="$t('games.homestead.tabCodex')" :desc="$t('games.homestead.pageDesc.CODEX')">
              <span class="hs-page-chip">{{
                $t('games.homestead.codex.counts', { i: codexSummary.items, t: codexSummary.tools, g: codexSummary.gears })
              }}</span>
            </PageHead>
            <details :key="bookSeq" class="hs-blueprints" :open="!!bookFocus">
              <summary>{{ $t('games.homestead.remake.blueprints') }}</summary>
              <BlueprintBook
                :gear="gearInstRows"
                :initial-blueprint="bookFocus"
                :initial-parts="bookParts"
                :initial-use="bookUse"
                @inspect="inspectWorkItem"
                :recipes="craftRows"
                :content="content"
                @locate="locateSource"
                :merge="mergeBlueprint"
                v-bind="{ busy, itemName, gearMap, skillName, snapshotTime, coins, inventory, queueFull }"
                @craft="(entry, source) => openBlueprintCraft(entry, null, keepOrigin(source))"
              />
            </details>
            <CodexPane :entries="codex" @inspect="inspectItem" />
          </template>
          <ChainPane
            v-else-if="pane === 'CHAIN'"
            v-model:focus="chainCode"
            :content="content"
            :entries="codex"
            @inspect="inspectItem"
            @jump="jumpFromChain"
            @craft-gear="openBlueprintCraft"
          />
          <GearPane
            :work-skill="currentAction?.skill"
            :work-action="currentAction?.code"
            :initial-slot="focusSlot"
            :initial-carry="carryFocus"
            :initial-trial="initialTrial"
            :bonus-provider-names="bonusProviderNames"
            @study="studyForTrial"
            v-else-if="pane === 'GEAR'"
            :attribute-summary="attributeSummary"
            :slot-name="slotName"
            v-bind="{
              AUTO_FOCUS,
              applyLoadout,
              autoWear,
              buffRows,
              buildingRows,
              busy,
              carryAutoText,
              carryBags,
              carryables,
              compact,
              craftWorkHand,
              crownMeta,
              crownSet,
              queueFull,
              crownSetCostText,
              filterFamily,
              filterSchool,
              gearFamilies,
              gearSchools,
              gearInstRows,
              gearRows,
              createLoadout,
              loadoutFree,
              loadoutMax,
              loadoutNames,
              loadoutNext,
              loadoutRows,
              offhandRows,
              openGearStats,
              packCarry,
              power,
              saveLoadout,
              sellTotal: gearSellable,
              setLoadoutName,
              setRows,
              skills: skillRows,
              slotRows,
              statSheet,
              statsLoading,
              toolRows,
              wearGear,
              wearTool,
              workHands,
            }"
            v-model:filter-family="filterFamily"
            v-model:filter-school="filterSchool"
            @inspect="inspectItem"
          />
          <HouseRegister v-else-if="pane === 'HONORS'" />
          <SkillsJournal
            v-else-if="pane === 'SKILLS'"
            :skills="skillRows"
            :working="workingSkill"
            :focus="skillFocus"
            :text-mode="textMode"
            @select="navigate"
            ><CombatSkillBoard
              :initial-skill="skillFocus"
              :book-sources="bookSources"
              @locate="locateSource"
              :skills="combatSkills"
              :skill-title-of="(code) => pickName(battleTable?.get(code), locale) || code"
              v-bind="{ busy, skillName, battleTable, saveCombatSlots, learnCombatSkill }"
            />
          </SkillsJournal>
          <ExplorePane
            v-else-if="pane === 'EXPLORE'"
            :initial-region="wildExplore"
            :wild-index="content?.wildIndex"
            :initial-kit="exploreKit"
            :coins="coins"
            :inventory="inventory"
            :item-name="itemName"
            @supply="openSupply"
            @locate="locateSource"
            v-bind="{
              tripTimer,
              tripRemaining,
              activeRegionName,
              activeTrip,
              busy,
              compact,
              dispatch,
              expResetText,
              expedition,
              openReport,
              points,
              power,
              regionRows,
              tripHistory,
            }"
            @goto-shop="navigate('SHOP')"
          />
          <ShopPane
            :initial-market="marketFocus"
            v-else-if="pane === 'SHOP'"
            @inspect="inspectItem"
            @goto="gotoShop"
            v-bind="{
              bazaarGearRows,
              bazaarMarkets,
              bazaarResetText,
              bazaarSellRows,
              busy,
              buyBazaarOffer,
              compact,
              confirmExchange,
              expandQueue,
              openShopQty,
              points,
              queueExpandCost,
              queueMax,
              queueSlots,
              riverOpen,
              sellGear,
              sellItem,
              shopMax,
              shopPanel,
              shopQty,
              shopRows: focusedShops,
            }"
            v-model:shop-qty="shopQty"
          />
          <QuestPane
            v-else-if="pane === 'QUEST'"
            v-bind="{
              abandonQuest,
              acceptQuest,
              setBlockSlot,
              setBlockCombat,
              blockSkillRows,
              blockSkillOptions,
              bpToPercent,
              busy,
              claimQuest,
              questGift,
              coins,
              compact,
              deleteQuest,
              exchangeQuestRow,
              queueFull,
              exchangeRows,
              heldTallies,
              initialTab: questFocus,
              redeemFind,
              index,
              itemName,
              questInfo,
              questResetText,
              questSlotRows,
              refreshQuest,
              serviceEtaText,
              taskGearRows,
              weekly,
              weeklyResetText,
              skillName,
              claimWeekly,
              weeklyFocusSeq,
            }"
            @inspect="inspectItem"
            @go="goQuest"
            @weekly-go="goWeekly"
          />
          <DungeonPane
            :inventory="inventory"
            :find-rates="content?.findRates"
            :focus-profession="focusProfession"
            :learned-patterns="learnedPatterns"
            :victories="victories"
            :carry-bags="carryBags"
            :combat-order="combatSkills?.order"
            :queue-position="queueRows.length + 1"
            :resume-prep="battleDraft"
            @locate="locateSource"
            @go="navigate"
            @blueprint="openTrailBlueprint"
            v-else-if="pane === 'DUNGEON'"
            :wild-index="content?.wildIndex"
            :wild-battles="content?.wildBattles"
            :text-mode="textMode"
            @wild="openWild"
            v-model:tab="dungeonTab"
            :loadouts="loadoutRows"
            @vitals="combatFrame = $event"
            :initial-target="pendingDuel"
            :initial-runs="pendingRuns"
            :initial-seq="pendingSeq"
            :trail-supply="trailSupply"
            @trail="openTrail($event || trailSupply?.skill, 'pack')"
            @prepared="pendingDuel = ''"
            v-bind="{
              campaign,
              professions,
              dungeons,
              difficulties,
              deepDungeons,
              focusMap,
              arenaClock,
              runDungeon,
              pendingBattle,
              stopAction,
              queueDungeon,
              queueFull,
              actionMap,
              gearMap,
              attackStyle,
              coins,
              busy,
              itemName,
              serviceJob,
              battle,
              battleTable,
              ackBattle,
              currentAction,
            }"
            @inspect="inspectWorkItem"
          />
          <YardPane
            v-else-if="pane === 'YARD'"
            v-bind="{
              buildingRows,
              busy,
              upgradeBuilding,
              hireWorker,
              investBuilding,
              coins,
              itemName,
              textMode,
              inventory,
            }"
            :initial-code="yardFocus"
            @enter="atlasView?.choose($event)"
            @apprentices="navigate('APPRENTICE')"
            @supply="openSupply"
            @inspect="inspectItem"
          />
          <ApprenticePane
            v-else-if="pane === 'APPRENTICE'"
            @academy="openAcademy"
            :jobs="content?.production?.gatheringJobs || []"
            :skills="skillRows"
            @assign="assignApprentice"
            :apprentice="apprentice"
            :actions="actionMap"
            :coins="coins"
            :now-ms="apprenticeNow"
            :duration-text="durationText"
            @inspect="inspectItem"
            :busy="busy"
            :skill-name="skillName"
            :item-name="itemName"
            :protection-options="protectionOptions"
            :protection-rules="protectionRules"
            :charm-qty="charmQty"
            @hire="hireApprentice"
            @collect="collectApprentice"
            @dismiss="dismissApprentice"
            @upgrade="upgradeApprentice"
            @pipeline-assign="assignApprenticePipeline"
            @save-pipeline="saveApprenticePipeline"
            @delete-pipeline="deleteApprenticePipeline"
            @expand-pipeline="expandApprenticePipeline"
          />
        </section>
      </div>
      <TextPrompt
        v-if="textMode && !loading && !loadError"
        :recent="pane === 'WORK' && section === 'work' ? '' : textLogRows.at(-1)?.text"
        @run="runTextCommand"
        @exit="setTextMode(false)"
      />
    </div>
  </GameShell>
</template>

<script setup>
// 小院慢生活(放置):页面只做外壳与页签编排,状态与展示行全部来自 useHomestead。
import { useI18n } from 'vue-i18n'
import { Headset, Mute, Setting, Tickets, View } from '@element-plus/icons-vue'
import SceneWork from './homestead/SceneWork.vue'
import { sceneChoices, stations } from './homestead/sceneWork'
import HouseRegister from './homestead/HouseRegister.vue'
import SkillsJournal from './homestead/SkillsJournal.vue'
import MapSiteDialog from './homestead/MapSiteDialog.vue'
import { atlasMessages } from './homestead/atlasMessages'
import { usePanelFocus } from './homestead/usePanelFocus'
import SceneAtlas from './homestead/SceneAtlas.vue'
import { jobTier, trades, locate } from './homestead/sceneAtlas'
import SoundSettings from './homestead/SoundSettings.vue'
import { provideHomesteadAudio } from './homestead/useHomesteadAudio'
import { useWindowMusicStore } from '@/stores/windowMusic'
import { gameMuted } from '@/utils/games/gameSound'
import GameShell from '@/components/games/GameShell.vue'
import TextMode from '@/components/games/TextMode.vue'
import TextPrompt from './homestead/TextPrompt.vue'
import { useHomestead } from './homestead/useHomestead.js'
import { statKey } from '@/utils/games/homesteadStats.js'
import SkillRail from './homestead/SkillRail.vue'
import { headerArt } from './homestead/headerArt'
import IdlePanel from './homestead/IdlePanel.vue'
import { skillArt } from './homestead/skillArt.js'
import ItemGuideDialog from './homestead/ItemGuideDialog.vue'
import GearActions from './homestead/GearActions.vue'
import BagItemActions from './homestead/BagItemActions.vue'
import ItemHoverCard from './homestead/ItemHoverCard.vue'
import { useItemHover } from './homestead/useItemHover.js'
import ProductionBoard from './homestead/ProductionBoard.vue'
import JobSearch from './homestead/JobSearch.vue'
import WorkPane from './homestead/WorkPane.vue'
import BagPane from './homestead/BagPane.vue'
import CodexPane from './homestead/CodexPane.vue'
import ChainPane from './homestead/ChainPane.vue'
import WorkshopPane from './homestead/WorkshopPane.vue'
import GatheringWork from './homestead/GatheringWork.vue'
import StarRoutes from './homestead/StarRoutes.vue'
import BlueprintBook from './homestead/BlueprintBook.vue'
import PageHead from './homestead/PageHead.vue'
import { yardPageArt } from './homestead/yardPageArt'
import { codexCounts } from '@/utils/games/homesteadCodex.js'
import FieldKit from './homestead/FieldKit.vue'
import QueueDialog from './homestead/QueueDialog.vue'
import { useRecentBattle } from './homestead/currentWorkBattle'
import { provideCharacter } from './homestead/characterProfile'
import GearPane from './homestead/GearPane.vue'
import CombatSkillBoard from './homestead/CombatSkillBoard.vue'
import ShopPane from './homestead/ShopPane.vue'
import DungeonPane from './homestead/DungeonPane.vue'
import { apprenticeStock, apprenticeSupplyKey } from '@/utils/games/homesteadApprentice'
import { homesteadBadges } from '@/utils/games/homesteadBadges'
import { provideToolGrowth } from './homestead/toolGrowth'
import JourneyGuide from './homestead/JourneyGuide.vue'
import DiscoveryPanel from './homestead/DiscoveryPanel.vue'
import { scheduledWork, weeklyPlan } from '@/utils/games/homesteadGrowth'
import HomesteadDialogs from './homestead/HomesteadDialogs.vue'
import DevPanel from './homestead/DevPanel.vue'
import { computed, defineAsyncComponent, nextTick, provide, reactive, ref, watch } from 'vue'
import { ElMessage } from '@/utils/overlayFeedback'
import { useUserStore } from '@/stores/user'

const ExplorePane = defineAsyncComponent(() => import('./homestead/ExplorePane.vue'))
const QuestPane = defineAsyncComponent(() => import('./homestead/QuestPane.vue'))
const ApprenticePane = defineAsyncComponent(() => import('./homestead/ApprenticePane.vue'))
const YardPane = defineAsyncComponent(() => import('./homestead/YardPane.vue'))
const RiverPane = defineAsyncComponent(() => import('./homestead/RiverPane.vue'))
const TrailPane = defineAsyncComponent(() => import('./homestead/TrailPane.vue'))
const WildAdventure = defineAsyncComponent(() => import('./homestead/WildAdventure.vue'))
const wildFocus = ref({ key: 0 })
const wildExplore = ref('')
const exploreKit = ref('')
function openWild(map, enemy, style, keep = false) {
  navigate('WILD', keep)
  wildFocus.value = { key: wildFocus.value.key + 1, map, enemy, style }
}
function openWildExplore(region) {
  navigate('EXPLORE', true)
  wildExplore.value = region
}
const riverFocus = ref(null)
const questFocus = ref('')
const weeklyFocusSeq = ref(0)
const saleFocus = ref(null)
const shopFocus = ref('')
const riverOpen = computed(() => !!expansions.value?.RIVER?.open)
const focusedShops = computed(() => {
  const rows = shopRows.value
  const match = rows.find((row) => row.code === shopFocus.value)
  return match ? [match, ...rows.filter((row) => row !== match)] : rows
})
const codexSummary = computed(() => codexCounts(codex.value))
const focusSlot = ref('')
const initialTrial = ref(null)
const researchFocus = ref(0)
const trailFocus = ref({ key: 0 })
const skillFocus = ref('')
const bookSeq = ref(0)
const bookFocus = ref('')
const bookParts = ref(null)
const bookUse = ref('')
function openTrail(skill, tab, step, keep = false) {
  navigate('TRAIL', keep)
  trailFocus.value = { key: trailFocus.value.key + 1, skill, tab, step }
}
function openTrailWork(skill, remaining, goal) {
  if (remaining > 0) return openWorkGoal({ skill, target: remaining, progress: 0 }, goal)
  navigate(skill)
  section.value = 'work'
}
function openTrailBlueprint(code, keep = false) {
  navigate('CODEX', keep)
  bookFocus.value = code
  bookSeq.value++
}
const cargoItem = ref('')
function openCargo(code) {
  navigate('RIVER')
  cargoItem.value = code
}
/** 物品页货币格 → 对应兑换去处;铜板没有专属商店,只展示说明 */
function jumpWallet(code) {
  if (code === 'EXPLORE_POINTS') {
    navigate('SHOP')
    return
  }
  if (code === 'TASK_TOKEN' || code === 'QUEST_POINTS') {
    navigate('QUEST')
    if (pane.value === 'QUEST') questFocus.value = code === 'TASK_TOKEN' ? 'exchange' : 'quest'
    return
  }
  if (code === 'TICKETS' || code === 'SHELLS') {
    navigate('RIVER')
    if (pane.value === 'RIVER') riverFocus.value = { tab: code === 'TICKETS' ? 'cargo' : 'voyageShop' }
  }
}
/** 物品页宝箱格 → 集市并置顶对应宝箱 */
function openChest(code) {
  navigate('SHOP')
  if (pane.value === 'SHOP') shopFocus.value = code
}
/** 集市商铺总览 → 其他商店页面(保持原页面,只做跳转与定位) */
function gotoShop(target) {
  if (target === 'QUEST_EXCHANGE') {
    navigate('QUEST')
    if (pane.value === 'QUEST') questFocus.value = 'exchange'
  } else if (target === 'RIVER_SHOP' || target === 'RIVER_CARGO') {
    navigate('RIVER')
    if (pane.value === 'RIVER') riverFocus.value = { tab: target === 'RIVER_CARGO' ? 'cargo' : 'voyageShop' }
  }
}

const {
  attributeSummary,
  snapshotTime,
  visitRiver,
  visitTrail,
  visitWild,
  expansions,
  wildRevision,
  campaignResting,
  trailSpeeds,
  trailSupply,
  trailRevision,
  riverRevision,
  victories,
  ferryStarted,
  learnedPatterns,
  trailDelivered,
  trailWood,
  riverBenefits,
  campaign,
  professions,
  dungeons,
  difficulties,
  deepDungeons,
  arenaClock,
  runDungeon,
  queueDungeon,
  actionMap,
  gearMap,
  battle,
  combatSkills,
  bookSources,
  battleTable,
  dungeonTab,
  ackBattle,
  saveCombatSlots,
  learnCombatSkill,
  skillName,
  AUTO_FOCUS,
  loadState,
  pickName,
  bpToPercent,
  dismantleGear,
  sellGear,
  sellItem,
  inspection,
  targetLabel,
  walletRows,
  chestRows,
  crownTool,
  crownToolCostText,
  guide,
  guideFor,
  codex,
  content,
  inspectItem,
  planMaterials,
  planWork,
  serviceFinds,
  gearInstRows,
  gearSellable,
  locale,
  shellEl,
  isFullscreen,
  loading,
  loadError,
  busy,
  pane,
  selectedSkill,
  gatheringJobs,
  gatheringRows,
  discoveryRows,
  claimDiscoveries,
  salvageRows,
  starProgress,
  readStars,
  visitStars,
  mergeBlueprint,
  changeStance,
  inventory,
  assignApprentice,
  filterFamily,
  filterSchool,
  offlineOpen,
  offlineInfo,
  reportOpen,
  reportInfo,
  openedOpen,
  loadoutNames,
  setLoadoutName,
  coins,
  points,
  power,
  attackStyle,
  index,
  compact,
  gearFamilies,
  gearSchools,
  rerollCostText,
  crownMeta,
  crownSetCostText,
  itemName,
  slotName,
  attrsTextOf,
  skillRows,
  currentAction,
  workingSkill,
  activeSkill,
  workSkillXp,
  workGains,
  workTotals,
  bonusProviderNames,
  idleChoices,
  currentMaterialsOut,
  currentTimer,
  rushTicket,
  rushService,
  serviceJob,
  serviceKindText,
  serviceTargetName,
  serviceEtaText,
  etaText,
  durationText,
  buffRows,
  mealLimits,
  mealQuote,
  aidHint,
  bagAvailable,
  actionRows,
  market,
  marketOrders,
  bazaarMarkets,
  bazaarResetText,
  bazaarSellRows,
  bazaarGearRows,
  buyBazaarOffer,
  bagGroups,
  itemKinds,
  carryBags,
  carryables,
  carryAutoText,
  toolRows,
  workHands,
  offhandRows,
  craftWorkHand,
  selectHand,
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
  upgradeLabel,
  openAscend,
  togglePad,
  ascendCostText,
  confirmAscend,
  mergePanel,
  mergePick,
  mergePartners,
  openMerge,
  toggleMergePartner,
  confirmMerge,
  enhanceFocus,
  craftRows,
  gemRows,
  research,
  researchGear,
  buildingRows,
  expedition,
  activeTrip,
  activeRegionName,
  tripTimer,
  tripRemaining,
  expResetText,
  questInfo,
  questResetText,
  questSlotRows,
  blockSkillRows,
  blockSkillOptions,
  taskGearRows,
  exchangeRows,
  acceptQuest,
  claimQuest,
  abandonQuest,
  refreshQuest,
  deleteQuest,
  setBlockSlot,
  setBlockCombat,
  claimVisitorRow,
  questGift,
  exchangeQuestRow,
  apprentice,
  hireApprentice,
  collectApprentice,
  dismissApprentice,
  upgradeApprentice,
  assignApprenticePipeline,
  saveApprenticePipeline,
  deleteApprenticePipeline,
  expandApprenticePipeline,
  weekly,
  weeklyResetText,
  claimWeekly,
  regionRows,
  shopRows,
  loadRiverWallet,
  tripHistory,
  reportName,
  reportSteps,
  reportItems,
  reportGear,
  reportBlueprints,
  openedRows,
  offlineTime,
  offlineItemRows,
  offlineXpRows,
  startAction,
  enqueueAction,
  enqueuePlan,
  expandQueue,
  moveQueueRow,
  removeQueueRow,
  changeQueueTimes,
  clearQueue,
  queueRows,
  queueSlots,
  queueMax,
  queueExpandCost,
  queueFull,
  stopAction,
  qtyPanel,
  qtyValue,
  shopPanel,
  shopQty,
  openQty,
  redeemFind,
  qtyMax,
  confirmQty,
  openShopQty,
  shopMax,
  confirmExchange,
  useCarry,
  craftTool,
  upgradeBuilding,
  hireWorker,
  investBuilding,
  craftGear,
  enhanceGear,
  repairGear,
  enhanceToolRow,
  repairTool,
  wearGear,
  wearTool,
  unwearTool,
  unwearInstance,
  toggleLock,
  rerollGear,
  refineGear,
  craftGem,
  socketGem,
  removeGem,
  crownSet,
  autoWear,
  saveLoadout,
  applyLoadout,
  createLoadout,
  loadoutFree,
  loadoutMax,
  loadoutNext,
  statSheet,
  statsLoading,
  openGearStats,
  dispatch,
  openReport,
  packCarry,
  protectionOptions,
  protectionRules,
  unpackCarry,
  textMode,
  setTextMode,
  textBlocks,
  textLogRows,
  onTextPick,
  runTextCommand,
  devTools,
  devMaxLevel,
  devRarities,
  devItems,
  devSkills,
  devToolList,
  devGears,
  devSetItem,
  devSetWallet,
  devSetSkill,
  devSetTool,
  devGrantGear,
  devReset,
} = useHomestead((before, after) => sound.reward(before, after))
const { hoverGuide, hoverAnchor } = useItemHover(guideFor)
provideToolGrowth(toolRows, content)
const apprenticeNow = computed(() => Math.floor(arenaClock.value / 1000) * 1000)
provide(apprenticeSupplyKey, {
  stock: computed(() => apprenticeStock(apprentice.value, actionMap.value, apprenticeNow.value)),
  collect: collectApprentice,
  skillName,
})
/** 主导航红点:任务(含周常)/福袋、学徒产出、今日访客与采集发现 */
const navBadges = computed(() =>
  homesteadBadges({
    questInfo: questInfo.value,
    questSlots: questSlotRows.value,
    apprentice: apprentice.value,
    actions: actionMap.value,
    nowMs: apprenticeNow.value,
    weekly: weekly.value,
    discoveries: discoveryRows.value,
    contentActions: content.value?.actions,
  }),
)
const atlasOpen = ref(false)
const orderMode = ref('')
const pickSession = ref(0)
const sceneTier = ref(0)
const lastReceipt = ref('')
const isFieldWork = computed(
  () =>
    !!currentAction.value &&
    !currentAction.value.battle &&
    !queueRows.value[0]?.foodOrder &&
    [...stations, ...trades].includes(currentAction.value.skill),
)
const sceneRows = computed(() =>
  orderMode.value ? sceneChoices(actionRows.value, content.value?.production?.gatheringJobs || [], sceneTier.value) : [],
)
function pickScene(skill, tier = 0, mode = 'pick') {
  selectedSkill.value = skill
  sceneTier.value = tier
  if (mode === 'pick') pickSession.value++
  atlasOpen.value = false
  orderMode.value = mode
}
function showSceneProgress() {
  const job = currentAction.value
  if (isFieldWork.value)
    pickScene(job.skill, trades.includes(job.skill) ? jobTier(job, content.value?.production?.gatheringJobs || []) : 0, 'progress')
  else if (job || serviceJob.value || pendingBattle.value) resumeAtlas()
  else orderMode.value = 'progress'
}
function completeOrder() {
  orderMode.value = ''
  queueOpen.value = true
}
watch(currentAction, (now, old) => {
  if (now) lastReceipt.value = ''
  if (now && orderMode.value === 'progress' && isFieldWork.value) showSceneProgress()
  if (!now && old && !old.battle && [...stations, ...trades].includes(old.skill))
    lastReceipt.value = locate(old, content.value?.production?.gatheringJobs || [])
})
watch(textMode, () => {
  orderMode.value = ''
})

const atlasReady = computed(() => !loading.value && !loadError.value && !textMode.value)
const journalOpen = computed(() => atlasReady.value && atlasOpen.value)
const journalLabels = computed(() => atlasMessages[locale.value] || atlasMessages.en)
const atlasView = ref(null)
const panelKey = computed(() =>
  journalOpen.value ? (pane.value === 'WORK' ? 'WORK:' + activeSkill.value : pane.value) : atlasView.value?.panelName || '',
)
const panelLabel = computed(() => {
  if (!panelKey.value) return undefined
  if (journalOpen.value && pane.value === 'WORK') return skillName(activeSkill.value)
  if (panelKey.value === 'pick') return skillName(activeSkill.value)
  if (panelKey.value === 'progress') return journalLabels.value.work
  return journalLabels.value[panelKey.value] || t('games.homestead.title')
})
const { panelRoot, cyclePanelFocus } = usePanelFocus(panelKey)
function closeJournal(event) {
  if (journalOpen.value && !event.defaultPrevented) {
    event.preventDefault()
    event.stopPropagation()
    atlasOpen.value = false
  }
}
function resumeAtlas() {
  if (isFieldWork.value)
    return pickScene(
      currentAction.value.skill,
      trades.includes(currentAction.value.skill) ? jobTier(currentAction.value, content.value?.production?.gatheringJobs || []) : 0,
      'progress',
    )
  enterGame(currentAction.value?.battle ? 'DUNGEON' : undefined)
}
const mapBuilding = ref('')
const marketFocus = ref('')
function visitAtlas(target) {
  const [kind, code, tier] = target.split(':')
  if (kind === 'chain') return openChain(code)
  if (kind === 'item') return inspectWorkItem(code)
  if (kind === 'WEEKLY') return openWeekly()
  if (kind === 'slot') return goQuest(questSlotRows.value.find((row) => row.slot === Number(code)))
  if (kind === 'recipe') return openWorkAction(code, tier)
  if (kind === 'dock') {
    navigate('RIVER')
    if (pane.value === 'RIVER') riverFocus.value = { tab: code }
    return
  }
  if (kind === 'site') {
    openSite(code)
    return
  }
  if (kind === 'stall') {
    navigate('SHOP')
    marketFocus.value = code
    return
  }
  if (kind === 'trip') {
    navigate('EXPLORE')
    wildExplore.value = code
    return
  }
  if (kind === 'sail') {
    navigate('RIVER')
    riverFocus.value = { tab: 'voyage', route: code }
    return
  }
  if (kind === 'w') return openWild(Number(code))
  if (kind === 'd') {
    navigate('DUNGEON')
    pendingDuel.value = ''
    dungeonTab.value = 'FIELD'
    focusMap.value = code
    return
  }
  if (kind === 'z') return pickScene(code, Number(tier))
  navigate(target)
}
const yardFocus = ref('')

const { t } = useI18n()
watch(textMode, (on) => {
  if (on && pane.value === 'VILLAGE') pane.value = 'WORK'
})
const villageActivity = computed(() => {
  if (currentAction.value) {
    return {
      name: queueRows.value[0]?.foodOrder ? queueRows.value[0].name : pickName(currentAction.value, locale.value),
      skill: currentAction.value.skill,
      loadoutName: queueRows.value?.[0]?.loadoutName || '',
      paused: currentMaterialsOut.value,
    }
  }
  if (serviceJob.value) {
    return {
      skill: serviceJob.value.kind,
      name: [serviceKindText(serviceJob.value.kind), serviceTargetName.value].filter(Boolean).join(' · '),
      loadoutName: queueRows.value?.[0]?.loadoutName || '',
      paused: false,
    }
  }
  return null
})
const playerMusic = useWindowMusicStore()
const soundOpen = ref(false)
const sound = provideHomesteadAudio({
  shellEl,
  pane,
  activeSkill,
  activity: villageActivity,
  otherMusic: computed(() => playerMusic.playing),
})
const quiet = computed(
  () =>
    gameMuted.value ||
    ((!sound.settings.music || !sound.settings.musicVolume) && (!sound.settings.effects || !sound.settings.effectsVolume)),
)
const actionLayer = ref(null)
/** 工料谱当前聚焦的物品:从物品详情跳过来时先落在这里,换页回来还在 */
const chainCode = ref('')
/** 工料谱只覆盖物品:工具与装备的详情不挂「查看完整链路」入口 */
const guideHasChain = computed(() => guide.value?.kind === 'ITEM' && guide.value.category !== 'BOOK')
/** 调试面板开关(仅测试环境按钮可见) */
const devOpen = ref(false)
const ownedTools = computed(() => toolRows.value.filter((row) => row.tier > 0))
const tradeTools = computed(() => toolRows.value.filter((row) => row.craftable && row.craftSkill === activeSkill.value))
/** 服务页(换物/换钱)也露出本门助手工具:没制作时显示待制作,制作了显示阶位与加成 */
const serviceTool = computed(() => {
  if (!['CONVERT', 'TRADE'].includes(pane.value)) return null
  return toolRows.value.find((row) => row.skill === marketMode.value) || toolRows.value.find((row) => row.skill === 'TRADE') || null
})
/** 小院的等待清单不重复展示工作条的当前一件。
 * 队头是战斗任务时没有「正在做」的动作码,队头也要列出来(标待开打),否则玩家看不到它在排。 */
const queuePending = computed(() => {
  const rows = queueRows.value || []
  return rows[0]?.battle ? rows : rows.slice(1)
})
/** 战斗在队头时，工作栏也保留场次和停止入口。 */
const pendingBattle = computed(() => (queueRows.value?.[0]?.battle && !currentAction.value ? queueRows.value[0] : null))
const heldTallies = computed(() => bagGroups.value.flatMap((group) => group.rows).filter((item) => item.serviceSkill === 'CONVERT'))
const tradeGear = computed(() => craftRows.value.filter((row) => row.craftSkill === activeSkill.value))
const section = ref('work')
const craftFocus = ref('')
const marketMode = ref('TRADE')
const serviceMode = ref('enhance')
const headerStyle = computed(() => {
  if (textMode.value) return
  const image = headerArt(pane.value, activeSkill.value, marketMode.value, serviceMode.value)
  return image ? { '--hs-scene': `url("${image}")` } : undefined
})
const salvageId = ref(null)
const salvageGear = computed(() =>
  gearInstRows.value.filter((row) => !row.wornSlot && !row.locked && !row.pending && !row.reservedForMerge),
)
function changeMarketMode(mode) {
  marketMode.value = mode
  qtyPanel.value = null
}
async function openBlueprintCraft(entry, draft = null, keep = false) {
  navigate(entry.workshop, !!draft || keep || (['CHAIN', 'CODEX'].includes(pane.value) && !!previousWork.value))
  restoreCraft.value = draft
  await nextTick()
  section.value = entry.workshop === 'GEMCUTTING' && gemRows.value.some((gem) => gem.code === entry.output) ? 'gems' : 'craft'
  craftFocus.value = entry.output
}
/** 从任务板「前往」跳到战斗页时,让战斗页先选上这张地图 */
const focusMap = ref('')
const focusProfession = ref('')
const user = useUserStore()
provideCharacter(user, slotRows, skillName)
watch(
  [() => professions.value?.migrated, pane, () => user.userInfo?.id],
  ([migrated, currentPane, userId]) => {
    if (!userId) return
    const key = 'ihomy:homestead:profession-migration:' + userId
    const status = localStorage.getItem(key)
    if (status === 'seen') return
    if (migrated && !status) localStorage.setItem(key, 'pending')
    if (currentPane === 'DUNGEON' && (migrated || status === 'pending')) {
      localStorage.setItem(key, 'seen')
      ElMessage.info(t('games.homestead.professions.migrated'))
    }
  },
  { immediate: true },
)
const sections = computed(() => {
  const parts = [{ key: 'work', name: t('games.homestead.tabWork') }]
  if (activeSkill.value === 'GEMCUTTING' && actionRows.value.length && gemRows.value.length) {
    parts.push({ key: 'gems', name: t('games.homestead.category.GEM') })
  }
  if (activeSkill.value === 'SALVAGE' && !textMode.value) parts.push({ key: 'recycle', name: t('games.homestead.workshop.recycle') })
  if (tradeTools.value.length || tradeGear.value.length) parts.push({ key: 'craft', name: t('games.homestead.workshop.makeGear') })
  return parts
})
const activeTrade = computed(() => skillRows.value.find((s) => s.code === activeSkill.value))
function openDiscoveryJob(job, runs = 0) {
  openWorkAction(job.skill, job.code, runs, null, true)
}
const queueOpen = ref(false)
const recentWork = ref(null)
const { recentBattle } = useRecentBattle(campaign, pendingBattle)
const combatFrame = ref(null)
const workVitals = computed(() =>
  recentBattle.value && combatFrame.value && combatFrame.value.id === battle.value?.id ? combatFrame.value : recentBattle.value,
)
watch(
  [villageActivity, () => queueRows.value[0]],
  ([active, head]) => {
    if (head?.battle) {
      recentWork.value = null
      return
    }
    if (!active && !head) return
    const canRepeat = currentAction.value && !head?.foodOrder && !head?.service
    recentWork.value = {
      name: active?.name || head?.name,
      skill: active?.skill,
      action: canRepeat ? currentAction.value.code : null,
      times: head?.times || 0,
      loadout: head?.loadout || null,
    }
  },
  { immediate: true },
)
watch([pane, activeSkill, textMode], () => {
  if (!queueRows.value.length && !villageActivity.value) recentWork.value = null
})
function repeatWork() {
  const prior = recentWork.value
  if (prior?.action && !queueRows.value.length) openWorkAction(prior.skill, prior.action, prior.times, prior.loadout, true)
}
function viewScheduled() {
  if (inspection.value) dismissGuide()
  ElMessage.info(t('games.homestead.prepStatus.scheduled'))
  queueOpen.value = true
}
function openWeekly() {
  navigate('QUEST')
  if (pane.value !== 'QUEST') return
  questFocus.value = 'quest'
  weeklyFocusSeq.value++
}
function goWeekly(row) {
  openWorkGoal(row)
}
function openWorkGoal(row, goal) {
  const from = pane.value
  navigate(row.skill)
  if (pane.value !== 'WORK') return
  section.value = 'work'
  if (activeTrade.value?.kind === 'SERVICE' && !actionRows.value.length) return
  const left = row.target - row.progress
  if (left > 0 && scheduledWork(actionRows.value, queueRows.value, left) >= left) {
    navigate(from)
    return viewScheduled()
  }
  const job = weeklyPlan(row, actionRows.value, inventory.value, queueRows.value, goal && recipeFor(goal).steps)
  if (goal) workTrail.value.push(goal)
  if (job) openWorkAction(job.skill, job.code, job.runs, null, true)
}
const visibleActions = computed(() =>
  actionRows.value.filter((row) => {
    // 战斗只从战斗页发起,工作清单里不再列(入口合并)
    if (row.battle) return false
    return row.code.startsWith('RECYCLE_') === (section.value === 'recycle')
  }),
)
// 加工按成品作用分组，采集按场景分组。
const stageSplit = computed(() => ['PROCESS', 'REFINE'].includes(skillRows.value.find((row) => row.code === activeSkill.value)?.kind))
// 采集技能按地区分块:先挑地区,再挑这一带的活(见 WorkPane)
const zoneSplit = computed(() => skillRows.value.find((row) => row.code === activeSkill.value)?.kind === 'GATHER')
const productionBoard = computed(
  () => stageSplit.value && !textMode.value && !gatheringJobs.value.length && activeSkill.value !== 'GEMCUTTING',
)
const boardPick = ref('')
const craftPane = ref(null)
function toggleResearch() {
  if (craftPane.value?.studyOpen) {
    if (boardPick.value) craftPane.value.studyOpen = false
    else clearProduction()
    return
  }
  openResearch(activeSkill.value, research.value.next?.tier || research.value.tier)
}
function clearProduction() {
  boardPick.value = ''
  craftFocus.value = ''
  researchFocus.value = 0
  section.value = 'work'
  pendingWork.value = ''
}
function selectCraft(code) {
  if (!code) return clearProduction()
  boardPick.value = 'craft:' + code
}
function pickProduction(node) {
  restoreCraft.value = null
  researchFocus.value = 0
  if (node.stage === 3) {
    section.value = 'craft'
    craftFocus.value = node.code
    return
  }
  section.value = 'work'
  craftFocus.value = ''
  pendingOrder.value = null
  pendingRuns.value = 0
  pendingLoadout.value = null
  pendingSeq.value++
  pendingWork.value = node.code
}
function locateJob(row) {
  if (row.craft) return openBlueprintCraft({ workshop: row.skill, output: row.code })
  openWorkAction(row.skill, row.code)
}
const guideHistory = ref([])
const guideOrigin = ref(null)
const workTrail = ref([])
const pendingLoadout = ref(null)
const pendingOrder = ref(null)
const restoreCraft = ref(null)
const previousWork = computed(() => workTrail.value.at(-1))
const returnWork = computed(() => {
  const row = previousWork.value
  return row ? row.name + (!row.pane && row.runs > 0 ? ' ×' + row.runs : '') : ''
})
function recipeFor(origin) {
  return origin.craft || origin.pane ? planMaterials(origin.inputs, origin.runs) : planWork(origin.code, origin.runs)
}
const previousPlan = computed(() => (previousWork.value ? recipeFor(previousWork.value) : null))
const nextIngredient = computed(() => previousPlan.value?.steps.find((step) => step.action && step.state === 'READY' && step.remaining > 0))
function inspectWorkItem(item, origin) {
  guideOrigin.value = origin || null
  guideHistory.value = []
  inspectItem(item)
}
function inspectRelated(item) {
  if (!item || item === inspection.value?.code) return
  if (inspection.value) guideHistory.value.push(inspection.value)
  qtyPanel.value = null
  inspectItem(item)
}
function backToItem() {
  qtyPanel.value = null
  inspection.value = guideHistory.value.pop()
}
function choosePiece(id) {
  inspection.value.id = id
  ascendPanel.value = 0
  mergePanel.value = 0
}
function dismissGuide() {
  inspection.value = null
  guideOrigin.value = null
  guideHistory.value = []
  qtyPanel.value = null
  ascendPanel.value = 0
  mergePanel.value = 0
}
watch(guide, (current) => {
  if (!current && inspection.value) dismissGuide()
})
// 追踪材料返回、任务升阶和详情内的升品/合并都定位到同一件。
watch([ascendPanel, mergePanel], ([ascend, merge]) => {
  const id = ascend || merge
  if (!id || id === inspection.value?.id) return
  const piece = gearInstRows.value.find((row) => row.id === id)
  if (piece) inspectItem(piece)
})
function tryEquipment(piece, slot) {
  navigate('GEAR')
  initialTrial.value = { id: piece.id, slot }
}
async function replaceEquipment(slot) {
  navigate('GEAR')
  await nextTick()
  focusSlot.value = slot
}
function craftPads(piece, runs, goal) {
  keepOrigin(goal)
  openBlueprintCraft({ workshop: piece.craftSkill, output: piece.code }, { code: piece.code, runs, selections: {}, replace: false })
}
// 点击缺少的材料也先看详情。点来源时再按原配方计算要补的数量。
function openSupply(item, goal) {
  if (!inspection.value) return inspectWorkItem(item, goal)
  guideOrigin.value = goal
  inspectRelated(item)
}
function keepOrigin(origin) {
  if (!origin) return false
  if (origin !== previousWork.value) workTrail.value.push({ ...origin, skill: origin.skill || activeSkill.value })
  return true
}
function traceIngredient(origin, step) {
  if (step.remaining === 0 && (step.pending || step.endless || step.covered)) return viewScheduled()
  const prior = workTrail.value.findIndex((row) => row.code === step.action.code)
  if (prior >= 0) {
    workTrail.value = workTrail.value.slice(0, prior + 1)
    returnToRecipe()
    return
  }
  if (origin.code !== step.action.code) keepOrigin(origin)
  openIngredient(step)
}
function openIngredient(step) {
  openWorkAction(step.action.skill, step.action.code, step.remaining || step.runs, null, true)
}
function trialOrigin(piece, slot) {
  return { pane: 'GEAR', focus: { id: piece.id, slot }, name: piece.name, inputs: [], runs: 1 }
}
function studyForTrial(piece, slot) {
  keepOrigin(trialOrigin(piece, slot))
  openResearch(piece.craftSkill, piece.band)
}
async function openResearch(skill, tier = 0) {
  const valid = (code) => craftRows.value.some((row) => row.craftSkill === code) || toolRows.value.some((row) => row.craftSkill === code)
  const workshop = valid(activeSkill.value) ? activeSkill.value : craftRows.value[0]?.craftSkill
  if (!valid(skill)) skill = workshop
  if (!skill && !workshop) return
  navigate(skill || workshop, true)
  boardPick.value = ''
  researchFocus.value = tier
  section.value = 'work'
  await nextTick()
  section.value = 'craft'
}
function returnToRecipe() {
  const origin = workTrail.value.pop()
  if (!origin) return
  if (origin.pane === 'RESEARCH') return openResearch(origin.focus, origin.tier)
  if (origin.pane) {
    navigate(origin.pane, true)
    if (origin.pane === 'GEAR') {
      const { id, upgrade, pads, partner } = origin.focus
      if (upgrade === 'ascend') {
        ascendPanel.value = id
        ascendPick.value = pads.filter((pad) => ascendPads.value.some((piece) => piece.id === pad))
      } else if (upgrade === 'merge') {
        mergePanel.value = id
        mergePick.value = mergePartners.value.some((piece) => piece.id === partner) ? partner : 0
      } else initialTrial.value = origin.focus
    }
    if (origin.pane === 'WILD') wildFocus.value = { ...origin.focus, resume: origin.focus, key: wildFocus.value.key + 1 }
    if (origin.pane === 'EXPLORE') {
      wildExplore.value = origin.focus.area
      exploreKit.value = origin.focus.kit
    }
    if (origin.pane === 'SKILLS') skillFocus.value = origin.focus
    if (origin.pane === 'CODEX') {
      bookSeq.value++
      bookFocus.value = origin.focus.code
      bookParts.value = origin.focus.parts
      bookUse.value = origin.focus.use
    }
    if (origin.pane === 'YARD') yardFocus.value = origin.focus
    if (origin.pane === 'RIVER') riverFocus.value = origin.focus
    if (origin.pane === 'DUNGEON') {
      dungeonTab.value = 'FIELD'
      pendingDuel.value = ''
      focusMap.value = ''
      battleDraft.value = { ...origin.focus }
    }
    if (origin.pane === 'TRAIL') trailFocus.value = { ...origin.focus, key: trailFocus.value.key + 1 }
    return
  }
  if (origin.craft) return openBlueprintCraft({ workshop: origin.skill, output: origin.code }, origin)
  openWorkAction(origin.skill, origin.code, origin.runs, origin.loadout, true, origin.order)
}
const pendingWork = ref('')
/** 任务「前往」预填的执行次数与自增序号(同一项工作连点两次也能生效) */
const pendingRuns = ref(0)
const pendingSeq = ref(0)
/** 任务「前往」指向的战斗目标(怪物码或首领),DungeonPane 据此选图与预填场次 */
const pendingDuel = ref('')
const battleDraft = ref(null)
watch(
  [textMode, pane],
  ([text, currentPane]) => {
    if (text && currentPane === 'VILLAGE') pane.value = 'WORK'
  },
  { immediate: true },
)
const weeklyReady = computed(() => weekly.value.rows?.filter((r) => !r.claimed && r.progress >= r.target).length || 0)
const villageTrades = computed(() =>
  skillRows.value
    .filter((skill) => skill.level >= (content.value?.tierLevels?.[1] || 13))
    .sort((a, b) => b.level - a.level || b.percent - a.percent)
    .slice(0, 3),
)
const journeyData = reactive({
  content,
  inventory,
  coins,
  toolRows,
  buildingRows,
  ferryStarted,
  expansions,
  trailDelivered,
  trailWood,
  gearInstRows,
  craftRows,
  combatSkills,
  power,
  victories,
  campaign,
  itemName,
  carryBags,
  marketOrders,
  bagGroups,
  currentAction,
})
const guided = ref('')
function startJourney(goal) {
  followGoal(goal)
  guided.value = goal.name || ''
}
function followGoal(goal) {
  if (goal.action && currentAction.value?.code === goal.code) {
    navigate(goal.skill)
    section.value = 'work'
    return
  }
  if (goal.action) return prepareVillageWork(goal)
  if (goal.craft) return openBlueprintCraft({ workshop: goal.craft, output: goal.tool })
  if (goal.pane === 'DUNGEON') {
    dungeonTab.value = 'FIELD'
    pendingDuel.value = goal.target || ''
    if (goal.target) {
      pendingRuns.value = 1
      pendingSeq.value += 1
    }
    focusMap.value = ''
  }
  if (goal.pane === 'TRAIL') return openTrail('WOOD', 'book', 1)
  if (goal.pane === 'RIVER') riverFocus.value = null
  navigate(goal.pane)
  if (goal.sale) saleFocus.value = goal.sale
  focusSlot.value = goal.slot || (goal.hand ? 'WEAPON' : '')
  if (goal.site) yardFocus.value = goal.site
}
function prepareVillageWork(row) {
  openWorkAction(row.skill, row.code, row.runs)
}
function openWorkAction(skill, action, runs = 0, loadout = null, keepTrace = false, order = null) {
  navigate(actionMap.value[action]?.skill || skill, keepTrace)
  section.value = action?.startsWith('RECYCLE_') ? 'recycle' : 'work'
  pendingRuns.value = Math.min(9999, Math.max(0, Math.floor(Number(runs) || 0)))
  pendingLoadout.value = loadout
  pendingOrder.value = order
  pendingSeq.value += 1
  pendingWork.value = action
}
/** 任务「前往」:打开对应工作并预填还能执行的次数,由玩家自己点「开始」或「加入队列」 */
function openHunt(action, origin, map) {
  goQuest({ type: 'HUNT', action, runs: 1, map: map ? { code: map } : null }, origin)
}
function goQuest(row, origin) {
  if (!row || !row.action) return
  if (row.type === 'HUNT') {
    pendingRuns.value = Number(row.runs) > 0 ? Math.min(999, Math.floor(row.runs)) : 1
    pendingSeq.value += 1
    focusMap.value = row.map ? row.map.code : ''
    pendingDuel.value = row.action
    dungeonTab.value = 'FIELD'
    navigate('DUNGEON', keepOrigin(origin))
    return
  }
  pendingDuel.value = ''
  openWorkAction(row.skill, row.action, row.runs)
}
/** 文字行点击:技能行与任务「前往」要动页签,放在页面处理;其余操作仍在 composable 里 */
function pickText(action) {
  if (!action) return
  if (action.type === 'skill') {
    navigate(action.code)
    return
  }
  if (action.type === 'questGo') {
    const row = questSlotRows.value.find((one) => one.slot === action.slot)
    if (row) goQuest(row)
    return
  }
  onTextPick(action)
}
function openSite(code) {
  mapBuilding.value = code
}
function openAcademy() {
  navigate('YARD')
  yardFocus.value = 'ACADEMY'
}
function navigate(code, keepTrace = false) {
  marketFocus.value = ''
  const gate = expansions.value[code]
  if (gate && !gate.open) return ElMessage.info(t('games.homestead.' + (code === 'RIVER' ? 'workGate' : 'powerGate'), gate))
  orderMode.value = ''
  if (!textMode.value) atlasOpen.value = true
  if (inspection.value) dismissGuide()
  battleDraft.value = null
  if (!keepTrace) workTrail.value = []
  restoreCraft.value = null
  guided.value = ''
  yardFocus.value = ''
  questFocus.value = ''
  saleFocus.value = null
  shopFocus.value = ''
  focusSlot.value = ''
  initialTrial.value = null
  researchFocus.value = 0
  wildExplore.value = ''
  exploreKit.value = ''
  if (code === 'WILD') wildFocus.value = { key: wildFocus.value.key + 1 }
  skillFocus.value = ''
  bookFocus.value = ''
  bookParts.value = null
  bookUse.value = ''
  cargoItem.value = ''
  craftFocus.value = ''
  boardPick.value = ''
  if (productionBoard.value) section.value = 'work'
  pendingWork.value = ''
  qtyPanel.value = null
  focusProfession.value = ''
  if (code.startsWith('PROF:')) {
    focusProfession.value = code.slice(5)
    pane.value = 'DUNGEON'
  } else if (['CONVERT', 'TRADE'].includes(code)) {
    changeMarketMode(code)
    pane.value = 'TRADE'
  } else if (['SALVAGE', 'ENHANCE'].includes(code)) {
    serviceMode.value = code === 'SALVAGE' ? 'salvage' : 'enhance'
    pane.value = 'ENHANCE'
  } else if (skillRows.value.some((s) => s.code === code)) {
    selectedSkill.value = code
    pane.value = 'WORK'
  } else pane.value = code
}
/** 点血蓝条直接回战斗，点工作名仍回当前工作。 */
function enterGame(target) {
  if (target === 'DUNGEON' || pendingBattle.value) {
    navigate('DUNGEON')
    dungeonTab.value = 'FIELD'
    return
  }
  if (currentAction.value) {
    openWorkAction(currentAction.value.skill, currentAction.value.code)
    return
  }
  const kind = serviceJob.value?.kind
  if (!kind) {
    navigate('WORK')
    return
  }
  if (['TRADE', 'CONVERT', 'GEAR', 'TOOL'].includes(kind)) {
    queueOpen.value = true
    return
  }
  if (kind === 'SALVAGE') {
    navigate('SALVAGE')
    // 分解是工作页的「回收」分栏,等页签随技能重算后再切过去
    nextTick(() => (section.value = 'recycle'))
    return
  }
  navigate(kind === 'REDEEM' || kind === 'EXCHANGE' ? 'QUEST' : kind)
}
/** 详情里的来源/用途:物品就地换一份详情,技能与页签直接跳过去 */
function guideJump(target) {
  if (!target) return
  if (target.type === 'item') {
    inspectRelated(target.code)
    return
  }
  const context = guideOrigin.value || (pane.value === 'CHAIN' && previousWork.value)
  dismissGuide()
  locateSource(target, context)
}
/** 详情、图册和技能页共用来源跳转，回程保留原来的选择。 */
function locateSource(target, context) {
  if (target.type === 'carry') return openCarry(target.code, target.item, keepOrigin(context))
  if (target.type === 'blueprint') return openTrailBlueprint(target.code, keepOrigin(context))
  if (target.monster) return openHunt(target.monster, context, target.map)
  if (target.output || (target.code === 'GEMCUTTING' && gemRows.value.some((gem) => gem.code === target.action))) {
    return openBlueprintCraft({ workshop: target.code, output: target.output || target.action }, null, keepOrigin(context))
  }
  if (target.action && context) {
    const step = recipeFor(context).steps.find((s) => s.action?.code === target.action)
    return traceIngredient(context, step || { action: { skill: target.code, code: target.action }, runs: 1 })
  }
  const keep = keepOrigin(context)
  if (target.code === 'RESEARCH') return openResearch()
  if (target.type === 'trail') return openTrail(target.skill, target.tab, target.step, keep)
  if (target.type === 'wild') return openWild(target.map, target.enemy, target.style, keep)
  if (target.action) return openWorkAction(target.code, target.action)
  if (target.code === 'DUNGEON') {
    focusMap.value = ''
    pendingDuel.value = ''
    dungeonTab.value = 'FIELD'
  }
  navigate(target.code, keep)
  if (target.code === 'RIVER') riverFocus.value = { tab: 'voyage', route: target.focus }
  if (target.code === 'SKILLS') skillFocus.value = target.focus || ''
  if (target.code === 'YARD') yardFocus.value = target.focus || ''
  if (target.code === 'EXPLORE') wildExplore.value = target.focus || ''
  if (target.code === 'SHOP') shopFocus.value = target.focus || ''
}
/** 物品详情 → 工料谱:关掉详情,把当前物品带过去当起点 */
function openChain(code) {
  if (!code) return
  chainCode.value = code
  const keep = keepOrigin(guideOrigin.value) || (pane.value === 'CHAIN' && !!previousWork.value)
  dismissGuide()
  navigate('CHAIN', keep)
}
/** 工料谱里点工序:跳到那门手艺的工作页,链路焦点保留 */
function jumpFromChain(target) {
  if (target?.code) guideJump(target)
}
// 强化选择器按装备实例 id 或工具码定位。重复打开同一件也要重新触发选择。
async function openGearEnhance(key) {
  navigate('ENHANCE')
  enhanceFocus.value = 0
  await nextTick()
  enhanceFocus.value = key
}
const carryFocus = ref(null)
function openCarry(bag, item, keep = false) {
  carryFocus.value = { bag, item }
  navigate('GEAR', keep)
}
watch(pane, (now) => {
  if (now !== 'ENHANCE') enhanceFocus.value = 0
  if (now !== 'GEAR') {
    carryFocus.value = null
    ascendPanel.value = 0
    ascendPick.value = []
    mergePanel.value = 0
    mergePick.value = 0
  }
})
watch(
  [pane, riverOpen],
  ([now]) => {
    if (now === 'BAG') loadRiverWallet()
  },
  { immediate: true },
)
watch([activeSkill, pane, textMode], () => {
  boardPick.value = ''
  section.value = 'work'
})
</script>

<style>
.hs-work-level {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 12px;
  align-items: center;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-secondary);
}
.hs-work-level progress {
  flex: auto;
  min-width: 64px;
  max-width: 280px;
  height: 6px;
  accent-color: var(--gs-accent);
}
.hs-work-level span {
  white-space: nowrap;
}
.hs-work-level .hs-mini {
  margin-inline-start: auto;
}
.hs-material-return {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  font-size: 12px;
  color: var(--gs-accent);
  margin-bottom: 8px;
}
.hs-material-return .hs-mini {
  min-height: 32px;
  max-width: 100%;
  white-space: normal;
}
.hs-material-return .hs-mini:last-child {
  margin-left: auto;
  min-width: 32px;
  font-size: 16px;
}
.hs-purse {
  font-size: 12px;
  color: var(--color-text-secondary);
  white-space: nowrap;
}
.hs-purse b {
  font-variant-numeric: tabular-nums;
  color: var(--color-text);
}
.hs-wrap {
  --gs-accent: var(--color-green);
  display: flex;
  flex-direction: column;
  width: 100%;
  height: 100%;
  min-height: 0;
  color: var(--color-text);
}
.hs-wrap.atlas-ready {
  position: relative;
  isolation: isolate;
  --hs-dock-space: 88px;
  --hs-dialog-gap: clamp(16px, 4vh, 48px);
}
.hs-wrap.atlas-ready:not(.atlas-open) > :not(.atlas) {
  display: none;
}
/* 弹窗与快捷栏共用地图遮罩，内部保留各页原有滚动容器。 */
.hs-wrap.atlas-open {
  box-sizing: border-box;
  padding: var(--hs-dialog-gap) clamp(14px, 4vw, 70px) var(--hs-dock-space);
  justify-content: center;
  align-items: center;
}
.hs-wrap.atlas-open > .hs-grid {
  position: relative;
  box-sizing: border-box;
  width: min(100%, 1120px);
  flex: 0 1 800px;
  grid-template-rows: minmax(0, 1fr);
  border: 1px solid var(--hs-brass);
  box-shadow:
    0 18px 56px var(--overlay-scrim),
    0 0 0 4px #163c34,
    0 0 0 5px #b79b66;
}
.hs-wrap.atlas-open > .hs-grid:has(.hs-main:is([data-pane='WORK'], [data-pane='DUNGEON'], [data-pane='GEAR'], [data-pane='RIVER'])) {
  width: min(100%, 1340px);
  flex-basis: 920px;
}
/* 技能页按内容收缩；min-height:0 让 flex 收缩把高度定死，内部 .hs-main 才能稳定滚动 */
.hs-wrap.atlas-open[data-pane='SKILLS'] > .hs-grid {
  flex-basis: auto;
  min-height: 0;
  max-height: 100%;
}
.journal-close {
  position: absolute;
  top: -13px;
  right: -12px;
  z-index: var(--z-sticky);
  width: 40px;
  height: 40px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  border: 1px solid #dcb675;
  background: var(--hs-jade);
  color: var(--hs-on-jade);
  font-size: 24px;
  line-height: 1;
  cursor: pointer;
  box-shadow: 0 2px 6px var(--overlay-scrim);
}
.journal-close:is(:hover, :focus-visible) {
  background: var(--hs-seal);
  outline: 2px solid #ffe4ab;
}
@media (max-height: 550px) {
  .hs-wrap.atlas-ready {
    --hs-dock-space: 53px;
    --hs-dialog-gap: 12px;
  }
  .journal-close {
    width: 34px;
    height: 34px;
    top: -10px;
    right: -10px;
  }
}
@media (max-width: 680px) {
  .hs-wrap.atlas-open {
    padding-inline: 12px;
  }
  .journal-close {
    width: 34px;
    height: 34px;
    top: -12px;
    right: -10px;
  }
}
.hs-wrap.is-text .hs-main {
  font-family: var(--hs-font);
}
.hs-wrap.is-text .hs-tiles {
  grid-template-columns: repeat(auto-fill, minmax(120px, 1fr));
}
.hs-wrap.is-text .hs-tile {
  min-height: 38px;
}
.hs-text {
  flex: 1 1 auto;
  min-height: 0;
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
  display: grid;
  grid-template-columns: clamp(150px, 18%, 214px) minmax(0, 1fr);
  flex: 1;
  gap: clamp(10px, 2cqw, 26px);
  min-height: 0;
}
.hs-bench {
  display: grid;
  grid-template-columns: minmax(0, 1.7fr) minmax(210px, 1fr);
  align-items: start;
  gap: clamp(10px, 1.5cqw, 18px);
}
.hs-bench-list {
  display: grid;
  gap: 10px;
  align-content: start;
}
/* 制作装备的配方详情进了弹窗,图纸列表独自占满一列 */
.hs-bench.is-solo {
  grid-template-columns: minmax(0, 1fr);
}
/* 服务类操作的布局与常驻卡在 homestead-game.css(.hs-service 由子组件渲染,scoped 选不中内部节点) */
.hs-bench-group {
  display: grid;
  gap: 4px;
}
.hs-bench > .hs-inspector {
  position: sticky;
  top: 0;
}
.hs-inspector .hs-card-head {
  width: 100%;
}
.hs-inspector .hs-card-name {
  font-size: 17px;
}
.hs-inspector .hs-card-line {
  font-size: 13px;
  line-height: 1.6;
}
.hs-bag-group + .hs-bag-group {
  margin-top: 12px;
}
@container (max-width:840px) {
  .hs-bench {
    grid-template-columns: minmax(0, 1fr);
  }
  .hs-bench > .hs-inspector {
    position: static;
    grid-row: 1;
  }
}
.hs-work-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 12px;
  margin: 8px 0 2px;
  font-size: 22px;
  font-weight: 650;
}
.hs-work-heading h2 {
  margin: 0;
  font-size: inherit;
}
.hs-main > :has(> .hs-heading-art) {
  align-items: center;
  justify-content: flex-start;
}
.hs-heading-art {
  flex: none;
  object-fit: contain;
}
@container (max-width: 680px) {
  .hs-main > :has(> .hs-heading-art) {
    order: -1;
  }
}
.hs-work-heading span {
  color: var(--color-text-secondary);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
.hs-work-choices,
.hs-recipe-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.hs-recipe-line strong {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.hs-inspector {
  display: grid;
  justify-items: start;
  gap: 9px;
  padding: 16px;
  border-radius: 8px;
  border: 1px solid var(--color-border);
  border-inline-start: 3px solid var(--gs-accent);
  background: rgba(var(--color-brand-rgb), 0.04);
  font-size: 13px;
}
.hs-inspector h3,
.hs-inspector p {
  margin: 0;
}
.hs-inspector .hs-card-go {
  min-width: 100px;
  min-height: 32px;
}
.hs-inspector .hs-mini {
  min-height: 28px;
  padding-inline: 8px;
  font-size: 12px;
}
.hs-short {
  color: var(--color-danger);
}
.hs-wrap summary {
  cursor: pointer;
  font-weight: 600;
  font-size: 13px;
  padding-block: 6px;
}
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
  background: rgba(var(--color-card-rgb), 0.55);
}
.hs-now.is-warn {
  border-color: rgba(var(--color-danger-rgb), 0.35);
}
.hs-now.is-trip {
  border-color: var(--gs-accent);
  background: rgba(var(--color-brand-rgb), 0.08);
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
  background: rgba(var(--color-brand-rgb), 0.14);
  overflow: hidden;
}
.hs-progress-fill {
  display: block;
  width: 100%;
  height: 100%;
  border-radius: inherit;
  background: var(--gs-accent);
  transform-origin: left center;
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
  background: rgba(var(--color-brand-rgb), 0.12);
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
  background: rgba(var(--color-card-rgb), 0.6);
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
/* 队列里等待中的动作:队头已在标题与进度条上,这里只列后面几件 */
.hs-now-queue {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 5px;
  padding-top: 5px;
  border-top: 1px dashed var(--color-border);
  font-size: 10.5px;
  color: var(--color-text-tertiary);
}
.hs-now-queue-label {
  flex: 0 0 auto;
  font-weight: 600;
}
.hs-now-queue-item {
  display: inline-flex;
  align-items: baseline;
  gap: 4px;
  padding: 0 6px;
  border-radius: 4px;
  background: rgba(var(--color-card-rgb), 0.6);
  border: 1px solid var(--color-border);
  line-height: 17px;
}
.hs-now-queue-item b {
  font-weight: 600;
  color: var(--color-text-secondary);
}
.hs-now-queue-item em {
  font-style: normal;
  font-variant-numeric: tabular-nums;
  color: var(--gs-accent);
}
.hs-now-queue-ops {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  margin-left: 2px;
}
.hs-now-queue-ops .el-button + .el-button {
  margin-left: 0;
}
/* 服务任务逐件结果在详情页「结果」中保留。 */
.hs-now-runs {
  display: flex;
  flex-wrap: wrap;
  gap: 2px 12px;
  padding-top: 4px;
  font-size: 10.5px;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-secondary);
}
.hs-now-run {
  line-height: 16px;
}
.hs-now-run.is-fail {
  color: var(--color-text-tertiary);
  opacity: 0.85;
}
.hs-now-runs.is-detail {
  flex-direction: column;
  flex-wrap: nowrap;
  max-height: 46vh;
  overflow-y: auto;
  padding-top: 2px;
}
.hs-now-runs.is-detail .hs-now-run {
  padding: 1px 0;
  line-height: 18px;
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
  background: rgba(var(--color-card-rgb), 0.45);
}
.hs-card.is-current {
  border-color: var(--gs-accent);
  background: rgba(var(--color-brand-rgb), 0.08);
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
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--color-text-secondary);
}
.hs-card-tag.is-materials {
  background: rgba(var(--color-danger-rgb), 0.12);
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
  background: rgba(var(--color-card-rgb), 0.35);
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
/* 物品栏里并进来的工具与装备分组,和物品网格之间留一段 */
.hs-main > .hs-bag-group {
  margin-top: 14px;
}
.hs-bag-hint {
  margin: 0;
  font-size: 12px;
  color: var(--color-text-secondary);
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
  background: rgba(var(--color-card-rgb), 0.4);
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
  font-size: 12px;
  line-height: 1.4;
  color: var(--gs-accent);
}
.hs-item-acts {
  display: flex;
  flex-wrap: wrap;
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
.hs-gear,
.hs-craft {
  display: flex;
  flex-direction: column;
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
  background: rgba(var(--color-card-rgb), 0.4);
}
.hs-tool.is-maxed {
  background: rgba(var(--color-brand-rgb), 0.07);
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
  background: rgba(var(--color-brand-rgb), 0.14);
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
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--gs-accent);
  font-weight: 600;
}
.hs-mini.is-danger {
  border-color: rgba(var(--color-danger-rgb), 0.3);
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

.hs-hand-recipes {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.hs-hand-recipe p {
  margin-block: 0.25rem;
}

/* 选中格详情:一件的完整信息 + 同部位候选 */
.hs-doll-detail {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 6px 8px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgba(var(--color-card-rgb), 0.4);
  font-size: 11.5px;
}
.hs-doll-detail p {
  margin: 0;
}
.hs-doll-detail-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
}
.hs-doll-detail-title {
  margin: 4px 0 0;
  font-size: 11px;
  color: var(--color-text-secondary);
}
/* 品质色板:普通到秘闻五档,只用既有语义色,不新增自定义属性 */
.hs-q.is-common,
.hs-doll-name.is-common {
  color: var(--color-text-secondary);
}
.hs-q.is-fine,
.hs-doll-name.is-fine {
  color: var(--color-green);
}
.hs-q.is-rare,
.hs-doll-name.is-rare {
  color: var(--gs-accent);
}
.hs-q.is-epic,
.hs-doll-name.is-epic {
  color: var(--color-warning);
}
.hs-q.is-legendary,
.hs-doll-name.is-legendary {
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
.hs-loadout-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(168px, 1fr));
  gap: 5px;
}
.hs-loadout {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 6px 8px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgba(var(--color-card-rgb), 0.4);
}
.hs-loadout.is-locked {
  border-style: dashed;
  opacity: 0.8;
}
.hs-loadout.is-active {
  border-color: var(--gs-accent);
  background: rgba(var(--color-brand-rgb), 0.08);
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
.hs-loadout-on {
  color: var(--gs-accent);
  font-weight: 600;
}
.hs-loadout-hint {
  margin: 0;
  font-size: 10px;
  line-height: 1.45;
  color: var(--color-text-tertiary);
}
.hs-loadout-name {
  height: 24px;
  padding: 0 6px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: rgba(var(--color-card-rgb), 0.6);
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
.hs-loadout-bind {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 10.5px;
  color: var(--color-text-secondary);
}
.hs-loadout-bind select {
  flex: 1 1 auto;
  min-width: 0;
  height: 22px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: rgba(var(--color-card-rgb), 0.6);
  color: inherit;
  font: inherit;
  font-size: 11px;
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
  background: rgba(var(--color-card-rgb), 0.35);
}
.hs-set.is-on {
  border-color: rgba(var(--color-brand-rgb), 0.45);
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
  background: rgba(var(--color-brand-rgb), 0.12);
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
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--gs-accent);
  font-weight: 600;
}
/* 换装候选:具体属性另起一行,不被战力挤压 */
.hs-shell .hs-filter-chip.is-candidate {
  display: inline-flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  height: auto;
  min-height: 27px;
  padding-block: 4px;
  border-radius: 12px;
  text-align: start;
}
.hs-candidate-attrs {
  color: var(--color-text-secondary);
  font-size: 10.5px;
  font-weight: 500;
  line-height: 1.35;
  font-variant-numeric: tabular-nums;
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
  background: rgba(var(--color-card-rgb), 0.4);
}
.hs-inst.is-common {
  border-left-color: rgba(var(--color-brand-rgb), 0.25);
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
  background: rgba(var(--color-brand-rgb), 0.09);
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
  background: rgba(var(--color-brand-rgb), 0.1);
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
/* 宝石槽:空槽虚线、已镶实心描边;点已镶的取下,点空槽拉开候选 */
.hs-gems {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
}
.hs-gems-label {
  font-size: 10px;
  color: var(--color-text-tertiary);
}
.hs-gems-note {
  flex-basis: 100%;
  font-size: 10px;
  color: var(--color-text-tertiary);
}
.hs-gem {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  min-height: 22px;
  padding: 0 7px;
  border: 1px dashed var(--color-border);
  border-radius: 6px;
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 11px;
  cursor: pointer;
}
.hs-gem i {
  font-style: normal;
}
.hs-gem small {
  font-size: 9px;
  opacity: 0.7;
}
.hs-gem.is-filled,
.hs-gem.is-open {
  border-style: solid;
  border-color: var(--gs-accent);
}
.hs-gem.is-filled {
  color: var(--color-text-primary);
}
.hs-gem-picks {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
/* 成功率是中性信息,不沿用缺料的红色 */
.hs-inst-cost em.hs-rate {
  color: var(--gs-accent);
}
/* 护符开关:开着表示「失败只掉 1 级」,用描边而不是实心,和主按钮区分 */
.hs-mini.is-charm {
  border-color: var(--gs-accent);
  background: rgba(var(--color-brand-rgb), 0.1);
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
.hs-dialog .hs-confirm-lines {
  display: grid;
  gap: 6px;
  max-height: 52dvh;
  overflow-y: auto;
  overflow-wrap: anywhere;
  font-variant-numeric: tabular-nums;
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
  background: rgba(var(--color-card-rgb), 0.4);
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
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--gs-accent);
  font-size: 11px;
  font-weight: 600;
  line-height: 20px;
  font-variant-numeric: tabular-nums;
}
.hs-region-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, max(154px, 20% - 6px)), 1fr));
  gap: 6px;
}
.hs-region {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 7px 9px;
  border: 1px solid var(--color-border);
  border-radius: var(--gs-radius);
  background: rgba(var(--color-card-rgb), 0.4);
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
.hs-region-events {
  display: flex;
  flex-wrap: wrap;
  gap: 3px;
}
.hs-ev {
  padding: 0 5px;
  border-radius: 4px;
  background: rgba(var(--color-brand-rgb), 0.1);
  font-size: 10px;
  line-height: 16px;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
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
  background: rgba(var(--color-card-rgb), 0.4);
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
  background: rgba(var(--color-card-rgb), 0.35);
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
  background: rgba(var(--color-card-rgb), 0.4);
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
  background: rgba(var(--color-danger-rgb), 0.12);
  font-size: 10px;
  line-height: 16px;
  color: var(--color-danger);
}
.hs-report-step.is-pass .hs-report-tag {
  background: rgba(var(--color-brand-rgb), 0.14);
  color: var(--gs-accent);
}
.hs-report-gain {
  margin: 2px 0 0;
  font-size: 10.5px;
  line-height: 1.5;
  color: var(--color-text-secondary);
}
/* --- 弹窗 --- */
.hs-dialog-note {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--color-text-secondary);
}
.hs-dialog-note.is-warn {
  color: var(--color-danger);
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
  background: rgba(var(--color-brand-rgb), 0.1);
  font-size: 12px;
  line-height: 1;
}
.hs-settle-row.is-lead .hs-settle-icon {
  background: rgba(var(--color-brand-rgb), 0.16);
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
  background: rgba(var(--color-brand-rgb), 0.14);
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
/* 任务板 */
.hs-quest-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin: 7px 0 3px;
  border-bottom: 1px solid var(--color-border);
}
.hs-quest-tab {
  padding: 7px 11px 8px;
  border: 0;
  border-bottom: 2px solid transparent;
  border-radius: 7px 7px 0 0;
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
}
.hs-quest-tab:hover {
  background: rgba(var(--color-card-rgb), 0.55);
  color: var(--color-text);
}
.hs-quest-tab[aria-pressed='true'] {
  border-bottom-color: var(--color-brand);
  color: var(--hs-wood-ink, var(--color-text));
  font-weight: 800;
}
.hs-quest-token {
  flex: 0 0 auto;
  padding: 2px 8px;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  background: rgba(var(--color-card-rgb), 0.55);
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
  background: rgba(var(--color-card-rgb), 0.35);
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
  grid-template-columns: repeat(auto-fill, minmax(250px, 1fr));
  gap: 6px;
}
.hs-quest {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 7px 9px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgba(var(--color-card-rgb), 0.4);
}
.hs-quest.is-claim {
  border-color: var(--gs-accent);
  background: rgba(var(--color-brand-rgb), 0.08);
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
  background: rgba(var(--color-card-rgb), 0.6);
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
.hs-quest-head .hs-quest-meta {
  flex: 0 0 auto;
  font-size: 10.5px;
  font-style: normal;
  color: var(--color-text-tertiary);
  white-space: nowrap;
}
.hs-quest-body {
  display: flex;
  align-items: center;
  gap: 10px;
}
.hs-quest-art {
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  width: 62px;
  height: 62px;
  border: 1px solid var(--color-border);
  border-radius: 12px;
  background: rgba(var(--color-card-rgb), 0.55);
}
.hs-shell .hs-quest-art .reference-icon {
  margin-inline-end: 0;
}
.hs-quest-info {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.hs-quest-target {
  font-size: 13px;
  font-weight: 700;
  line-height: 1.35;
}
.hs-quest-rewards {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.hs-quest-reward {
  display: inline-flex;
  align-items: center;
  padding: 1px 6px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: rgba(var(--color-card-rgb), 0.5);
  font-size: 11px;
  font-weight: 600;
  line-height: 18px;
  font-variant-numeric: tabular-nums;
}
.hs-shell .hs-quest-reward .reference-icon {
  margin-inline-end: 2px;
}
.hs-quest-bar {
  margin-top: 1px;
}
.hs-upgrade-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
  gap: 10px;
}
.hs-upgrade-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: color-mix(in srgb, var(--gs-accent) 5%, var(--color-card));
}
.hs-upgrade-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}
.hs-upgrade-head em {
  flex: 0 0 auto;
  color: var(--color-warning);
  font-size: 12px;
  font-style: normal;
  font-weight: 600;
}
.hs-upgrade-card .hs-craft-foot {
  margin-top: auto;
}
.hs-upgrade-card.is-sold {
  opacity: 0.72;
}
.hs-block-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 8px;
  padding: 7px 10px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgba(var(--color-card-rgb), 0.4);
  font-size: 12px;
  font-weight: 600;
}
.hs-block-list {
  display: flex;
  flex-direction: column;
  gap: 5px;
  margin-bottom: 10px;
}
.hs-block-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 10px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: rgba(var(--color-card-rgb), 0.4);
  font-size: 12px;
}
.hs-shell .hs-block-row .reference-icon {
  margin-inline-end: 0;
}
.hs-block-main {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.hs-block-main b {
  font-size: 12px;
  font-weight: 700;
}
.hs-block-main em {
  font-size: 11px;
  font-style: normal;
  color: var(--color-text-secondary);
}
.hs-block-index {
  flex: 0 0 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.14);
  color: var(--color-text-secondary);
  font-size: 11px;
  font-weight: 700;
}
.hs-block-row.is-locked {
  opacity: 0.68;
}
.hs-block-select {
  flex: 0 1 auto;
  max-width: 150px;
  padding: 4px 7px;
  border: 1px solid var(--color-border);
  border-radius: 7px;
  background: var(--color-card);
  color: var(--color-text);
  font-size: 12px;
}
.hs-block-note {
  flex: 0 0 auto;
  font-size: 11px;
  color: var(--color-text-tertiary);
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
  background: rgba(var(--color-brand-rgb), 0.14);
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
  background: rgba(var(--color-card-rgb), 0.4);
  font-size: 12px;
}
.hs-visitor-item {
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.hs-shop-item.is-sold {
  opacity: 0.72;
}

@container (max-width:680px) {
  .hs-grid {
    grid-template-columns: minmax(0, 1fr);
    grid-template-rows: auto minmax(0, 1fr);
    gap: 8px;
  }
  .hs-main {
    min-height: 0;
  }
  .hs-inst-grid,
  .hs-craft-grid,
  .hs-shop-grid,
  .hs-quest-grid,
  .hs-taskgear {
    grid-template-columns: repeat(auto-fit, minmax(min(100%, 180px), 1fr));
  }
}
</style>
<style src="./homestead/game-window.css"></style>
<style src="./homestead/wallet.css"></style>
<style src="./homestead/landscape.css"></style>
<style src="./homestead/atlasPanels.css"></style>
<style src="./homestead/journal.css"></style>
<style src="./homestead/inkTheme.css"></style>
