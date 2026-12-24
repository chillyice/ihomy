<template>
  <details v-if="!enhancing && research" class="research" ref="researchPanel" :open="studyOpen" @toggle="studyOpen = $event.target.open">
    <summary>
      <strong>{{ t('games.homestead.workshop.research', { n: research.tier, name: bandName(research.tier) }) }}</strong>
      <small v-if="research.next">{{
        research.pending
          ? remainingTime
          : t('games.homestead.workshop.study', { n: research.next.tier, name: bandName(research.next.tier) })
      }}</small>
    </summary>
    <p v-if="research.pending" role="status" class="research-status">
      <b>{{
        $t('games.homestead.prepStatus.researching', { tier: research.next.tier, name: bandName(research.next.tier), time: remainingTime })
      }}</b>
      <span>{{ research.pending }}</span>
    </p>
    <div v-if="research.stages.length > 1" class="research-path" role="group" :aria-label="$t('games.homestead.prepStatus.studyPath')">
      <button
        v-for="stage in research.stages"
        :key="stage.tier"
        type="button"
        class="hs-mini"
        :aria-pressed="stage.tier === study?.tier"
        @click="studyTier = stage.tier"
      >
        {{ $t('games.homestead.prepStatus.researchTier', { tier: stage.tier, name: bandName(stage.tier) }) }}
      </button>
    </div>
    <template v-if="study">
      <p class="research-effect">
        {{ $t('games.homestead.prepStatus.studyEffect', { tier: study.tier }) }}
        <b v-if="study.owned.length">{{
          $t('games.homestead.prepStatus.ownedEffect', {
            n: study.owned.length,
            names: [...new Set(study.owned)].slice(0, 2).join(t('games.homestead.listSep')),
          })
        }}</b>
      </p>
    </template>
    <template v-else>{{ $t('games.homestead.prepStatus.researchReady') }}</template>
    <template v-if="study && (!research.pending || !isNext)">
      <button v-if="!isNext" type="button" class="hs-mini study-first" @click="studyTier = research.next.tier">
        {{ $t('games.homestead.prepStatus.studyFirst', { n: research.next.tier }) }} ↗
      </button>
      <p>
        {{ t('games.homestead.costCoins', { coins: study.coins.toLocaleString() }) }} ·
        {{ t('games.homestead.workshop.days', { n: study.days }) }}
      </p>
      <div class="research-items">
        <button
          v-for="m in study.materials"
          :key="m.item"
          type="button"
          class="hs-mini"
          :data-hs-item="m.item"
          :class="{ 'hs-short': (inventory?.[m.item] || 0) < m.qty }"
          @click="$emit('supply', m.item, researchGoal)"
        >
          <MaterialIcon :code="m.item" />
          <span>{{ itemName(m.item) }}</span>
          <b>{{ inventory?.[m.item] || 0 }}/{{ m.qty }}</b> ↗
        </button>
      </div>
      <p v-if="coins < study.coins" class="hs-short">
        {{ $t('games.homestead.prepStatus.coinShort', { n: (study.coins - coins).toLocaleString() }) }}
      </p>
      <details v-if="researchSteps.length" class="research-plan">
        <summary>{{ $t('games.homestead.prepStatus.researchList', { n: researchSteps.length }) }}</summary>
        <MaterialSteps
          :steps="researchSteps"
          :busy="busy"
          @inspect="emit('inspect', $event, researchGoal)"
          @trace="emit('trace', researchGoal, $event)"
        />
      </details>
      <button v-if="isNext" type="button" class="hs-card-go" :disabled="busy || !research.ok" @click="researchGear(research.next.tier)">
        {{ t('games.homestead.workshop.study', { n: research.next.tier, name: bandName(research.next.tier) }) }}
      </button>
    </template>
  </details>
  <p v-if="!entries.length && (enhancing || !gemEntries.length)" class="hs-empty">
    {{ $t(enhancing ? 'games.homestead.workshop.enhanceEmpty' : 'games.homestead.workshop.emptyForge') }}
  </p>
  <template v-else>
    <div :class="enhancing ? 'hs-service' : 'hs-bench is-solo'">
      <div v-if="!enhancing && !embedded" class="bench-work">
        <section v-if="toolEntries.length" class="bench-work-section">
          <h3 class="bench-work-heading">{{ $t('games.homestead.category.TOOL') }}</h3>
          <ItemTiles
            class="work-cards"
            :rows="toolEntries"
            :selected="craftOpen ? entry?.key : ''"
            :label="$t('games.homestead.category.TOOL')"
            @select="pickCraft($event.key)"
          >
            <template #default="{ row }">
              <span class="bench-mark" aria-hidden="true">
                <GearIcon v-if="isTieredTool(row.code) || gearArtwork(row.code)" :code="row.code" :tier="row.tier" :fallback="row.icon" />
                <MaterialIcon v-else-if="itemArt(row.code)" :code="row.code" />
                <span v-else class="bench-glyph">{{ row.icon }}</span>
              </span>
              <span class="bench-copy">
                <strong>{{ row.name }}</strong>
                <small>{{ row.badge }}</small>
              </span>
            </template>
          </ItemTiles>
        </section>
        <nav v-if="gearFilters.length" class="weapon-filters" :aria-label="t('games.homestead.arsenal.filter')">
          <button
            v-for="key in ['all', ...gearFilters]"
            :key="key"
            class="hs-mini"
            type="button"
            :aria-pressed="key === gearFilter"
            @click="gearFilter = key"
          >
            {{ t('games.homestead.' + (['armor', 'all'].includes(key) ? 'arsenal.' : 'attackTypes.') + key) }}
          </button>
        </nav>
        <section v-for="group in gearGroups" :key="group.key" class="bench-work-section">
          <h3 class="bench-work-heading">{{ group.label }} · {{ group.rows.length }}</h3>
          <ItemTiles
            class="work-cards"
            :rows="group.rows"
            :selected="craftOpen ? entry?.key : ''"
            :label="group.label"
            @select="pickCraft($event.key)"
          >
            <template #default="{ row }">
              <span class="bench-mark" aria-hidden="true">
                <GearIcon v-if="isTieredTool(row.code) || gearArtwork(row.code)" :code="row.code" :tier="row.tier" :fallback="row.icon" />
                <MaterialIcon v-else-if="itemArt(row.code)" :code="row.code" />
                <span v-else class="bench-glyph">{{ row.icon }}</span>
              </span>
              <span class="bench-copy">
                <strong>{{ row.name }}</strong>
                <small>{{ row.badge }}</small>
              </span>
            </template>
          </ItemTiles>
        </section>
        <!-- 宝石:产物是背包里的材料,配方吃本族精华(一阶)或同族低一阶宝石(二至四阶) -->
        <section v-if="gemEntries.length" class="bench-work-section">
          <h3 class="bench-work-heading">{{ $t('games.homestead.category.GEM') }}</h3>
          <ItemTiles
            class="work-cards"
            :rows="gemEntries"
            :selected="gemOpen ? gemEntry?.code : ''"
            :label="$t('games.homestead.category.GEM')"
            @select="pickGemRow($event.code)"
          >
            <template #default="{ row }">
              <span class="bench-mark" aria-hidden="true">
                <GearIcon v-if="isTieredTool(row.code) || gearArtwork(row.code)" :code="row.code" :tier="row.tier" :fallback="row.icon" />
                <MaterialIcon v-else-if="itemArt(row.code)" :code="row.code" />
                <span v-else class="bench-glyph">{{ row.icon }}</span>
              </span>
              <span class="bench-copy">
                <strong>{{ row.name }}</strong>
                <small>{{ row.badge }}</small>
              </span>
            </template>
          </ItemTiles>
        </section>
      </div>
      <!-- 强化 / 修复:先在选择框里挑出能动手的工具或装备,点一件后弹窗展开强化面板 -->
      <ItemPicker
        v-else-if="enhancing"
        :model-value="chosen"
        :label="$t('games.homestead.picker.enhanceItem')"
        :placeholder="$t('games.homestead.picker.choose', { n: entries.length })"
        :groups="pickerGroups"
        @update:model-value="pickEnhance"
      />
      <!-- 制作装备:点图纸弹窗看配方(消耗、产出、开工),页内只留图纸列表 -->
      <ActionDialog :embedded="embedded" v-if="!enhancing" v-model="craftOpen" sheet :title="entry?.name || ''">
        <template #header="{ titleId }">
          <WorkHeading
            v-if="entry"
            :title-id="titleId"
            :data-hs-item="entry.code"
            :name="entry.name"
            :brief="entry.tool ? $t('games.homestead.codex.toolUse', { skill: entry.row.skillName }) : entry.row.desc || entry.row.slotName"
            :level="entry.row.requireLevel"
            :locked="entry.row.levelOk === false"
          >
            <GearIcon :code="entry.code" :tier="entry.tier" :fallback="entry.icon" />
          </WorkHeading>
        </template>
        <div v-if="entry" class="bench-sheet">
          <div v-if="canReplace && !entry.row.maxed" class="action-tabs" role="group" :aria-label="$t('games.homestead.remake.toolMode')">
            <button type="button" :disabled="busy" :aria-pressed="!replacing" @click="chooseMode(false)">
              {{ $t('games.homestead.toolUpgrade') }}
            </button>
            <button type="button" :disabled="busy" :aria-pressed="replacing" @click="chooseMode(true)">
              {{ $t('games.homestead.remake.replace') }}
            </button>
          </div>
          <p v-if="replacing">{{ $t('games.homestead.remake.replaceHint', { tier: entry.row.tier }) }}</p>
          <WeaponStyle v-if="!entry.tool" :row="entry.row" />
          <nav v-if="routeEntries.length > 1" class="weapon-route" :aria-label="t('games.homestead.arsenal.routes')">
            <button
              type="button"
              v-for="step in routeEntries"
              :key="step.code"
              :aria-current="step.code === entry.code ? 'step' : null"
              :disabled="busy || step.code === entry.code"
              @click="pickCraft(step.key)"
              :title="step.name"
            >
              <GearIcon :code="step.code" :fallback="step.icon" />
              <span>{{ step.name.split(' · ')[0] }}</span
              ><small>{{ t('games.homestead.workCard.level', { n: step.row.requireLevel }) }}</small>
            </button>
          </nav>
          <section v-if="productAttrs || entry.row.nextEffect || entry.row.effectText || productPower || toolAuxiliary" class="bench-attrs">
            <div class="attr-label">
              <b>{{ $t('games.homestead.workCard.stats') }}</b>
              <span v-if="!entry.tool">{{ entry.row.slotName }}</span>
              <span v-if="productPower"
                ><StatIcon code="powerBp" :size="16" /> {{ $t('games.homestead.gear.powerShort', { n: productPower }) }}</span
              >
            </div>
            <span v-if="productAttrs"><GearStatLine :stats="quote?.productStats ?? entry.row.stats" :fallback="productAttrs" /></span>
            <template v-if="entry.tool && entry.row.nextEffect">
              <p v-if="entry.row.tier">
                <b>{{ t('games.homestead.prepStatus.nowTool', { n: entry.row.tier }) }}</b> · {{ entry.row.currentEffect }}
              </p>
              <p>
                <b>{{ t('games.homestead.prepStatus.afterTool', { n: replacing ? entry.row.tier : entry.row.tier + 1 }) }}</b> ·
                {{ replacing ? entry.row.baseEffect : entry.row.nextEffect }}
                <template v-if="toolAuxiliary"> · {{ toolAuxiliary }}</template>
              </p>
            </template>
            <p v-else-if="entry.row.effectText">{{ entry.row.effectText }}</p>
            <p v-if="!entry.tool && toolAuxiliary">{{ toolAuxiliary }}</p>
          </section>
          <CarryTiers v-if="entry.row.bagTiers?.length" :tiers="entry.row.bagTiers" :family="entry.row.family" />
          <div class="bench-links">
            <details v-if="craftTrial" class="hs-craft-trial" :open="trialOpen" @toggle="trialOpen = $event.target.open">
              <summary>{{ t('games.homestead.compareGear.productTrial', { slot: craftTrial.label }) }}</summary>
              <div v-if="craftTrials.length > 1" class="hs-recipe-line">
                <button
                  type="button"
                  class="hs-mini"
                  v-for="row in craftTrials"
                  :key="row.slot"
                  :aria-pressed="craftTrial.slot === row.slot"
                  @click="craftSlot = row.slot"
                >
                  {{ row.label }}
                </button>
              </div>
              <GearChanges :snapshot="craftTrial" :skills="skillRows" :sets="setRows" />
            </details>
            <button type="button" class="bench-more" @click="openGuide">{{ $t('games.homestead.guide.openDetail') }} ↗</button>
          </div>
          <details v-if="entry.tool && !replacing" class="bench-info">
            <summary>{{ $t('games.homestead.workCard.toolPath') }}</summary>
            <ToolGallery crafting :code="entry.code" :tier="entry.row.tier" />
          </details>
          <div v-if="!replacing && entry.row.gate" class="hs-recipe-line">
            <b class="hs-short">{{ entry.row.gate }}</b>
            <button v-if="!entry.tool" type="button" class="hs-mini" @click="viewResearch">
              {{ $t('games.homestead.compareGear.study', { tier: entry.row.band }) }} ↗
            </button>
          </div>
          <div v-if="!replacing && entry.row.skillGate && entry.row.levelOk === false" class="hs-recipe-line">
            <b class="hs-short">{{ entry.row.skillGate }}</b>
          </div>
          <CraftSelection
            v-if="quoteEnabled && craftOpen"
            :key="[entry.key, entry.row.tier, replacing].join('-')"
            :replace="replacing"
            :busy="busy"
            :count="entry.tool ? 1 : craftCount"
            v-model="selections"
            :code="entry.code"
            :tool="entry.tool"
            :item-name="itemName"
            :coins="coins"
            :inventory="inventory"
            :gate="
              [entry.row.levelOk, entry.row.gate, entry.row.pending, entry.row.feedReady, entry.row.owned, research?.tier, wearKey].join(
                '/',
              )
            "
            @quoted="quote = $event"
            @inspect="inspectMaterial"
          />
          <div v-if="quote?.unlocked === false && entry.row.blueprintCode && entry.row.blueprintSource !== 'BASIC'" class="hs-recipe-line">
            <span class="hs-short">{{ $t('games.homestead.remake.undiscovered') }}</span>
            <button type="button" class="hs-mini" @click="emit('locate', { type: 'blueprint', code: entry.row.blueprintCode }, origin())">
              {{ $t('games.homestead.remake.viewPattern') }} ↗
            </button>
          </div>
          <CraftCosts
            v-if="cost && !quoteEnabled"
            :materials="cost.materials"
            :coins="cost.coins"
            :count="entry.tool ? 1 : craftCount"
            :wallet="coins"
            :inventory="inventory"
            :item-name="itemName"
            @inspect="inspectMaterial"
          />
          <div class="bench-yield" v-if="!(entry.tool && entry.row.maxed && !replacing)">
            <b>{{ $t('games.homestead.workCard.gain') }}</b>
            <strong
              >{{ entry.tool && !replacing ? entry.row.nextName : entry.name
              }}<template v-if="!entry.tool"> ×{{ craftCount }}</template></strong
            >
            <small v-if="!replacing && entry.row.eta">{{
              !entry.tool && craftCount > 1 && entry.row.perMs ? etaText(entry.row.perMs * craftCount) : entry.row.eta
            }}</small>
          </div>
          <p v-if="entry.row.feedTier" :class="{ 'hs-short': !entry.row.feedReady }" role="status">
            {{ entry.row.feedNeed }}
          </p>
          <p v-if="entry.row.pending" role="status">{{ entry.row.pending }}</p>
          <label v-if="!entry.tool && entry.row.inheritFrom?.length" class="bench-count">
            {{ t('games.homestead.arsenal.inherit') }}
            <select v-model="feedId" :disabled="busy || !!confirmation">
              <option :value="null">{{ t('games.homestead.arsenal.fresh') }}</option>
              <option v-for="gear in entry.row.inheritFrom" :key="gear.id" :value="gear.id">
                {{ gear.name }} +{{ gear.enhance }} · {{ gear.qualityText }} #{{ gear.id }}
              </option>
            </select>
          </label>
          <label v-if="!entry.tool && craftMax > 1" class="bench-count">
            {{ t(entry.row.pending ? 'games.homestead.compareGear.newBatch' : 'games.homestead.workshop.qtyLabel') }}
            <input v-model.number="craftQty" type="number" min="1" :max="craftMax" :disabled="busy" @change="craftQty = craftCount" />
            <small v-if="quote">{{ t('games.homestead.prepStatus.qtyLimit', { n: quote.maxQty }) }}</small>
            <button type="button" class="hs-mini" v-if="quote?.maxQty && quote.maxQty !== craftCount" @click="craftQty = quote.maxQty">
              {{ t('games.homestead.prepStatus.useLimit', { n: quote.maxQty }) }}
            </button>
          </label>
          <details v-if="materialSteps.length" class="bench-info">
            <summary>{{ $t('games.homestead.workCard.batching', { n: materialSteps.length }) }}</summary>
            <MaterialSteps :steps="materialSteps" :busy="busy" @inspect="inspectMaterial" @trace="emit('trace', origin(), $event)" />
          </details>
          <template v-if="!replacing && !confirmation && entry.row.alternate && !Object.keys(selections).length">
            <p>{{ entry.row.alternate.text }}</p>
            <div class="hs-recipe-line">
              <button class="hs-mini" :disabled="busy || !entry.row.alternate.ok" @click="startCraft(true)">
                {{ t('games.homestead.services.useFind', { name: entry.row.alternate.name }) }}
              </button>
              <button class="hs-mini" :disabled="busy || queueFull || !entry.row.alternate.ok" @click="startCraft(true, true)">
                {{ $t('games.homestead.queue.add') }}
              </button>
            </div>
          </template>
          <div v-if="confirmation" class="hs-inspector" role="group" :aria-label="$t('games.homestead.remake.confirmReplace')">
            <p v-if="feed">{{ t('games.homestead.arsenal.keep', { name: feed.name + ' +' + feed.enhance + ' #' + feed.id }) }}</p>
            <p v-else>
              {{
                $t('games.homestead.remake.' + (replacing ? 'replaceCheck' : 'upgradeCheck'), {
                  tier: quote.tier,
                  item: itemName(selectedMaterial(quote.craftSpec)),
                  coins: quote.coins,
                })
              }}
            </p>
            <p v-if="quote">{{ quote.materials.map((m) => itemName(m.item) + ' × ' + m.qty).join(' · ') }}</p>
            <div class="hs-recipe-line">
              <button type="button" class="hs-mini" :disabled="busy" @click="confirmation = null">{{ $t('common.cancel') }}</button>
              <button
                type="button"
                class="hs-card-go"
                :disabled="busy || !canCraft || (confirmation.queued && queueFull)"
                @click="startCraft(confirmation.useFind, confirmation.queued, true)"
              >
                {{
                  feed
                    ? t('games.homestead.arsenal.confirm')
                    : $t('games.homestead.remake.' + (confirmation.queued ? 'queueReplace' : 'confirmReplace'))
                }}
              </button>
            </div>
          </div>
        </div>
        <template v-if="entry && !confirmation" #footer>
          <div class="bench-buttons">
            <button type="button" class="hs-mini" :disabled="busy || queueFull || !canCraft" @click="startCraft(false, true)">
              {{ $t('games.homestead.queue.add') }}
            </button>
            <button type="button" class="hs-card-go" :disabled="busy || !canCraft" @click="startCraft(false)">
              {{
                replacing
                  ? $t('games.homestead.remake.replace')
                  : entry.tool && entry.row.tier
                    ? $t(entry.row.maxed ? 'games.homestead.toolMaxed' : 'games.homestead.toolUpgrade')
                    : $t('games.homestead.gear.craft')
              }}
            </button>
          </div>
        </template>
      </ActionDialog>
      <!-- 宝石:点一颗弹窗看配方(精华或低一阶宝石 + 常规素材),开工后产物直接进背包 -->
      <ActionDialog v-if="!enhancing" v-model="gemOpen" sheet :title="gemEntry?.name || ''">
        <template #header="{ titleId }">
          <WorkHeading
            v-if="gemEntry"
            :title-id="titleId"
            :data-hs-item="gemEntry.code"
            :name="gemEntry.name"
            :brief="$t('games.homestead.gem.craftLine', { n: gemEntry.tier })"
            :level="gemEntry.requireLevel"
            :locked="gemEntry.levelOk === false"
          >
            <MaterialIcon :code="gemEntry.code" />
          </WorkHeading>
        </template>
        <div v-if="gemEntry" class="bench-sheet">
          <section v-if="gemEntry.effectText" class="bench-attrs">
            <b>{{ $t('games.homestead.workCard.stats') }}</b>
            <p>{{ gemEntry.effectText }}</p>
            <p v-if="gemEntry.combat">{{ $t('games.homestead.gem.combatHint') }}</p>
          </section>
          <CraftCosts
            :materials="gemEntry.craft.materials"
            :coins="gemEntry.craft.coins"
            :count="gemCount"
            :wallet="coins"
            :inventory="inventory"
            :item-name="itemName"
            @inspect="$emit('inspect', $event)"
          />
          <div class="bench-yield">
            <b>{{ $t('games.homestead.workCard.gain') }}</b>
            <strong>{{ gemEntry.name }} ×{{ gemCount }}</strong>
            <small v-if="gemEntry.eta">{{ gemEntry.perMs ? etaText(gemEntry.perMs * gemCount) : gemEntry.eta }}</small>
          </div>
          <p v-if="gemEntry.pending" role="status">{{ gemEntry.pending }}</p>
          <label class="bench-count" v-if="!gemEntry.pending && gemEntry.maxQty > 1">
            {{ t('games.homestead.workshop.qtyLabel') }}
            <input v-model.number="gemQty" type="number" min="1" :max="gemEntry.maxQty" :disabled="busy" @change="gemQty = gemCount" />
          </label>
        </div>
        <template v-if="gemEntry" #footer>
          <div class="bench-buttons">
            <button type="button" class="hs-mini" :disabled="busy || queueFull || !gemEntry.ok" @click="startGemCraft(true)">
              {{ $t('games.homestead.queue.add') }}
            </button>
            <button class="hs-card-go" type="button" :disabled="busy || !gemEntry.ok" @click="startGemCraft(false)">
              {{
                gemEntry.levelOk === false
                  ? $t('games.homestead.workCard.needLevel', { n: gemEntry.requireLevel })
                  : $t('games.homestead.gear.craft')
              }}
            </button>
          </div>
        </template>
      </ActionDialog>
      <!-- 强化页留一张常驻卡:没选东西时按钮也在原位;弹窗关掉后可从这张卡再打开 -->
      <article v-if="enhancing" class="hs-inspector is-idle">
        <h3>{{ entry ? entry.name : $t('games.homestead.picker.enhanceIdle') }}</h3>
        <p class="hs-empty">{{ $t('games.homestead.picker.enhanceHint') }}</p>
        <button v-if="entry" class="hs-card-go" :disabled="busy" @click="enhanceOpen = true">
          {{ $t('games.homestead.gear.enhance') }}
        </button>
        <button v-else class="hs-card-go" disabled>{{ $t('games.homestead.picker.enhanceStart') }}</button>
      </article>
      <!-- 选物共用详情，点强化才进消耗、成功率和保护料确认。 -->
      <ActionDialog v-if="enhancing" v-model="enhanceOpen" :title="entry?.name || ''">
        <template v-if="entry">
          <button type="button" class="hs-mini" @click="openGuide">
            <GearIcon :code="entry.code" :tier="entry.row.tier" :fallback="entry.icon" />
            {{ $t('games.homestead.guide.openDetail') }} ›
          </button>
          <div v-if="cost" class="hs-recipe-line">
            <strong>{{ $t('games.homestead.workshop.inputs') }}</strong>
            <span>{{ $t('games.homestead.costCoins', { coins: cost.coins.toLocaleString() }) }}</span>
            <button v-for="m in cost.materials" :key="m.item" class="hs-mini" :data-hs-item="m.item" @click="$emit('inspect', m.item)">
              {{ itemName(m.item) }} ×{{ m.qty }}
            </button>
          </div>
          <p>
            {{ $t('games.homestead.enhance.level', { n: entry.row.enhance, max: entry.tool ? entry.row.maxEnhance : entry.row.max }) }} ·
            {{ entry.row.rateText }}
          </p>
          <p v-if="entry.row.bagTiers && entry.row.wornText">{{ entry.row.wornText }}</p>
          <p v-if="!entry.row.bagTiers && cost && entry.row.nextMultiplierBp != null">
            {{
              $t('games.homestead.enhance.target', {
                n: entry.row.enhance + 1,
                from: entry.row.multiplierBp / 10000,
                to: entry.row.nextMultiplierBp / 10000,
              })
            }}
          </p>
          <p v-if="entry.row.enhanceLackText" class="hs-short">{{ $t('games.homestead.costLack', { list: entry.row.enhanceLackText }) }}</p>
          <label v-if="entry.row.enhanceRate > 0 && entry.row.enhanceRate < 10000">
            <input type="checkbox" :checked="isCharm(charmId)" :disabled="busy || !charmQty" @change="toggleCharm(charmId)" />
            {{ $t('games.homestead.enhance.charmHint', { n: charmQty }) }}
          </label>
          <label v-if="isCharm(charmId) && cost">
            {{ $t('games.homestead.enhance.protectFrom') }}
            <select v-model="minProtectLevel" :disabled="busy">
              <option v-for="n in (entry.tool ? entry.row.maxEnhance : entry.row.max) + 1" :key="n" :value="n - 1">+{{ n - 1 }}</option>
            </select>
          </label>
          <div v-if="showProtection" class="hs-qty-panel hs-protect">
            <p>{{ t('games.homestead.services.protectionHint') }}</p>
            <!-- 附加消耗也做成虚线槽:点下面材料放进来,再点槽位取消 -->
            <div class="hs-protect-slots" role="group" :aria-label="t('games.homestead.services.protectionPool')">
              <button
                v-for="(slot, index) in choices"
                :key="index"
                type="button"
                class="hs-protect-slot"
                :data-hs-item="slot || undefined"
                :class="{ 'is-filled': slot }"
                :disabled="busy || !slot"
                @click="clearProtect(index)"
              >
                <template v-if="slot">
                  <MaterialIcon :code="slot" />
                  <span class="hs-protect-name">{{ itemName(slot) }}</span>
                </template>
                <template v-else>
                  <span class="hs-protect-plus" aria-hidden="true">+</span>
                  <span class="hs-protect-name">{{ t('games.homestead.services.protectionSlot', { n: index + 1 }) }}</span>
                </template>
              </button>
            </div>
            <p v-if="protectionOptions.length" class="hs-protect-pool-label">
              {{ t('games.homestead.services.protectionPool') }}
            </p>
            <ItemTiles
              v-if="protectionOptions.length"
              dashed
              :rows="protectRows"
              :label="t('games.homestead.services.protectionPool')"
              @select="fillProtect($event.code)"
            />
            <p v-if="!protectionReady" class="hs-short">{{ t('games.homestead.services.protectionShort') }}</p>
            <p v-else-if="protectionRate > 0">{{ t('games.homestead.services.protectionRate', { rate: protectionRate / 100 }) }}</p>
          </div>
          <div class="hs-recipe-line">
            <button class="hs-card-go" :disabled="busy || !entry.row.canEnhance || !protectionReady" @click="attempt()">
              {{ $t('games.homestead.serviceJob.enhanceStart', { eta: serviceEtaText('ENHANCE', entry.row.tier, 1) }) }}
            </button>
            <button class="hs-mini" :disabled="busy || queueFull || !entry.row.canEnhance || !protectionReady" @click="attempt(true)">
              {{ $t('games.homestead.queue.add') }}
            </button>
            <button
              v-if="entry.row.wornDown"
              class="hs-mini"
              :disabled="busy || !entry.row.canRepair"
              @click="entry.tool ? repairTool(entry.row) : repairGear(entry.row)"
            >
              {{ $t('games.homestead.enhance.repair') }} · {{ entry.row.repairHint }}
            </button>
          </div>
        </template>
      </ActionDialog>
    </div>
  </template>
</template>
<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import ItemTiles from './ItemTiles.vue'
import { gearTier } from '@/utils/games/homesteadTier.js'
import { isTieredTool } from './ToolArt'
import { gearArtwork } from './gearArt'
import { itemArt } from './productionArt'
import ItemPicker from './ItemPicker.vue'
import ActionDialog from './ActionDialog.vue'
import WorkHeading from './WorkHeading.vue'
import CraftCosts from './CraftCosts.vue'
import GearIcon from './GearIcon.vue'
import WeaponStyle from './WeaponStyle.vue'
import { weaponRoute } from './weaponRoutes'
import GearStatLine from './GearStatLine.vue'
import StatIcon from './StatIcon.vue'
import CarryTiers from './CarryTiers.vue'
import ToolGallery from './ToolGallery.vue'
import MaterialIcon from './MaterialIcon.vue'
import GearChanges from './GearChanges.vue'
import CraftSelection from './CraftSelection.vue'
import MaterialSteps from './MaterialSteps.vue'
import { selectedMaterial, craftEffectLines } from './craftMaterials'
import { gearPurpose } from '@/utils/games/homesteadComparison'
import { DOLL_SLOTS } from '@/utils/games/homesteadDoll'
import { supplyGoal } from '@/utils/games/homesteadPlan'
import { slotFamily } from '@/utils/games/homestead'
const props = defineProps({
  embedded: Boolean,
  itemName: Function,
  enhancing: Boolean,
  customCraft: Boolean,
  skillRows: { type: Array, default: () => [] },
  setRows: { type: Array, default: () => [] },
  slotRows: { type: Array, default: () => [] },
  attrsTextOf: Function,
  tools: Array,
  gear: Array,
  busy: Boolean,
  charmQty: Number,
  isCharm: Function,
  toggleCharm: Function,
  craftTool: Function,
  craftGear: Function,
  gemRows: Array,
  craftGem: Function,
  /** 队列满了:「加入队列」按不动,只能立即执行 */
  queueFull: Boolean,
  research: Object,
  researchFocus: Number,
  durationText: Function,
  nowMs: Number,
  workshop: String,
  researchGear: Function,
  enhanceToolRow: Function,
  enhanceGear: Function,
  repairTool: Function,
  repairGear: Function,
  protectionOptions: { type: Array, default: () => [] },
  protectionRules: Object,
  serviceEtaText: Function,
  etaText: Function,
  // 强化页预选实例(任务装备条跳过来时带的那件)
  focus: { type: [Number, String], default: 0 },
  restoreCraft: Object,
  planMaterials: Function,
  inventory: Object,
  coins: Number,
})
const emit = defineEmits(['selection', 'inspect', 'trace', 'supply', 'remember', 'locate'])
const { t, te } = useI18n()
/** 装备工艺档位名(T1 学徒…T9 宗师),档位只可能是 1/3/5/7/9 */
const bandName = (tier) => {
  const key = 'games.homestead.workshop.gearBand.T' + tier
  return te(key) ? t(key) : ''
}
const researchPanel = ref(null)
const studyTier = ref(props.researchFocus)
const studyOpen = ref(!!props.researchFocus)
defineExpose({ studyOpen })
watch(
  () => props.researchFocus,
  (tier) => {
    if (tier) {
      studyTier.value = tier
      studyOpen.value = true
    }
  },
)
const study = computed(() => props.research?.stages.find((row) => row.tier === studyTier.value) || props.research?.stages[0])
const isNext = computed(() => study.value?.tier === props.research?.next?.tier)
const remainingTime = computed(() => {
  const ms = props.research.finishAt - props.nowMs
  return ms > 0 ? props.durationText(ms) : t('games.homestead.prepStatus.toFinish')
})
const researchGoal = computed(() => {
  const next = study.value
  if (!next) return null
  const label = t('games.homestead.workshop.study', { n: next.tier, name: bandName(next.tier) })
  return { ...supplyGoal('RESEARCH', label, next.materials, props.workshop), tier: next.tier }
})
const researchSteps = computed(() =>
  researchGoal.value && (!isNext.value || !props.research.pending) ? props.planMaterials?.(researchGoal.value.inputs, 1)?.steps || [] : [],
)
function viewResearch() {
  studyOpen.value = true
  studyTier.value = entry.value.row.band
  emit('remember', origin())
  if (!props.embedded) craftOpen.value = false
  nextTick(() => researchPanel.value?.scrollIntoView({ block: 'nearest' }))
}
// 工具与装备分开列,同一门手艺里两样都可能造;分组后按组各自成网格
// 强化页只给「还能动手」的:没到顶或磨损失修
const canEnhance = (row, tool) => (tool ? row.enhance < row.maxEnhance : row.enhance < row.max) || row.wornDown > 0
/** 尚未绘制的装备沿用纸娃娃的部位符号。 */
const familyIcons = Object.fromEntries(DOLL_SLOTS.map((slot) => [slotFamily(slot.code), slot.icon]))
const toolEntries = computed(() =>
  props.tools
    .filter((row) => !props.enhancing || canEnhance(row, true))
    .map((row) => ({
      key: row.code,
      code: row.code,
      tier: row.tier,
      name: row.name,
      icon: row.icon,
      enhance: props.enhancing ? row.enhance : 0,
      badge: props.enhancing ? '' : t('games.homestead.workCard.level', { n: row.requireLevel }),
      muted: !props.enhancing && (row.levelOk === false || !!row.gate),
      row,
      tool: true,
    })),
)
const gearEntries = computed(() =>
  props.gear
    .filter((row) => !props.enhancing || canEnhance(row, false))
    .map((row) => ({
      key: row.id ?? row.code,
      code: row.code,
      name: row.name,
      icon: familyIcons[row.family] || '🏅',
      tier: row.tier || gearTier(row),
      enhance: props.enhancing ? row.enhance : 0,
      badge: props.enhancing ? '' : t('games.homestead.workCard.level', { n: row.requireLevel }),
      muted: !props.enhancing && (row.levelOk === false || !!row.gate),
      row,
      tool: false,
    })),
)
const gearFilter = ref('all')
const filterKey = (row) => row.attackType || (row.branch ? 'armor' : null)
const gearFilters = computed(() => [...new Set(gearEntries.value.map((item) => filterKey(item.row)).filter(Boolean))])
watch(gearFilters, (keys) => {
  if (!keys.includes(gearFilter.value)) gearFilter.value = 'all'
})
const gearGroups = computed(() => {
  const groups = { life: [], battle: [], both: [] }
  for (const entry of gearEntries.value)
    if (gearFilter.value === 'all' || filterKey(entry.row) === gearFilter.value) groups[gearPurpose(entry.row)].push(entry)
  return Object.entries(groups)
    .filter(([, rows]) => rows.length)
    .map(([key, rows]) => ({ key, rows, label: t('games.homestead.workshopLabels.' + key) }))
})
const entries = computed(() => [...toolEntries.value, ...gearEntries.value])
// 宝石和工具/装备不是一类产物(直接进背包),单独一组、单独弹窗,不进 entries
const gemEntries = computed(() =>
  (props.gemRows || []).map((row) => ({
    key: row.code,
    code: row.code,
    name: row.name,
    icon: '💎',
    tier: row.tier,
    badge: t('games.homestead.workCard.level', { n: row.requireLevel }),
    muted: row.levelOk === false,
    row,
  })),
)
const gemChosen = ref('')
const gemOpen = ref(false)
const gemEntry = computed(() => (props.gemRows || []).find((row) => row.code === gemChosen.value) || null)
function pickGemRow(code) {
  gemChosen.value = code
  gemOpen.value = true
}
// 与装备打造一样可一次排多件:件数默认 1,换宝石归位,上限由铜板与材料共同封顶
const gemQty = ref(1)
const gemCount = computed(() => {
  const max = Number(gemEntry.value?.maxQty) || 1
  const n = Math.floor(Number(gemQty.value) || 1)
  return Math.min(max, Math.max(1, n))
})
watch(
  () => gemChosen.value,
  () => {
    gemQty.value = 1
  },
)
/** 宝石按件读条、走工坊队列;queued=true 排到队尾,不带就是插队立即开工 */
async function startGemCraft(queued = false) {
  if (!gemEntry.value || props.busy) return
  const res = await props.craftGem(gemEntry.value.code, gemCount.value, queued)
  if (res) gemOpen.value = false
}
const chosen = ref(null)
// 强化选中工具/装备就弹面板弹窗;页内只留虚线选物区和空闲提示卡
const enhanceOpen = ref(false)
// 制作装备点图纸同样弹窗看配方
const craftOpen = ref(false)
const selections = ref({})
const quote = ref(null)
const wearKey = computed(() =>
  props.slotRows.map((row) => [row.gear?.id, row.gear?.power, row.tool?.code, row.tool?.tier, row.tool?.enhance].join(':')).join('/'),
)
const productAttrs = computed(() =>
  quote.value?.productStats ? props.attrsTextOf?.(quote.value.productStats) : entry.value?.row?.attrsText,
)
const productPower = computed(() => quote.value?.productPower ?? entry.value?.row?.power)
const craftSlot = ref(null)
const trialOpen = ref(false)
const craftTrials = computed(() =>
  (quote.value?.comparisons || []).flatMap((data) => {
    const slot = props.slotRows.find((row) => row.code === data.slot)
    if (!slot || (slot.gear?.id || 0) !== (data.currentId || 0) || (slot.tool?.code || '') !== (data.currentTool || '')) return []
    const current = slot.gear?.name || slot.tool?.name || t('games.homestead.compareGear.openSlot')
    return [{ ...data, label: slot.name + ' · ' + current }]
  }),
)
const craftTrial = computed(() => craftTrials.value.find((row) => row.slot === craftSlot.value) || craftTrials.value[0])
const toolAuxiliary = computed(() =>
  craftEffectLines(quote.value?.craftSpec, t, te, quote.value?.productStats).join(t('games.homestead.listSep')),
)
const replacing = ref(false)
const confirmation = ref(null)
const feedId = ref(null)
const feed = computed(() => entry.value?.row?.inheritFrom?.find((row) => row.id === feedId.value))
const routeEntries = computed(() => (entry.value?.tool ? [] : weaponRoute(gearEntries.value, entry.value?.row)))
watch(feedId, () => {
  confirmation.value = null
})
const canReplace = computed(
  () => props.customCraft && entry.value?.tool && entry.value.row.tier > 0 && !entry.value.code.startsWith('OFF_'),
)
const quoteEnabled = computed(
  () => props.customCraft && entry.value && (!entry.value.row.maxed || replacing.value) && !entry.value.code.startsWith('OFF_'),
)
const canCraft = computed(() => {
  if (!quoteEnabled.value) return entry.value?.row?.ok
  if (entry.value.tool && entry.value.row.pending) return false
  return (
    quote.value?.ready &&
    (entry.value.tool || craftCount.value <= quote.value.maxQty) &&
    quote.value.unlocked &&
    !quote.value.sameMaterial &&
    (!replacing.value || !!selectedMaterial(quote.value.craftSpec))
  )
})
function chooseMode(replace) {
  feedId.value = null
  replacing.value = replace
  confirmation.value = null
  selections.value = {}
  quote.value = null
}
function pickCraft(key) {
  if (props.embedded) studyOpen.value = false
  trialOpen.value = false
  craftSlot.value = null
  chosen.value = key
  const row = toolEntries.value.find((one) => one.key === key)
  chooseMode(!!(props.customCraft && row?.row.maxed && !row.code.startsWith('OFF_')))
  craftOpen.value = true
  if (props.embedded) emit('selection', key)
}
watch(craftOpen, (value) => {
  if (!value && props.embedded) emit('selection', '')
})
watch(quote, () => {
  confirmation.value = null
})
/** 图纸/强化面板里点「完整详情」:交给页面那份物品详情(图标、描述、实值属性、来源用途) */
function openGuide() {
  if (entry.value?.code) emit('inspect', props.enhancing ? { code: entry.value.code, id: entry.value.row.id } : entry.value.code)
}
/** 开工成功就把弹窗收起,工序进度回到工作位那条卡上 */
/** queued=true 是「加入队列」:排到队尾,正在做的活不被打断;不带就是插到队头立即开工 */
async function startCraft(useFind, queued = false, confirmed = false) {
  if (!entry.value || props.busy || (queued && props.queueFull) || (!useFind && !canCraft.value)) return
  if (feedId.value != null && !feed.value) return
  if (!confirmed && (replacing.value || quote.value?.doubled || feed.value)) {
    confirmation.value = { queued, useFind }
    return
  }
  const { tool, row } = entry.value
  const selected = Object.keys(selections.value).length
    ? selections.value
    : replacing.value
      ? quote.value?.craftSpec?.selections
      : undefined
  const res = await (tool
    ? props.craftTool(row.code, useFind, queued, selected, replacing.value)
    : feed.value
      ? props.craftGear(row.code, useFind, 1, queued, selected, [feed.value.id])
      : props.craftGear(row.code, useFind, craftCount.value, queued, selected))
  if (res) craftOpen.value = false
}
// 任务装备条点「强化」过来时预选那件(列表里没有就保持原状),顺手把强化面板弹出来
watch(
  () => props.focus,
  (id) => {
    if (!id) return
    if (gemEntries.value.some((gem) => gem.code === id)) return pickGemRow(id)
    if (!entries.value.some((r) => String(r.key) === String(id))) return
    if (props.enhancing) {
      chosen.value = id
      enhanceOpen.value = true
    } else {
      pickCraft(id)
      const draft = props.restoreCraft
      if (draft?.code === id) {
        chooseMode(draft.replace)
        selections.value = { ...draft.selections }
        trialOpen.value = !!draft.trialOpen
        craftSlot.value = draft.craftSlot || null
      }
    }
  },
  { immediate: true },
)
// 强化只剩弹窗场景;切到制作装备或离开强化页时把弹窗收掉
watch(
  () => props.enhancing,
  (now) => {
    if (now) {
      craftOpen.value = false
      gemOpen.value = false
    } else enhanceOpen.value = false
  },
)
function pickEnhance(key) {
  chosen.value = key
  openGuide()
}
const entry = computed(
  () => entries.value.find((r) => String(r.key) === String(chosen.value)) || (props.enhancing ? null : entries.value[0]),
)
// 装备打造可一次排多件:件数默认 1,切换蓝本时归位;上限由铜板与材料共同封顶
const craftQty = ref(props.restoreCraft?.code === props.focus ? props.restoreCraft.runs : 1)
const craftMax = computed(() =>
  feedId.value != null ? 1 : quoteEnabled.value ? (entry.value?.row.unique ? 1 : 999) : Number(entry.value?.row?.maxQty) || 1,
)
const craftCount = computed(() => {
  const n = Math.floor(Number(craftQty.value) || 1)
  return Math.min(craftMax.value, Math.max(1, n))
})
watch(
  () => entry.value?.key,
  () => {
    craftQty.value = 1
  },
)
const pickerGroups = computed(() =>
  [
    {
      key: 'TOOL',
      name: t('games.homestead.category.TOOL'),
      rows: toolEntries.value.map((row) => ({
        key: String(row.key),
        code: row.code,
        tier: row.tier,
        name: row.name,
        icon: row.icon,
        enhance: row.row.enhance,
        badge: '',
      })),
    },
    {
      key: 'GEAR',
      name: t('games.homestead.category.GEAR'),
      rows: gearEntries.value.map((row) => ({
        key: String(row.key),
        code: row.code,
        name: row.name,
        icon: row.icon,
        tier: row.row.tier || gearTier(row.row),
        enhance: row.row.enhance,
        badge: '',
      })),
    },
  ].filter((group) => group.rows.length),
)
const cost = computed(() => (props.enhancing ? entry.value?.row.enhanceCost : entry.value?.row.craftCost))
const recipe = computed(() => (quoteEnabled.value ? quote.value?.materials : cost.value?.materials))
const materialSteps = computed(() =>
  craftOpen.value && recipe.value?.length ? props.planMaterials?.(recipe.value, entry.value?.tool ? 1 : craftCount.value)?.steps || [] : [],
)
function origin() {
  const { code, name, row, tool } = entry.value
  return {
    craft: true,
    code,
    name,
    skill: row.craftSkill,
    inputs: recipe.value || [],
    runs: tool ? 1 : craftCount.value,
    replace: replacing.value,
    selections: { ...selections.value },
    trialOpen: trialOpen.value,
    craftSlot: craftSlot.value,
  }
}
function inspectMaterial(item) {
  emit('inspect', item, origin())
}
const charmId = computed(() => (entry.value?.tool ? 'TOOL:' + entry.value.row.code : entry.value?.row.id))
const minProtectLevel = ref(0)
const choices = ref(['', '', ''])
watch(charmId, () => (choices.value = ['', '', '']))
const showProtection = computed(
  () =>
    entry.value?.row.enhanceRate > 0 &&
    entry.value.row.enhanceRate < 10000 &&
    !(props.charmQty && props.isCharm(charmId.value) && entry.value.row.enhance >= minProtectLevel.value) &&
    !!props.protectionRules &&
    props.protectionOptions.length > 0,
)
const materials = computed(() => {
  if (!showProtection.value) return []
  const selected = new Map()
  for (const code of choices.value.filter(Boolean)) selected.set(code, (selected.get(code) || 0) + 1)
  return Array.from(selected, ([code, qty]) => ({ code, qty }))
})
const materialByCode = computed(() => new Map(props.protectionOptions.map((row) => [row.code, row])))
/** 可选保护料:点一下进下一个空槽;库存/槽位满了置灰 */
const protectRows = computed(() => {
  const used = new Map()
  for (const code of choices.value.filter(Boolean)) used.set(code, (used.get(code) || 0) + 1)
  const full = choices.value.filter(Boolean).length >= choices.value.length
  return props.protectionOptions.map((row) => ({
    key: row.code,
    code: row.code,
    name: row.name,
    tier: row.tier,
    badge: '×' + row.qty,
    muted: full || (used.get(row.code) || 0) >= row.qty,
  }))
})
function fillProtect(code) {
  if (props.busy) return
  const row = materialByCode.value.get(code)
  const index = choices.value.findIndex((slot) => !slot)
  if (!row || index < 0) return
  const used = choices.value.filter((slot) => slot === code).length
  if (used >= row.qty) return
  const next = choices.value.slice()
  next[index] = code
  choices.value = next
}
function clearProtect(index) {
  const next = choices.value.slice()
  next[index] = ''
  choices.value = next
}
const protectionReady = computed(() =>
  materials.value.every(({ code, qty }) => {
    const base = (cost.value?.materials || []).filter((row) => row.item === code).reduce((sum, row) => sum + row.qty, 0)
    return (materialByCode.value.get(code)?.qty || 0) >= base + qty
  }),
)
const protectionRate = computed(() => {
  if (!materials.value.length || !protectionReady.value) return 0
  const { baseBp, stepBp, minBp, maxBp } = props.protectionRules
  const materialTier = Math.min(...materials.value.map(({ code }) => materialByCode.value.get(code).tier))
  const quantity = materials.value.reduce((sum, row) => sum + row.qty, 0)
  return Math.min(maxBp, Math.max(minBp, baseBp + stepBp * (materialTier - entry.value.row.tier + quantity - 1)))
})
// 强化现在是一趟计时工作:点下去只是开工,结果由完成回执统一提示,这里只管把保护料选完清掉
async function attempt(queued = false) {
  const { tool, row } = entry.value
  const selected = materials.value
  const res = await (tool
    ? props.enhanceToolRow(row, selected, minProtectLevel.value, queued)
    : props.enhanceGear(row, selected, minProtectLevel.value, queued))
  choices.value = ['', '', '']
  // 开工成功就把弹窗收起,工序进度回到工作位那条卡上
  if (res) enhanceOpen.value = false
}
</script>
<style scoped>
.bench-work {
  display: grid;
  align-content: start;
  gap: 12px;
  min-width: 0;
}
.bench-work-section {
  display: grid;
  min-width: 0;
  gap: 8px;
}
.bench-work-section + .bench-work-section {
  margin-top: 8px;
}
.bench-work-heading {
  margin: 0;
  font-size: 14px;
  color: var(--color-text);
}
.bench-work .work-cards.hs-tiles {
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 164px), 1fr));
  gap: 8px;
}
.bench-work .work-cards :deep(.hs-tile) {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 9px;
  min-height: 55px;
  padding: 8px;
  text-align: start;
  background: var(--color-card);
  box-shadow: none;
}
.bench-mark {
  --hs-material-size: 100%;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  overflow: hidden;
  border-radius: 8px;
  color: var(--gs-accent);
  background: color-mix(in srgb, var(--gs-accent) 10%, var(--color-card));
}
.bench-mark :deep(.gear-icon) {
  font-size: 28px;
  line-height: 1;
}
.bench-glyph {
  font-size: 22px;
  line-height: 1;
}
.bench-copy {
  display: grid;
  align-content: center;
  gap: 2px;
  min-width: 0;
  overflow-wrap: anywhere;
}
.bench-copy strong {
  font-size: 13px;
  font-weight: 650;
}
.bench-copy small {
  font-size: 12px;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.weapon-filters,
.weapon-route {
  display: flex;
  gap: 6px;
  max-width: 100%;
  overflow-x: auto;
  padding-block: 4px;
  scrollbar-width: thin;
}
.weapon-filters button,
.weapon-route button {
  flex: none;
  white-space: nowrap;
}
.weapon-filters button[aria-pressed='true'],
.weapon-route button[aria-current] {
  color: var(--gs-accent, var(--color-brand));
  border-color: currentColor;
  background: rgba(var(--color-brand-rgb), 0.09);
  opacity: 1;
}
.weapon-route button {
  display: grid;
  grid-template-columns: 26px auto;
  grid-template-rows: auto auto;
  align-items: center;
  gap: 0 6px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  color: inherit;
  background: transparent;
  padding: 4px 8px;
  text-align: start;
  font-size: 12px;
  cursor: pointer;
}
.weapon-route button > :first-child {
  grid-row: span 2;
  width: 26px;
  height: 26px;
}
.weapon-route small {
  color: var(--color-text-secondary);
}
.bench-count select {
  min-width: 0;
  max-width: 75%;
}
.research {
  padding: 10px 12px;
  margin-bottom: 16px;
  border-radius: 12px;
  background: var(--color-card);
  color: var(--color-text);
  font-size: 13px;
}
.research > summary {
  cursor: pointer;
  line-height: 24px;
}
.research > summary small {
  margin-inline-start: 10px;
  color: var(--gs-accent);
  font-size: 12px;
}
.research[open] > * + * {
  margin-block: 10px 0;
}
.bench-sheet {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
  font-size: 13px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
.bench-sheet p {
  margin: 0;
}
.bench-attrs {
  display: grid;
  gap: 4px;
  background: var(--hs-tone);
  color: var(--color-text-secondary);
  padding: 10px 12px;
  font-size: 13px;
  border-radius: 10px;
}
.bench-attrs p {
  color: var(--gs-accent);
}
.attr-label,
.bench-yield,
.bench-count,
.bench-links {
  display: flex;
  gap: 6px 12px;
  align-items: center;
  flex-wrap: wrap;
}
.attr-label {
  color: var(--color-text);
}
.attr-label span:last-child,
.bench-yield small,
.bench-count small {
  margin-inline-start: auto;
}
.bench-links {
  justify-content: space-between;
}
.bench-links details[open] {
  width: 100%;
}
.bench-links .hs-craft-trial {
  margin-block: 0;
}
.bench-info summary,
.bench-more {
  color: var(--gs-accent);
  cursor: pointer;
  font: inherit;
}
.bench-more {
  background: transparent;
  border: 0;
  padding: 4px 0;
}
.bench-yield {
  padding-block: 8px;
  border-block: 1px solid var(--color-border);
}
.bench-yield strong {
  color: var(--gs-accent);
}
.bench-count input {
  width: 84px;
  min-width: 0;
  padding: 8px;
  border-radius: 8px;
  background: var(--color-bg);
  color: var(--color-text);
  border: 1px solid var(--color-border);
  font: inherit;
}
.bench-count small,
.bench-yield small {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.bench-buttons {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  width: 100%;
}
.bench-buttons button {
  width: 100%;
  min-height: 42px;
}
.hs-craft-trial {
  margin-block: 6px;
  min-width: 0;
}
.hs-craft-trial summary {
  color: var(--gs-accent);
  cursor: pointer;
  font-weight: 600;
  padding-block: 5px;
  overflow-wrap: anywhere;
}
.hs-craft-trial .hs-mini[aria-pressed='true'] {
  border-color: var(--gs-accent);
}

.research-path,
.research-status {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 6px;
}
.research-path button[aria-pressed='true'] {
  border-color: var(--gs-accent);
  color: var(--gs-accent);
  background: color-mix(in srgb, var(--gs-accent) 10%, var(--color-card));
}
.research-status b,
.research-effect b {
  color: var(--gs-accent);
}
.research-effect,
.research-status {
  margin: 0;
  font-size: 12px;
  line-height: 1.55;
  color: var(--color-text-secondary);
}
.research-path button,
.study-first,
.research-items button {
  white-space: normal;
  padding-inline: 6px;
}
.research-items {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
}
.research-items button {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  max-width: 100%;
  min-height: 34px;
}
.research-items b {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.research-items span {
  overflow-wrap: anywhere;
}
.research-items button.hs-short {
  color: var(--color-danger);
}
.research-plan {
  min-width: 0;
}
.research-plan summary {
  cursor: pointer;
  padding: 5px 0;
  color: var(--gs-accent);
  font-weight: 600;
  font-size: 13px;
}
.gear-section :deep(.hs-tiles) {
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 135px), 1fr));
}
.gear-section :deep(.hs-tile-count) {
  line-height: 15px;
}

@media (max-width: 680px) {
  .bench-work .work-cards.hs-tiles {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
.hs-protect-slots {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 6px;
}
.hs-protect-slot {
  display: grid;
  place-items: center;
  gap: 2px;
  min-height: 54px;
  padding: 6px 4px;
  border: 1px dashed var(--hs-line, var(--color-border));
  border-radius: 8px;
  background: rgba(var(--color-card-rgb), 0.45);
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 11px;
  cursor: pointer;
}
.hs-protect-slot.is-filled {
  border-style: solid;
  border-color: color-mix(in srgb, var(--gs-accent) 55%, var(--color-border));
  background: color-mix(in srgb, var(--gs-accent) 10%, var(--color-card));
  color: var(--color-text);
}
.hs-protect-slot:where(:enabled):hover {
  border-color: var(--gs-accent);
}
.hs-protect-plus {
  font-size: 18px;
  font-weight: 700;
  line-height: 1;
}
.hs-protect-name {
  overflow-wrap: anywhere;
  text-align: center;
}
.hs-protect-pool-label {
  margin: 2px 0 0;
  color: var(--color-text-secondary);
  font-size: 12px;
}
</style>
