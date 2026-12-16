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
    body-align="stretch"
  >
    <template #titleExtra>
      <span class="hs-purse">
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
      <SoundSettings v-if="actionLayer" v-model="soundOpen" />
      <HomesteadDialogs
        v-model:offline-open="offlineOpen"
        v-model:report-open="reportOpen"
        v-model:opened-open="openedOpen"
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
          reportBlueprints,
          openedRows,
          compact,
          power,
          index,
          points,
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
      <el-dialog
        v-if="actionLayer"
        :model-value="!!guide"
        class="dialog-md"
        :title="guide?.name"
        :append-to="actionLayer"
        @update:model-value="guideCode = ''"
      >
        <template v-if="guide">
          <p class="hs-guide-head">
            <span class="hs-guide-icon" aria-hidden="true">
              <GearIcon v-if="guide.category === 'TOOL' || gearArt.has(guide.code)" :code="guide.code" :fallback="guide.icon" />
              <MaterialIcon v-else-if="itemArt(guide.code)" :code="guide.code" />
              <span v-else class="hs-guide-glyph">{{ guide.icon }}</span>
            </span>
            <span class="hs-guide-kind">{{ $t('games.homestead.category.' + guide.category) }}</span>
            <span v-if="guide.nameEn" class="hs-guide-en">{{ guide.nameEn }}</span>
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
              <li v-for="line in guide.stats" :key="line">{{ line }}</li>
            </ul>
          </template>
          <template v-if="guide.sources.length">
            <h3 class="hs-guide-title">{{ $t('games.homestead.guide.sources') }}</h3>
            <ul class="hs-guide-list">
              <li v-for="line in guide.sources" :key="line.text">
                <button
                  v-if="line.target"
                  type="button"
                  class="hs-guide-link"
                  :title="$t('games.homestead.guide.jumpHint')"
                  @click="guideJump(line.target)"
                >
                  {{ line.text }}<span class="hs-guide-arrow" aria-hidden="true">›</span>
                </button>
                <span v-else>{{ line.text }}</span>
              </li>
            </ul>
          </template>
          <template v-if="guide.uses.length">
            <h3 class="hs-guide-title">{{ $t('games.homestead.guide.uses') }}</h3>
            <ul class="hs-guide-list">
              <li v-for="line in guide.uses" :key="line.text">
                <button
                  v-if="line.target"
                  type="button"
                  class="hs-guide-link"
                  :title="$t('games.homestead.guide.jumpHint')"
                  @click="guideJump(line.target)"
                >
                  {{ line.text }}<span class="hs-guide-arrow" aria-hidden="true">›</span>
                </button>
                <span v-else>{{ line.text }}</span>
              </li>
            </ul>
          </template>
          <template v-if="guide.related?.length">
            <h3 class="hs-guide-title">{{ $t('games.homestead.guide.related') }}</h3>
            <div v-for="group in guide.related" :key="group.label" class="hs-guide-related">
              <p class="hs-guide-related-label">{{ group.label }}</p>
              <div class="hs-recipe-line">
                <button v-for="row in group.rows" :key="row.code" type="button" class="hs-mini" @click="inspectItem(row.code)">
                  {{ row.name }}<template v-if="row.qty"> ×{{ row.qty }}</template>
                </button>
              </div>
            </div>
          </template>
          <div v-if="guideHasChain" class="hs-guide-chain">
            <button type="button" class="hs-mini" @click="openChain(guide.code)">
              {{ $t('games.homestead.chain.open') }}
            </button>
          </div>
        </template>
      </el-dialog>
    </template>

    <div class="hs-wrap" :data-pane="pane" :class="{ 'is-text': textMode }">
      <div v-if="loading" class="hs-state"><el-skeleton :rows="6" animated /></div>
      <div v-else-if="loadError" class="hs-state">
        <p>{{ $t('games.homestead.loadFailed') }}</p>
        <el-button type="primary" @click="loadState">{{ $t('games.homestead.retry') }}</el-button>
      </div>

      <div v-else class="hs-grid">
        <SkillRail
          :show-village="!textMode"
          :skill-rows="skillRows"
          :professions="professions?.rows"
          :selected="pane === 'DUNGEON' && focusProfession ? 'PROF:' + focusProfession : pane === 'WORK' ? activeSkill : pane"
          :working-skill="workingSkill"
          @select="navigate"
        />
        <section class="hs-main" :key="pane === 'WORK' ? activeSkill : pane">
          <IdlePanel
            v-if="pane === 'VILLAGE'"
            :choices="idleChoices"
            :busy="busy"
            :skill-name="skillName"
            :activity="villageActivity"
            :queue-rows="queuePending"
            :unit-ms="villageProgress.unitMs"
            :elapsed-ms="villageProgress.elapsedMs"
            :paused="villageProgress.paused"
            :sync-stamp="anchorAt"
            @prepare="prepareVillageWork"
            @stop="stopAction"
            @select="navigate"
            @enter="enterGame"
          >
            <template #guide><JourneyGuide v-bind="journeyData" @go="startJourney" /></template>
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
          <CurrentWork
            v-if="pane !== 'VILLAGE' && !textMode && (currentAction || serviceJob || queuePending.length)"
            v-bind="{
              bpToPercent,
              buffRows,
              busy,
              combat,
              attackStyle,
              currentAction,
              currentIcon,
              currentMaterialsOut,
              currentPerMs,
              currentRunsText,
              currentXp,
              currentYieldText,
              locale,
              perText,
              pickName,
              pendingBattle,
              progressStyle,
              queuePending,
              moveQueueRow,
              removeQueueRow,
              remainingSec,
              rushTicket,
              rushService,
              serviceJob,
              serviceKindText,
              serviceProgress,
              serviceProgressStyle,
              serviceRemainingSec,
              serviceRunRows,
              serviceRunText,
              serviceTargetName,
              stopAction,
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
            <div v-if="sections.length > 1" class="hs-work-choices">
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
            <WorkshopPane
              :item-name="itemName"
              @inspect="inspectItem"
              v-if="section === 'craft'"
              :custom-craft="!!content?.production"
              :focus="craftFocus"
              :tools="tradeTools"
              :gear="tradeGear"
              v-bind="{ busy, craftTool, craftGear, research, researchGear, etaText, queueFull }"
            />
            <WorkshopPane
              v-else-if="activeSkill === 'GEMCUTTING'"
              :tools="[]"
              :gear="[]"
              v-bind="{ itemName, busy, craftGem, gemRows, etaText, queueFull }"
              @inspect="inspectItem"
            />
            <template v-else-if="gatheringJobs.length">
              <GatheringWork
                v-bind="{
                  jobs: gatheringJobs,
                  rows: gatheringRows,
                  itemName,
                  busy,
                  startAction,
                  stopAction,
                  enqueueAction,
                  queueFull,
                  snapshotTime,
                }"
                :level="skillRows.find((row) => row.code === activeSkill)?.level"
                :account="user.userInfo?.id"
                :materials="content?.production?.materials"
                :requested-action="pendingWork"
                :initial-runs="pendingRuns"
                :initial-seq="pendingSeq"
                :loadouts="loadoutRows"
                @prepared="pendingWork = ''"
                @inspect="inspectItem"
              />
              <details v-if="discoveryRows.length" class="hs-inspector">
                <summary>{{ $t('games.homestead.remake.discoveries') }}</summary>
                <p v-for="row in discoveryRows" :key="row.key">{{ itemName(row.item) }} · {{ row.points }} / {{ row.threshold }}</p>
                <button
                  class="hs-mini"
                  type="button"
                  :disabled="busy || !discoveryRows.some((row) => row.available)"
                  @click="claimDiscoveries"
                >
                  {{ $t('games.homestead.remake.claim') }}
                </button>
              </details>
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
              v-else
              :key="section"
              :action-rows="visibleActions"
              :initial-work="pendingWork"
              :initial-runs="pendingRuns"
              :initial-seq="pendingSeq"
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
                queueFull,
              }"
              @inspect="inspectItem"
            />
            <StarRoutes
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
            :initial-sale="saleFocus"
            v-if="['BAG', 'CONVERT', 'TRADE'].includes(pane)"
            :key="pane + marketMode"
            :service-mode="pane === 'BAG' ? '' : marketMode"
            :service-art="!textMode && pane !== 'BAG' ? skillArt[pane] : undefined"
            :tool-rows="ownedTools"
            :gear-rows="gearInstRows"
            :service-tool="serviceTool"
            v-bind="{
              bagGroups,
              busy,
              coins,
              compact,
              confirmQty,
              itemKinds,
              market,
              marketBonusPercent,
              marketOrders,
              marketResetText,
              openQty,
              queueFull,
              redeemFind,
              qtyMax,
              qtyPanel,
              qtyValue,
              serviceEtaText,
            }"
            v-model:qty-value="qtyValue"
            @cargo="openCargo"
            @swap-target="
              (target) => {
                if (qtyPanel) qtyPanel.targetItemCode = target
              }
            "
            @inspect="inspectItem"
          />
          <WildAdventure
            v-else-if="pane === 'WILD'"
            :key="wildFocus.key"
            :initial-map="wildFocus.map"
            :initial-enemy="wildFocus.enemy"
            :initial-style="wildFocus.style"
            :revision="wildRevision"
            :trail-revision="trailRevision"
            :resting="campaignResting"
            :gear-name="(code) => pickName(gearMap[code], locale) || code"
            :index="content?.wildIndex"
            v-bind="{ busy, inventory, itemName, skillName, coins, campaign, visitWild, textMode, battleTable, ackBattle }"
            @gear="navigate('GEAR')"
            @skills="navigate('SKILLS')"
            @trail="openTrail($event || trailSupply?.skill, 'pack')"
            @chain="inspectItem"
            @inspect="inspectItem"
            @work="openTrailWork"
            @blueprint="openTrailBlueprint"
            @explore="openWildExplore"
          />
          <TrailPane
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
            @chain="openChain"
            @work="openTrailWork"
            @hunt="goQuest({ type: 'HUNT', action: $event, runs: 1 })"
            @gear="navigate('GEAR')"
            @blueprint="openTrailBlueprint"
          />
          <RiverPane
            v-else-if="pane === 'RIVER'"
            :initial-cargo="cargoItem"
            :initial-focus="riverFocus"
            @remember="riverFocus = $event"
            v-bind="{ busy, inventory, itemName, skillName, visitRiver, riverRevision, snapshotTime, textMode }"
            @inspect="inspectItem"
            @chain="openChain"
          />
          <template v-else-if="pane === 'CODEX'">
            <BlueprintBook
              :gear="gearInstRows"
              :initial-blueprint="bookFocus"
              @trail="(skill, step) => openTrail(skill, 'book', step)"
              @wild="openWild"
              :merge="mergeBlueprint"
              v-bind="{ busy, itemName, gearMap, skillName, snapshotTime, coins, inventory, queueFull }"
              @craft="openBlueprintCraft"
            />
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
            :initial-slot="focusSlot"
            v-else-if="pane === 'GEAR'"
            @trail="openTrail($event, 'pack')"
            :item-name="itemName"
            :attribute-summary="attributeSummary"
            :slot-name="slotName"
            v-bind="{
              AUTO_FOCUS,
              applyLoadout,
              ascendCostText,
              ascendPads,
              ascendPanel,
              ascendPick,
              autoWear,
              buffRows,
              buildingRows,
              busy,
              carryAutoText,
              carryBags,
              carryables,
              compact,
              confirmAscend,
              confirmMerge,
              changeStance,
              craftWorkHand,
              crownMeta,
              crownSet,
              queueFull,
              crownSetCostText,
              dismantleGear,
              filterFamily,
              filterSchool,
              gearFamilies,
              gearSchools,
              gearInstRows,
              gearRows,
              gemRows,
              createLoadout,
              loadoutFree,
              loadoutMax,
              loadoutNames,
              loadoutNext,
              loadoutRows,
              mergePanel,
              mergePartners,
              mergePick,
              offhandRows,
              openAscend,
              openMerge,
              openGearStats,
              packCarry,
              power,
              refineGear,
              removeGem,
              rerollCostText,
              rerollGear,
              saveLoadout,
              selectHand,
              sellGear,
              sellTotal: gearSellable,
              setLoadoutName,
              socketGem,
              setRows,
              skills: skillRows,
              slotRows,
              statSheet,
              statsLoading,
              toggleLock,
              toggleMergePartner,
              togglePad,
              toolRows,
              unpackCarry,
              unwearInstance,
              useCarry,
              wearGear,
              wearTool,
              unwearTool,
              workHands,
            }"
            v-model:filter-family="filterFamily"
            v-model:filter-school="filterSchool"
            v-model:ascend-panel="ascendPanel"
            v-model:merge-panel="mergePanel"
            @enhance="openGearEnhance"
            @inspect="inspectItem"
          />
          <CombatSkillBoard
            v-else-if="pane === 'SKILLS'"
            :skills="combatSkills"
            :skill-title-of="(code) => pickName(battleTable?.get(code), locale) || code"
            v-bind="{ busy, skillName, battleTable, saveCombatSlots, learnCombatSkill }"
          />
          <ExplorePane
            v-else-if="pane === 'EXPLORE'"
            :initial-region="wildExplore"
            :wild-index="content?.wildIndex"
            @wild="openWild"
            v-bind="{
              activeLeft,
              activeRegionName,
              activeTrip,
              busy,
              compact,
              dispatch,
              expResetText,
              expedition,
              openReport,
              pad2,
              points,
              power,
              regionRows,
              tripHistory,
            }"
            @goto-shop="navigate('SHOP')"
          />
          <ShopPane
            v-else-if="pane === 'SHOP'"
            v-bind="{
              busy,
              compact,
              confirmExchange,
              expandQueue,
              openShopQty,
              points,
              queueExpandCost,
              queueMax,
              queueSlots,
              shopMax,
              shopPanel,
              shopQty,
              shopRows,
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
              questGift,
              coins,
              compact,
              deleteQuest,
              exchangeQuestRow,
              queueFull,
              exchangeRows,
              heldTallies,
              redeemFind,
              index,
              itemName,
              questInfo,
              questResetText,
              questSlotRows,
              refreshQuest,
              serviceEtaText,
              slotName,
              taskGearRows,
              unwearTaskGear,
              wearTaskGear,
            }"
            @enhance="openGearEnhance"
            @ascend="openTaskGearAscend"
            @go="goQuest"
          />
          <DungeonPane
            :focus-profession="focusProfession"
            :victories="victories"
            :carry-bags="carryBags"
            @go="navigate"
            @blueprint="openTrailBlueprint"
            v-else-if="pane === 'DUNGEON'"
            :wild-index="content?.wildIndex"
            :text-mode="textMode"
            @wild="openWild"
            v-model:tab="dungeonTab"
            :loadouts="loadoutRows"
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
            @inspect="inspectItem"
          />
          <YardPane
            v-else-if="pane === 'YARD'"
            v-bind="{ buildingRows, busy, upgradeBuilding, itemName, textMode, inventory }"
            :initial-code="yardFocus"
            @gather="openChain"
            @inspect="inspectItem"
          />
          <ApprenticePane
            v-else-if="pane === 'APPRENTICE'"
            :jobs="content?.production?.gatheringJobs || []"
            :skills="skillRows"
            @assign="assignApprentice"
            :apprentice="apprentice"
            :busy="busy"
            :skill-name="skillName"
            :item-name="itemName"
            @hire="hireApprentice"
            @collect="collectApprentice"
            @dismiss="dismissApprentice"
          />
          <WeeklyPane
            v-else-if="pane === 'WEEKLY'"
            :weekly="weekly"
            :reset-text="weeklyResetText"
            :busy="busy"
            :skill-name="skillName"
            :item-name="itemName"
            @claim="claimWeekly"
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
import IdlePanel from './homestead/IdlePanel.vue'
import { skillArt } from './homestead/skillArt.js'
import GearIcon from './homestead/GearIcon.vue'
import MaterialIcon from './homestead/MaterialIcon.vue'
import { gearArt } from './homestead/gearArt'
import { itemArt } from './homestead/productionArt'
import WorkPane from './homestead/WorkPane.vue'
import BagPane from './homestead/BagPane.vue'
import CodexPane from './homestead/CodexPane.vue'
import ChainPane from './homestead/ChainPane.vue'
import WorkshopPane from './homestead/WorkshopPane.vue'
import GatheringWork from './homestead/GatheringWork.vue'
import StarRoutes from './homestead/StarRoutes.vue'
import BlueprintBook from './homestead/BlueprintBook.vue'
import FieldKit from './homestead/FieldKit.vue'
import CurrentWork from './homestead/CurrentWork.vue'
import { provideCharacter } from './homestead/characterProfile'
import GearPane from './homestead/GearPane.vue'
import CombatSkillBoard from './homestead/CombatSkillBoard.vue'
import ShopPane from './homestead/ShopPane.vue'
import DungeonPane from './homestead/DungeonPane.vue'
import { provideToolGrowth } from './homestead/toolGrowth'
import ToolGallery from './homestead/ToolGallery.vue'
import JourneyGuide from './homestead/JourneyGuide.vue'
import WeeklyPane from './homestead/WeeklyPane.vue'
import HomesteadDialogs from './homestead/HomesteadDialogs.vue'
import DevPanel from './homestead/DevPanel.vue'
import { computed, defineAsyncComponent, nextTick, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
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
function openWild(map, enemy, style) {
  navigate('WILD')
  wildFocus.value = { key: wildFocus.value.key + 1, map, enemy, style }
}
function openWildExplore(region) {
  navigate('EXPLORE')
  wildExplore.value = region
}
const riverFocus = ref(null)
const saleFocus = ref(null)
const focusSlot = ref('')
const trailFocus = ref({ key: 0 })
const bookFocus = ref('')
function openTrail(skill, tab, step) {
  navigate('TRAIL')
  trailFocus.value = { key: trailFocus.value.key + 1, skill, tab, step }
}
function openTrailWork(skill) {
  navigate(skill)
  section.value = 'work'
}
function openTrailBlueprint(code) {
  navigate('CODEX')
  bookFocus.value = code
}
const cargoItem = ref('')
function openCargo(code) {
  navigate('RIVER')
  cargoItem.value = code
}

const {
  attributeSummary,
  snapshotTime,
  visitRiver,
  visitTrail,
  visitWild,
  wildRevision,
  campaignResting,
  trailSpeeds,
  trailSupply,
  trailRevision,
  riverRevision,
  victories,
  ferryStarted,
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
  guideCode,
  guide,
  codex,
  content,
  inspectItem,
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
  combat,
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
  idleChoices,
  currentMaterialsOut,
  currentRunsText,
  remainingSec,
  anchorAt,
  rushTicket,
  rushService,
  progress,
  progressStyle,
  serviceJob,
  serviceKindText,
  serviceProgress,
  serviceProgressStyle,
  serviceRemainingSec,
  serviceRunRows,
  serviceRunText,
  serviceTargetName,
  serviceEtaText,
  etaText,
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
  deleteQuest,
  blockQuest,
  claimVisitorRow,
  questGift,
  exchangeQuestRow,
  wearTaskGear,
  unwearTaskGear,
  apprentice,
  hireApprentice,
  collectApprentice,
  dismissApprentice,
  weekly,
  weeklyResetText,
  claimWeekly,
  regionRows,
  shopRows,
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
  expandQueue,
  moveQueueRow,
  removeQueueRow,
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
provideToolGrowth(toolRows, content)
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
      per: perText(currentPerMs.value),
      loadoutName: queueRows.value?.[0]?.loadoutName || '',
      paused: currentMaterialsOut.value,
    }
  }
  if (serviceJob.value) {
    return {
      skill: serviceJob.value.kind,
      name: [serviceKindText(serviceJob.value.kind), serviceTargetName.value].filter(Boolean).join(' · '),
      per: perText(serviceJob.value.perMs),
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
/** 小院首页进度条:喂「当前这一件」的相位给 CSS 动画连续走,不再每秒重画一次 */
const villageProgress = computed(() => {
  if (currentAction.value) {
    if (currentMaterialsOut.value) return { unitMs: currentPerMs.value, elapsedMs: 0, paused: true }
    const unit = currentPerMs.value
    return { unitMs: unit, elapsedMs: Math.max(0, unit - progress.value.remainingMs), paused: false }
  }
  if (serviceJob.value) {
    const unit = serviceProgress.value.perMs
    return { unitMs: unit, elapsedMs: Math.max(0, unit - serviceProgress.value.unitRemainingMs), paused: false }
  }
  return { unitMs: 0, elapsedMs: 0, paused: false }
})
const actionLayer = ref(null)
/** 工料谱当前聚焦的物品:从物品详情跳过来时先落在这里,换页回来还在 */
const chainCode = ref('')
/** 工料谱只覆盖物品:工具与装备的详情不挂「查看完整链路」入口 */
const guideHasChain = computed(() => !!content.value?.items?.some((def) => def.code === guideCode.value))
/** 调试面板开关(仅测试环境按钮可见) */
const devOpen = ref(false)
const ownedTools = computed(() => toolRows.value.filter((row) => row.tier > 0))
const tradeTools = computed(() => toolRows.value.filter((row) => row.craftSkill === activeSkill.value))
/** 服务页(换物/换钱)也露出本门助手工具:没制作时显示待制作,制作了显示阶位与加成 */
const serviceTool = computed(() => {
  if (!['CONVERT', 'TRADE'].includes(pane.value)) return null
  return toolRows.value.find((row) => row.skill === marketMode.value) || toolRows.value.find((row) => row.skill === 'TRADE') || null
})
/** 队列队头就是「当前工作」显示的那件,这里只把排在后面的交给顶部工作条;
 * 队头是战斗任务时没有「正在做」的动作码,队头也要列出来(标待开打),否则玩家看不到它在排。 */
const queuePending = computed(() => {
  const rows = queueRows.value || []
  return rows[0]?.battle ? rows : rows.slice(1)
})
/** 工作条在没有挂机动作时可显示「待开打」的战斗队头 */
const pendingBattle = computed(() => (queueRows.value?.[0]?.battle && !currentAction.value ? queueRows.value[0] : null))
const heldTallies = computed(() => bagGroups.value.flatMap((group) => group.rows).filter((item) => item.serviceSkill === 'CONVERT'))
const tradeGear = computed(() => craftRows.value.filter((row) => row.craftSkill === activeSkill.value))
const section = ref('work')
const craftFocus = ref('')
const marketMode = ref('TRADE')
const serviceMode = ref('enhance')
const salvageId = ref(null)
const salvageGear = computed(() =>
  gearInstRows.value.filter((row) => !row.wornSlot && !row.locked && !row.pending && !row.reservedForMerge),
)
function changeMarketMode(mode) {
  marketMode.value = mode
  qtyPanel.value = null
}
async function openBlueprintCraft(entry) {
  navigate(entry.workshop)
  await nextTick()
  section.value = 'craft'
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
  if (activeSkill.value === 'SALVAGE' && !textMode.value) parts.push({ key: 'recycle', name: t('games.homestead.workshop.recycle') })
  if (tradeTools.value.length || tradeGear.value.length) parts.push({ key: 'craft', name: t('games.homestead.workshop.makeGear') })
  return parts
})
const visibleActions = computed(() =>
  actionRows.value.filter((row) => {
    // 战斗只从战斗页发起,工作清单里不再列(入口合并)
    if (row.battle) return false
    return row.code.startsWith('RECYCLE_') === (section.value === 'recycle')
  }),
)
// 两段式只对加工/精炼手艺成立:采集、战斗、服务的工作清单仍是一张平铺网格
const stageSplit = computed(() => ['PROCESS', 'REFINE'].includes(skillRows.value.find((row) => row.code === activeSkill.value)?.kind))
// 采集技能按地区分块:先挑地区,再挑这一带的活(见 WorkPane)
const zoneSplit = computed(() => skillRows.value.find((row) => row.code === activeSkill.value)?.kind === 'GATHER')
const pendingWork = ref('')
/** 任务「前往」预填的执行次数与自增序号(同一项工作连点两次也能生效) */
const pendingRuns = ref(0)
const pendingSeq = ref(0)
/** 任务「前往」指向的战斗目标(怪物码或首领),DungeonPane 据此选图与预填场次 */
const pendingDuel = ref('')
watch(
  [textMode, pane],
  ([text, currentPane]) => {
    if (text && currentPane === 'VILLAGE') pane.value = 'WORK'
  },
  { immediate: true },
)
const journeyData = reactive({
  content,
  inventory,
  coins,
  toolRows,
  buildingRows,
  ferryStarted,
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
  pendingRuns.value = row.runs || 0
  pendingSeq.value += 1
  openWorkAction(row.skill, row.code)
}
function openWorkAction(skill, action) {
  const production = content.value?.production
  const legacy = production?.legacyFood?.find((row) => row.legacyAction === action)
  const resolved = production?.workAliases?.[action] || legacy?.action || production?.legacyGather?.[action] || action
  navigate(actionMap.value[resolved]?.skill || legacy?.station || skill)
  section.value = 'work'
  pendingWork.value = resolved
}
/** 任务「前往」:打开对应工作并预填还能执行的次数,由玩家自己点「开始」或「加入队列」 */
function goQuest(row) {
  if (!row || !row.action) return
  pendingRuns.value = Number(row.runs) > 0 ? Math.min(9999, Math.floor(row.runs)) : 0
  pendingSeq.value += 1
  if (row.type === 'HUNT') {
    focusMap.value = row.map ? row.map.code : ''
    pendingDuel.value = row.action
    dungeonTab.value = 'FIELD'
    navigate('DUNGEON')
    return
  }
  pendingDuel.value = ''
  openWorkAction(row.skill, row.action)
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
function navigate(code) {
  guided.value = ''
  yardFocus.value = ''
  saleFocus.value = null
  focusSlot.value = ''
  wildExplore.value = ''
  if (code === 'WILD') wildFocus.value = { key: wildFocus.value.key + 1 }
  bookFocus.value = ''
  cargoItem.value = ''
  craftFocus.value = ''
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
/** 「进入游戏」:落到正在工作的功能页,空闲时进工作页 */
function enterGame() {
  if (currentAction.value) {
    openWorkAction(currentAction.value.skill, currentAction.value.code)
    return
  }
  const kind = serviceJob.value?.kind
  if (!kind) {
    navigate('WORK')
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
    inspectItem(target.code)
    return
  }
  guideCode.value = ''
  if (target.type === 'trail') return openTrail(target.skill, target.tab, target.step)
  if (target.type === 'wild') return openWild(target.map, target.enemy, target.style)
  if (target.action) openWorkAction(target.code, target.action)
  else navigate(target.code)
}
/** 物品详情 → 工料谱:关掉详情,把当前物品带过去当起点 */
function openChain(code) {
  if (!code) return
  chainCode.value = code
  guideCode.value = ''
  navigate('CHAIN')
}
/** 工料谱里点工序:跳到那门手艺的工作页,链路焦点保留 */
function jumpFromChain(target) {
  if (target?.code) guideJump(target)
}
/** 从装备详情打开强化页并选中这件装备。 */
function openGearEnhance(gearId) {
  enhanceFocus.value = Number(gearId) || 0
  navigate('ENHANCE')
}
/** 任务装备条 → 装备页:任务装备是孤品,升阶不用垫子,直接把面板摊开 */
function openTaskGearAscend(gearId) {
  ascendPick.value = []
  ascendPanel.value = Number(gearId) || 0
  navigate('GEAR')
}
watch(pane, (now) => {
  if (now !== 'ENHANCE') enhanceFocus.value = 0
})
watch([activeSkill, pane, textMode], () => {
  section.value = 'work'
})
</script>

<style>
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
.hs-wrap.is-text .hs-main {
  font-family: ui-monospace, monospace;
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
/* 连续进度:一个循环的 scaleX 动画,时长=单次耗时、负延迟=已走部分;不占 JS 帧 */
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
/* 服务任务逐件结果:工作条下只露最近几条,详情页「结果」看全量 */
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
  font-size: 10px;
  line-height: 1.4;
  color: var(--gs-accent);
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
.hs-guide-en {
  font-size: 12px;
  color: var(--color-text-tertiary);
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
  background: rgba(var(--color-card-rgb), 0.4);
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
  background: rgba(var(--color-brand-rgb), 0.1);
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
  .hs-region-grid,
  .hs-taskgear {
    grid-template-columns: repeat(auto-fit, minmax(min(100%, 180px), 1fr));
  }
}
</style>
<style src="./homestead/game-window.css"></style>
