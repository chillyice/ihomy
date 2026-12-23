<template>
  <section v-if="region" class="arena" :class="{ 'is-earnings': earningsOpen }" :data-phase="phase" :data-tab="tab">
    <ProfessionSheet v-if="professions?.rows?.length" :professions="professions" :focus-profession="focusProfession" />
    <nav class="arena-tabs">
      <button
        v-for="key in TABS"
        :key="key"
        type="button"
        class="arena-tab"
        :class="{ on: !earningsOpen && tab === key }"
        :aria-pressed="!earningsOpen && tab === key"
        :disabled="running && key !== tab"
        @click="switchTab(key)"
      >
        {{ $t('games.homestead.battle.tabs.' + key.toLowerCase()) }}
      </button>
      <button
        class="arena-tab"
        type="button"
        :aria-pressed="earningsOpen"
        :class="{ on: earningsOpen }"
        @click="earningsOpen = !earningsOpen"
      >
        {{ art('profits') }}
      </button>
    </nav>

    <BattleEarnings
      v-if="earningsOpen"
      :record="earnings"
      :active="running"
      :title="earningsTitle"
      :item-name="itemName"
      :pattern-name="patternName"
      :skill-name="(code) => pickName(battleTable?.get(code), locale) || code"
      @back="earningsOpen = false"
      @blueprint="$emit('blueprint', $event)"
      @inspect="$emit('inspect', $event)"
    />

    <template v-if="tab === 'FIELD'">
      <header v-if="phase === 'PREP'" class="arena-health">
        <b><StatIcon code="HP" :size="16" /> {{ $t('games.homestead.arena.health', { hp: currentHp, max: campaign.maxHp }) }}</b>
        <progress :value="currentHp" :max="campaign.maxHp" :aria-label="$t('games.homestead.arena.hp')" />
        <small v-if="wait">{{ $t('games.homestead.arena.revive', { s: wait }) }}</small>
      </header>

      <div v-if="phase === 'PREP'" class="arena-supply">
        <button type="button" class="hs-mini" @click="$emit('wild', 0)">{{ $t('games.homestead.tabWild') }} ↗</button>
        <button type="button" class="hs-mini" @click="$emit('trail')">{{ $t('games.homestead.trailLink.prepare') }} ↗</button>
        <span v-if="trailSupply">
          {{ pickName(trailSupply, locale) }} · {{ $t('games.homestead.trailLink.left', { n: trailSupply.charges }) }} ·
          {{ $t('games.homestead.trailLink.' + (trailSupply.bossOnly ? 'boss' : 'all')) }}
          <strong v-if="trailSupply.resonance"> · {{ $t('games.homestead.trailLink.resonance') }}</strong>
        </span>
      </div>

      <aside v-if="phase === 'PREP' && firstDuel" class="arena-start">
        <div>
          <ReferenceIcon :monster="firstDuel.code" />
          <span>{{ explain('first', { name: monsterName(firstDuel.code), power: firstDuel.power }) }}</span>
        </div>
        <button type="button" class="hs-mini is-main" @click="tryFirst">
          {{ explain('tryOnce', { name: monsterName(firstDuel.code) }) }}
        </button>
      </aside>
      <article v-if="phase === 'PREP'" class="arena-prep">
        <nav class="hs-place-list arena-maps" :aria-label="$t('games.homestead.arena.chooseMap')">
          <button
            v-for="map in dungeons"
            :key="map.code"
            type="button"
            class="hs-place-item"
            :class="{ 'is-on': selected === map.code }"
            :aria-pressed="selected === map.code"
            @click="selectMap(map.code)"
          >
            <span class="hs-place-art" aria-hidden="true"><PlaceArt :code="map.code" :size="32" /></span>
            <span class="hs-place-copy">
              <strong>{{ map.rank || dungeons.indexOf(map) + 1 }}. {{ map.label }}</strong>
              <small class="map-power">{{ powerRange(map) }}</small>
            </span>
          </button>
          <button
            v-if="deepDungeons.length"
            type="button"
            class="hs-place-item"
            :class="{ 'is-on': selected === 'DEEP' }"
            :aria-pressed="selected === 'DEEP'"
            @click="selectMap('DEEP')"
          >
            <span class="hs-place-art" aria-hidden="true"><BestiaryPortrait code="MAP_DEEP" /></span>
            <span class="hs-place-copy">
              <strong>{{ $t('games.homestead.arena.modes.deep') }}</strong>
            </span>
          </button>
        </nav>
        <div class="hs-place-body arena-map-body">
          <div v-if="!textMode" class="trail-view" :style="battleTerrain(region.code)">
            <strong>{{ region.label || labelOf(region.code) }}</strong>
          </div>
          <ItemTiles
            class="arena-targets"
            :rows="tiles"
            :selected="prepOpen ? chosen : ''"
            :label="$t('games.homestead.arena.opponent')"
            @select="openTarget"
          >
            <template #default="{ row }">
              <PlaceArt
                v-if="selected === 'DEEP' || row.accent"
                :code="selected === 'DEEP' ? row.code : region.code"
                class="arena-place-art"
              />
              <BestiaryPortrait v-else :code="row.code" />
              <span class="arena-card-name">{{ row.name }}</span>
              <small v-if="row.power != null" class="arena-rating"
                ><StatIcon code="powerBp" :size="14" /> {{ explain('power', { n: row.power }) }}</small
              >
            </template>
          </ItemTiles>
          <p v-if="selected !== 'DEEP' && region.rank >= 4" class="arena-path">{{ art('extra') }} {{ art('reinforce') }}</p>
          <div v-if="selected !== 'DEEP' && region.boss" class="arena-path">
            <div v-if="region.boss === patternMap?.boss">{{ explain('plans') }}</div>
            <div v-else-if="region.tier >= 4">{{ explain('progress') }}</div>
            <template v-else-if="patternMap">
              <span>{{ explain('next', { map: patternMap.label }) }}</span>
              <button v-if="victories > 0" type="button" class="hs-mini" @click="selectMap(patternMap.code)">
                {{ explain('check', { map: patternMap.label }) }} ↗
              </button>
            </template>
          </div>
        </div>
        <ActionDialog sheet v-model="prepOpen" :title="mode === 'ONE' ? monsterName(chosen) : region.label">
          <nav class="action-tabs arena-views" :aria-label="$t('games.homestead.arena.prep')">
            <button
              v-for="view in prepViews"
              :key="view"
              type="button"
              :aria-pressed="prepTab === view"
              :class="{ 'is-on': prepTab === view }"
              @click="prepTab = view"
            >
              {{ $t(view) }}
            </button>
          </nav>

          <div class="prep-lineup" role="group" :aria-label="explain('lineup')">
            <button
              v-for="foe in opponents"
              :key="foe.code"
              type="button"
              :class="{ 'is-boss': foe.boss }"
              :aria-pressed="prepTab !== prepViews[0] && (mode === 'ONE' || inspectedMonster === foe.code)"
              @click="scout(foe.code)"
            >
              <BestiaryPortrait :code="foe.code" />
              <span>
                {{ monsterName(foe.code) }}
                <small v-if="foe.boss">{{ explain('bossWave') }}</small>
              </span>
            </button>
          </div>
          <p v-if="loadoutIndex && presetFailed" class="arena-note is-invalid">
            {{ $t('games.homestead.compareGear.failed') }}
            <button type="button" class="hs-mini" @click="retryPreset++">{{ $t('common.retry') }}</button>
          </p>
          <p v-else-if="loadoutIndex && !preset" role="status" class="arena-note">{{ $t('common.loading') }}</p>
          <div v-else class="arena-vitals" :class="{ 'is-low': lowHp }">
            <b><StatIcon code="HP" :size="16" /> {{ $t('games.homestead.arena.health', { hp: facingHp, max: facingMax }) }}</b>
            <span v-if="preset">{{
              $t('games.homestead.arena.swapForBattle', { n: preset.changes?.length || 0, style: styleName(facingStyle) })
            }}</span>
            <small v-if="wait">{{ $t('games.homestead.arena.revive', { s: wait }) }}</small>
            <small v-else-if="lowHp" role="status">{{ $t('games.homestead.arena.lowHp') }}</small>
            <small v-if="preset?.unavailable?.length">{{
              $t('games.homestead.arena.unavailable', { n: preset.unavailable.length })
            }}</small>
          </div>
          <EnemyProfile v-if="mode === 'ONE' || prepTab !== prepViews[0]" :battle="action?.battle" />
          <template v-if="prepTab === prepViews[0]">
            <MonsterDrops
              v-if="mode === 'ONE'"
              compact
              :rows="dropRows"
              :item-name="itemName"
              :pattern-name="patternName"
              :inventory="inventory"
              :learned="campaign.learnedBooks"
              :mastered="campaign.masteredBooks"
              @inspect="inspectDrop"
            />
            <div v-else class="arena-cost">
              <span>{{ $t('games.homestead.workCard.cost') }}</span>
              <strong>{{ explain('ticket', { fee: fee.toLocaleString() }) }}</strong>
              <span v-if="budget && Number(runTimes) > 1">{{ explain('total', { n: budget.total.toLocaleString() }) }}</span>
              <span v-if="budget?.short && coins >= fee" class="is-short">{{ explain('affordable', { n: budget.affordable }) }}</span>
            </div>
            <div class="action-fields arena-fields prep-options">
              <label>
                <span>{{ $t('games.homestead.preparation.difficulty') }}</span>
                <select v-model="difficulty">
                  <option v-for="key in ['NORMAL', 'HARD', 'NIGHTMARE']" :key="key" :value="key">
                    {{ $t('games.homestead.preparation.' + key) }}
                  </option>
                </select>
              </label>
              <div class="prep-times">
                <label for="arena-run-count">{{ $t('games.homestead.queue.times') }}</label>
                <div>
                  <input
                    id="arena-run-count"
                    :value="runTimes"
                    type="text"
                    inputmode="numeric"
                    autocomplete="off"
                    maxlength="4"
                    :placeholder="explain('times')"
                    @input="runTimes = digitsOnly($event.target.value)"
                  />
                  <button
                    type="button"
                    :aria-label="explain('once')"
                    :title="explain('once')"
                    :aria-pressed="runTimes === '1'"
                    @click="runTimes = '1'"
                  >
                    1
                  </button>
                  <button
                    type="button"
                    :aria-label="explain('repeat')"
                    :title="explain('repeat')"
                    :aria-pressed="runTimes === ''"
                    @click="runTimes = ''"
                  >
                    ∞
                  </button>
                </div>
              </div>
              <LoadoutSelect v-model="loadoutIndex" :loadouts="loadouts" />
            </div>
            <p v-if="runTimes !== '' && !queueReady" class="arena-note is-invalid">
              {{ explain('invalid', { n: queueMaxTimes }) }}
            </p>
            <div class="prep-kit">
              <span class="prep-stock" :aria-label="explain('kit')">
                <span v-if="loadoutIndex">{{ explain('presets') }}</span>
                <template v-else-if="stock.HEAL || stock.RESTORE_MP">
                  <span v-if="stock.HEAL">{{ explain('healCount', { n: stock.HEAL.toLocaleString() }) }}</span>
                  <span v-if="stock.RESTORE_MP">{{ explain('manaCount', { n: stock.RESTORE_MP.toLocaleString() }) }}</span>
                </template>
                <span v-else>{{ explain('noMeal') }}</span>
              </span>
              <div>
                <button
                  v-if="!loadoutIndex && foodBag && !foodBag.cap && !foodBag.owned && foodBag.workshop"
                  type="button"
                  class="hs-mini"
                  @click="visitSource({ code: foodBag.workshop, output: foodBag.code })"
                >
                  {{ explain('makeBox') }} ↗
                </button>
                <button type="button" class="hs-mini" @click="go('GEAR')">{{ $t('games.homestead.tabGear') }} ↗</button>
                <button type="button" class="hs-mini prep-skills" @click="go('SKILLS')">
                  <template v-if="!loadoutIndex && equipped.length">
                    <span v-for="skill in equipped" :key="skill.code" :title="skill.name">
                      <CombatSkillIcon :code="skill.code" />
                      <span class="prep-skill-label">{{ skill.name }}</span>
                    </span>
                  </template>
                  {{ $t('games.homestead.battle.tabs.skill') }} ↗
                </button>
              </div>
            </div>
            <p v-if="trailSupply" class="arena-note">
              {{ pickName(trailSupply, locale) }} ·
              {{
                !trailSupply.charges
                  ? $t('games.homestead.trailLink.depleted')
                  : trailSupply.bossOnly && mode === 'ONE'
                    ? $t('games.homestead.trailLink.skip')
                    : $t('games.homestead.trailLink.' + (trailSupply.bossOnly ? 'boss' : 'all'))
              }}
            </p>
            <div v-if="action?.battle?.weak?.length" class="matchup">
              <strong>{{ art('scout', { name: monsterName(mode === 'ONE' ? chosen : inspectedMonster) }) }}</strong>
              <div>
                <b>{{ art('counter') }}</b> {{ styleList(action.battle.weak) }}
              </div>
              <div>
                <b>{{ art('avoid') }}</b> {{ styleList(action.battle.tough) }}
              </div>
              <p v-if="facingStyle" :class="{ 'is-invalid': affinity === 'risk' }">{{ styleName(facingStyle) }} · {{ art(affinity) }}</p>
              <small v-if="trait">{{ art(trait) }}</small>
              <small v-if="depthWarning">{{ art('depth') }}</small>
            </div>
            <div v-if="mode === 'REGION' && strongest" class="prep-kit">
              <span>{{ explain('strongest', { power: strongest.power }) }}</span>
              <button type="button" class="hs-mini" @click="tryDuel(strongest)">
                {{ explain('tryOnce', { name: monsterName(strongest.code) }) }}
              </button>
            </div>
            <p v-if="serviceJob" class="arena-note">{{ $t('games.homestead.arena.serviceBusy') }}</p>
            <p v-else-if="mode !== 'ONE' && coins < fee" class="arena-note is-invalid">
              {{ explain('feeShort', { n: fee - coins }) }}
              <button type="button" class="hs-mini" @click="go('TRADE')">{{ $t('games.homestead.services.bargain') }} ↗</button>
            </p>
            <p v-else-if="queueFull && Number(runTimes) !== 1" class="arena-note is-invalid">{{ $t('games.homestead.queue.full') }}</p>
            <p v-else-if="currentAction && Number(runTimes) !== 1" class="arena-note">{{ $t('games.homestead.arsenal.resumeWork') }}</p>
            <p v-else-if="currentAction" class="arena-note">{{ $t('games.homestead.arena.idleStop') }}</p>
          </template>
          <template v-else>
            <template v-if="prepTab === prepViews[1] && action?.battle">
              <p v-if="trait" class="arena-note">{{ art(trait) }}</p>
              <p v-if="depthWarning" class="arena-note">{{ art('depth') }}</p>
              <p class="arena-note">
                {{ art('field') }} <span v-if="hpScale !== 1">{{ art('scaled', { n: hpScale }) }}</span>
              </p>
              <dl class="arena-foe-stats">
                <div>
                  <dt><StatIcon code="powerBp" :size="16" /> {{ $t('games.homestead.arena.foe.power') }}</dt>
                  <dd>{{ action.battle.power }}</dd>
                </div>
                <div v-if="action.battle.maxHp">
                  <dt>{{ $t('games.homestead.battle.hp') }}</dt>
                  <dd>{{ action.battle.maxHp }}</dd>
                </div>
                <div v-if="action.battle.intervalMs">
                  <dt>{{ $t('games.homestead.arsenal.interval') }}</dt>
                  <dd>{{ action.battle.intervalMs / 1000 }}s</dd>
                </div>
                <div>
                  <dt>{{ $t('games.homestead.arena.foe.kind') }}</dt>
                  <dd>{{ $t('games.homestead.battleKind.' + (action.battle.kind || 'NORMAL')) }}</dd>
                </div>
                <div>
                  <dt>{{ $t('games.homestead.arena.foe.move') }}</dt>
                  <dd>{{ styleName(action.battle.move) }}</dd>
                </div>
                <div>
                  <dt><StatIcon code="evadeBp" :size="16" /> {{ $t('games.homestead.arena.foe.dodge') }}</dt>
                  <dd>{{ action.battle.dodge ? $t('games.homestead.professions.' + action.battle.dodge) : '—' }}</dd>
                </div>
                <div>
                  <dt>{{ $t('games.homestead.arena.foe.weak') }}</dt>
                  <dd>{{ styleList(action.battle.weak) }}</dd>
                </div>
                <div>
                  <dt>{{ $t('games.homestead.arena.foe.tough') }}</dt>
                  <dd>{{ styleList(action.battle.tough) }}</dd>
                </div>
              </dl>
              <table class="arena-foe-defenses">
                <thead>
                  <tr>
                    <th scope="col">{{ $t('games.homestead.defenseColumns.style') }}</th>
                    <th scope="col"><StatIcon code="ACCURACY" :size="16" /> {{ $t('games.homestead.defenseColumns.hit') }}</th>
                    <th scope="col"><StatIcon code="evadeBp" :size="16" /> {{ $t('games.homestead.defenseColumns.evade') }}</th>
                    <th scope="col"><StatIcon code="DEF" :size="16" /> {{ $t('games.homestead.defenseColumns.resist') }}</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="row in defenses" :key="row.type" :class="{ 'is-on': row.equipped }">
                    <th scope="row">{{ styleName(row.type) }}</th>
                    <td>{{ row.hitBp / 100 }}%</td>
                    <td>{{ row.dodgeBp / 100 }}%</td>
                    <td>{{ row.resistBp / 100 }}%</td>
                  </tr>
                </tbody>
              </table>
            </template>
            <template v-else-if="prepTab === prepViews[2]">
              <p v-if="multipliers" class="arena-note">{{ $t('games.homestead.preparation.multipliers', multipliers) }}</p>
              <p
                v-if="
                  mode !== 'ONE' &&
                  inspectedMonster === region.boss &&
                  region.tier >= 4 &&
                  !learnedPatterns.includes('BP_BLADE_FOLD') &&
                  !dropRows.some((row) => row.kind === 'foldPlan')
                "
                class="arena-note"
              >
                {{ explain('progress') }}
              </p>

              <p v-if="combatRare" class="arena-note">{{ $t('games.homestead.arena.leadDrops', { bonus: combatRare / 100 }) }}</p>
              <p v-else-if="mode !== 'ONE'" class="arena-note">{{ $t('games.homestead.arena.lead') }}</p>
              <MonsterDrops
                :rows="dropRows"
                :item-name="itemName"
                :pattern-name="patternName"
                :inventory="inventory"
                :learned="campaign.learnedBooks"
                :mastered="campaign.masteredBooks"
                @inspect="inspectDrop"
              />
            </template>
          </template>
          <template #footer>
            <div class="arena-prep-actions">
              <button type="button" class="hs-mini" :disabled="queueBlocked" @click="queueBattle">
                {{
                  queueFull
                    ? $t('games.homestead.queue.full')
                    : queuePosition
                      ? explain('queueSlot', { n: queuePosition })
                      : $t('games.homestead.queue.addBattle')
                }}
              </button>
              <button type="button" class="hs-card-go" :disabled="blocked" @click="begin">
                {{
                  mode === 'ONE'
                    ? $t('games.homestead.arena.startOne', { name: monsterName(chosen) })
                    : $t(mode === 'DEEP' ? 'games.homestead.arena.startDeep' : 'games.homestead.arena.startRun')
                }}
              </button>
            </div>
          </template>
        </ActionDialog>
      </article>

      <!-- 开打:加载几秒 → 逐轮战斗 → 每轮间隔 1 秒 → 自动下一轮 / 随时终止 -->
      <article
        v-else
        :class="{ settled: phase === 'END' && session.rounds > 0 && !textMode }"
        class="hs-inspector arena-session"
        aria-live="polite"
      >
        <header class="arena-session-head">
          <b>{{ $t(runTimes ? 'games.homestead.arena.roundOf' : 'games.homestead.arena.roundN', { n: roundNumber, max: runTimes }) }}</b>
          <em v-if="session.rounds">{{ priorRounds ? $t('games.homestead.arsenal.recent') + ' · ' : '' }}{{ tally }}</em>
        </header>
        <!-- 战场常驻:加载与间隔期间保留上一场画面,血量条不闪退,底部按钮不上下跳 -->
        <div v-if="phase !== 'END' || (lastBattle && session.rounds && endReason !== 'STOP')" class="arena-stage-slot">
          <BattleStage
            v-if="lastBattle && (phase !== 'LOADING' || session.rounds > 0)"
            :text-mode="textMode"
            :battle="lastBattle"
            :elapsed="followed ? Math.max(0, arenaClock - lastBattle.at) : 0"
            :table="battleTable"
            :name-of="monsterName"
            :locale="locale"
            @vitals="$emit('vitals', $event)"
            @inspect-monster="inspectOpponent"
            @done="onStageDone"
          />
        </div>
        <section class="battle-slip">
          <header v-if="phase === 'END' && session.rounds && !textMode" class="slip-title">
            <small>{{ labelOf(lastBattle?.region || selected) }} · {{ $t('games.homestead.arena.details') }}</small>
            <strong>{{ endText }}</strong>
            <div>
              <span>{{ $t('games.homestead.arena.detail.wins') }} {{ session.wins }} / {{ session.rounds }}</span
              ><span>{{ $t('games.homestead.arena.detail.xp') }} +{{ session.xp }}</span
              ><span>{{ $t('games.homestead.arena.detail.coins') }} +{{ session.coins }}</span>
            </div>
          </header>
          <div v-else class="arena-session-status" role="status">
            <template v-if="phase === 'LOADING'">
              <span>{{ $t('games.homestead.arena.loading') }}</span>
            </template>
            <span v-else-if="phase === 'GAP' && followed && !followed.nextAt && mode !== 'ONE' && coins < fee">{{
              $t('games.homestead.arena.endCoins')
            }}</span>
            <span v-else-if="phase === 'GAP'">{{ $t('games.homestead.arena.nextIn', { s: gapLeft }) }}</span>
            <span v-else-if="phase === 'REST'">{{ $t('games.homestead.arena.resting', { s: restLeft }) }}</span>
            <span v-else-if="phase === 'END'">{{ endText }}</span>
          </div>
          <div v-if="phase === 'END' && lootRows.length" class="arena-loot">
            <span>{{ $t('games.homestead.arena.detail.gained') }}</span>
            <button
              v-for="row in lootRows.slice(0, 4)"
              :key="row.item"
              type="button"
              class="hs-mini"
              :data-hs-item="row.item"
              @click="inspectDrop(row.item)"
            >
              <ReferenceIcon :code="row.item" /> {{ row.name }} ×{{ row.qty }} ↗
            </button>
            <button v-if="lootRows.length > 4" type="button" class="hs-mini" @click="detailOpen = true">
              {{ $t('games.homestead.arena.moreLoot', { n: lootRows.length - 4 }) }}
            </button>
          </div>
          <div v-else-if="(phase === 'GAP' || phase === 'REST') && roundLoot.length" class="arena-loot">
            <span>{{ $t('games.homestead.arena.loot') }}</span
            ><button
              type="button"
              class="hs-mini"
              @click="inspectDrop(item)"
              v-for="[item, n] in roundLoot"
              :key="item"
              :data-hs-item="item"
            >
              <ReferenceIcon :code="item" /> {{ itemName(item) }} ×{{ n }}
            </button>
          </div>
          <div v-if="phase === 'END' && session.rounds > 0 && (bookLoot || !roundWon || session.blueprints.length)" class="arena-ready">
            <template v-if="bookLoot">
              <span :data-hs-item="bookLoot.item"
                ><ReferenceIcon :code="bookLoot.item" /> {{ explain('readyBook', { name: bookLoot.name }) }}</span
              >
              <button type="button" class="hs-mini is-main" @click="go('SKILLS')">{{ $t('games.homestead.battle.tabs.skill') }} ↗</button>
            </template>
            <template v-else-if="!roundWon">
              <span>{{ explain('loss') }}</span>
              <button type="button" class="hs-mini" @click="go('GEAR')">{{ $t('games.homestead.tabGear') }} ↗</button>
            </template>
            <button
              v-for="code in session.blueprints"
              :key="code"
              type="button"
              class="hs-mini is-main"
              :data-hs-item="code.slice(3)"
              @click="$emit('blueprint', code)"
            >
              <ReferenceIcon :code="code.slice(3)" /> {{ explain('blueprint') }} · {{ patternName(code) }} ↗
            </button>
          </div>
          <div v-if="phase === 'END'" class="arena-results">
            <button type="button" class="hs-mini" @click="changeTarget">{{ explain('choose') }}</button>
            <button type="button" class="hs-mini" @click="detailOpen = true">{{ $t('games.homestead.arena.details') }}</button>
            <button type="button" class="hs-card-go" @click="restart">{{ $t('games.homestead.arena.again') }}</button>
          </div>
        </section>
        <p v-if="appliedLoadout">{{ $t('games.homestead.preparation.changed', { n: appliedLoadout }) }}</p>
        <div class="arena-session-foot">
          <button v-if="phase !== 'END'" type="button" class="hs-mini arena-stop" :disabled="requesting" @click="stop()">
            {{ $t('games.homestead.arena.stop') }}
          </button>
          <button
            v-if="phase === 'GAP' && Object.keys(roundGains || {}).length"
            type="button"
            class="hs-mini arena-gains"
            @click="showGains(roundGains)"
          >
            {{ $t('games.homestead.professions.gains') }}
          </button>
        </div>
      </article>
    </template>

    <template v-else-if="tab === 'STAGE'">
      <BattleStage
        v-if="lastBattle"
        :text-mode="textMode"
        :battle="lastBattle"
        :table="battleTable"
        :name-of="monsterName"
        :locale="locale"
        @inspect-monster="inspectOpponent"
        @done="ackBattle"
      />
      <p v-else class="hs-inspector">{{ $t('games.homestead.battle.empty') }}</p>
      <button
        v-if="Object.keys(lastBattle?.professionXp || {}).length"
        type="button"
        class="hs-mini arena-gains"
        @click="showGains(lastBattle.professionXp)"
      >
        {{ $t('games.homestead.professions.gains') }}
      </button>
    </template>

    <BattleReport
      v-else-if="tab === 'LOG'"
      :text-mode="textMode"
      :reports="campaign.reports || []"
      @trail="$emit('trail', $event)"
      :item-name="itemName"
      :monster-name="monsterName"
      :style-name="styleName"
      :region-name="labelOf"
      :gear-name="(code) => pickName(gearMap[code], locale)"
      @blueprint="$emit('blueprint', $event)"
      @inspect="$emit('inspect', $event)"
    />

    <ActionDialog v-model="gainsOpen" :title="$t('games.homestead.professions.gains')">
      <dl class="arena-gain-values">
        <div v-for="(xp, code) in displayedGains" :key="code">
          <dt><PlaceArt :code="code" :size="18" /> {{ $t('games.homestead.professions.' + code) }}</dt>
          <dd>+{{ xp }}</dd>
        </div>
      </dl>
    </ActionDialog>
    <!-- 整场战果:轮次、经验、铜板、拿到与吃掉的东西,一次看全,不再用下拉框 -->
    <ActionDialog
      :model-value="!!viewedMonster"
      :title="(viewedMonster && monsterName(viewedMonster.code)) || ''"
      @update:model-value="!$event && (viewedMonster = null)"
    >
      <template v-if="viewedMonster">
        <div class="opponent-heading">
          <BestiaryPortrait :code="viewedMonster.code" />
          <span>{{ $t(viewedMonster.companion ? 'games.homestead.arena.companion' : 'games.homestead.preparation.drops') }}</span>
        </div>
        <EnemyProfile :battle="actionMap?.[viewedMonster.code]?.battle || wildBattles?.[viewedMonster.code]" />
        <MonsterDrops
          :rows="viewedMonster.rows"
          :item-name="itemName"
          :pattern-name="patternName"
          :inventory="inventory"
          :learned="campaign.learnedBooks"
          :mastered="viewedMonster.code.startsWith('WILD_') ? undefined : campaign.masteredBooks"
          @inspect="inspectDrop"
        />
      </template>
    </ActionDialog>
    <ActionDialog v-model="detailOpen" :title="$t('games.homestead.arena.details')">
      <div v-if="!textMode" class="trail-view result-view" :style="battleTerrain(lastBattle?.region || region.code)">
        <strong>{{ labelOf(lastBattle?.region || region.code) }}</strong>
      </div>
      <dl class="arena-gain-values arena-detail-summary">
        <div>
          <dt>{{ $t('games.homestead.arena.detail.rounds') }}</dt>
          <dd>{{ session.rounds }}</dd>
        </div>
        <div>
          <dt>{{ $t('games.homestead.arena.detail.wins') }}</dt>
          <dd>{{ session.wins }}</dd>
        </div>
        <div>
          <dt>{{ $t('games.homestead.arena.detail.waves') }}</dt>
          <dd>{{ session.waves }}</dd>
        </div>
        <div>
          <dt>{{ $t('games.homestead.arena.detail.xp') }}</dt>
          <dd>+{{ session.xp }}</dd>
        </div>
        <div>
          <dt>{{ $t('games.homestead.arena.detail.coins') }}</dt>
          <dd>+{{ session.coins }}</dd>
        </div>
      </dl>
      <section class="arena-detail-block">
        <h3>{{ $t('games.homestead.arena.detail.gained') }}</h3>
        <ul v-if="lootRows.length" class="arena-detail-list">
          <li v-for="row in lootRows" :key="row.item">
            <button type="button" class="hs-mini" :data-hs-item="row.item" @click="inspectDrop(row.item)">
              <ReferenceIcon :code="row.item" /> {{ row.name }} ↗
            </button>
            <span>×{{ row.qty }}</span>
          </li>
        </ul>
        <p v-else>{{ $t('games.homestead.arena.detail.none') }}</p>
      </section>
      <section class="arena-detail-block">
        <h3>{{ $t('games.homestead.arena.detail.used') }}</h3>
        <ul v-if="consumedRows.length" class="arena-detail-list">
          <li v-for="row in consumedRows" :key="row.item">
            <span :data-hs-item="row.item"><ReferenceIcon :code="row.item" /> {{ row.name }}</span>
            <span>×{{ row.qty }}</span>
          </li>
        </ul>
        <p v-else>{{ $t('games.homestead.arena.detail.none') }}</p>
      </section>
      <section v-if="professionRows.length" class="arena-detail-block">
        <h3>{{ $t('games.homestead.arena.detail.profession') }}</h3>
        <ul class="arena-detail-list">
          <li v-for="row in professionRows" :key="row.code">
            <span><PlaceArt :code="row.code" :size="18" /> {{ $t('games.homestead.professions.' + row.code) }}</span>
            <span>+{{ row.xp }}</span>
          </li>
        </ul>
      </section>
    </ActionDialog>
  </section>
</template>
<script setup>
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { artMessages } from './artMessages'
import { ElMessage } from '@/utils/overlayFeedback'
import { homesteadApi } from '@/api'
import { battleBudget, battleSession, campaignRounds, projectedHp } from '@/utils/games/homesteadBattle'
import { battleDefenses, pickName } from '@/utils/games/homestead.js'
import { digitsOnly } from '@/utils/games/homesteadTimes'
import { battleTerrain } from './sceneAtlas'
import BattleStage from './BattleStage.vue'
import BattleEarnings from './BattleEarnings.vue'
import { battleOpponents, battleSupplies, feeOf, useBattleGuide } from './battleGuide'
import CombatSkillIcon from './CombatSkillIcon.vue'
import { wildLabel, wildMonster } from './wildNames'
import BestiaryPortrait from './BestiaryPortrait.vue'
import PlaceArt from './PlaceArt.vue'
import StatIcon from './StatIcon.vue'
import BattleReport from './BattleReport.vue'
import ItemTiles from './ItemTiles.vue'
import LoadoutSelect from './LoadoutSelect.vue'
import ProfessionSheet from './ProfessionSheet.vue'
import ActionDialog from './ActionDialog.vue'
import MonsterDrops from './MonsterDrops.vue'
import EnemyProfile from './EnemyProfile.vue'
import ReferenceIcon from './ReferenceIcon.vue'
import { encounterDrops, wildDrops } from './monsterDrops'
const props = defineProps({
  findRates: Object,
  inventory: Object,
  learnedPatterns: { type: Array, default: () => [] },
  campaign: Object,
  trailSupply: Object,
  wildIndex: Array,
  wildBattles: Object,
  textMode: Boolean,
  loadouts: Array,
  professions: Object,
  focusProfession: String,
  victories: Number,
  carryBags: Array,
  combatOrder: { type: Array, default: () => [] },
  queuePosition: Number,
  pendingBattle: Object,
  stopAction: Function,
  dungeons: { type: Array, default: () => [] },
  difficulties: { type: Array, default: () => [] },
  deepDungeons: { type: Array, default: () => [] },
  /** 任务板「前往」跳过来时,先把这张地图选上 */
  focusMap: { type: String, default: '' },
  resumePrep: Object,
  /** 任务页「前往」:先选中目标怪物(或首领所在地区)并预填场次 */
  initialTarget: { type: String, default: '' },
  initialRuns: { type: Number, default: 0 },
  initialSeq: { type: Number, default: 0 },
  arenaClock: Number,
  runDungeon: Function,
  /** 战斗排队:轮到这一格时由服务端自动开打结算 */
  queueDungeon: Function,
  queueFull: Boolean,
  actionMap: Object,
  gearMap: Object,
  attackStyle: String,
  coins: Number,
  busy: Boolean,
  itemName: Function,
  serviceJob: Object,
  currentAction: Object,
  // 战斗回放与主动技能栏(useHomestead 派生)
  battle: Object,
  battleTable: Object,
  tab: { type: String, default: 'FIELD' },
  ackBattle: Function,
})
const emit = defineEmits(['inspect', 'update:tab', 'prepared', 'trail', 'wild', 'locate', 'go', 'blueprint', 'vitals'])
const explain = useBattleGuide(artMessages)
const art = (key, ...args) => explain('arts.' + key, ...args)
const { t, locale } = useI18n()
const earningsOpen = ref(false)
watch(
  () => props.tab,
  () => {
    earningsOpen.value = false
  },
)
const TABS = ['FIELD', 'STAGE', 'LOG']
const selected = ref(props.dungeons?.[0]?.code || '')
const chosen = ref('')
const prepOpen = ref(false)
const prepViews = ['games.homestead.battle.tabs.field', 'games.homestead.preparation.scouting', 'games.homestead.preparation.drops']
const prepTab = ref(prepViews[0])
const difficulty = ref('NORMAL')
const queueMaxTimes = 999
// 第一次尝试只打一场，仍可自行清空次数。读取初值，结算时胜场变化不能让已选的一场变成无限。
const runTimes = ref(props.victories === 0 || props.campaign?.bossKills === 0 ? '1' : '')
const loadoutIndex = ref(null)
const preset = ref(null)
const presetFailed = ref(false)
const retryPreset = ref(0)
watch([prepOpen, loadoutIndex, retryPreset], async ([open, index], previous, cleanup) => {
  let valid = true
  cleanup(() => {
    valid = false
  })
  preset.value = null
  presetFailed.value = false
  if (!open || !index) return
  try {
    const forecast = await homesteadApi.previewLoadout(index, true)
    if (!valid) return
    if (forecast?.index === index && forecast.keepMissing) preset.value = forecast
    else presetFailed.value = true
  } catch {
    if (valid) presetFailed.value = true
  }
})
const facing = computed(() => (loadoutIndex.value ? preset.value : props.campaign))
const facingStyle = computed(() => (loadoutIndex.value ? preset.value?.attackType : props.attackStyle))
const currentHp = computed(() => projectedHp(props.campaign, props.arenaClock))
const facingMax = computed(() => facing.value?.maxHp || props.campaign?.maxHp)
const facingHp = computed(() => projectedHp(props.campaign, props.arenaClock, facingMax.value))
const lowHp = computed(() => !wait.value && facingHp.value * 10 < facingMax.value * 3)
const combatRare = computed(() => Number(facing.value?.rareBonusBp) || 0)
const region = computed(() =>
  selected.value === 'DEEP'
    ? props.deepDungeons.find((r) => r.code === chosen.value) || props.deepDungeons[0]
    : props.dungeons.find((r) => r.code === selected.value) || props.dungeons[0],
)
const mode = computed(() => (selected.value === 'DEEP' ? 'DEEP' : chosen.value === 'REGION' ? 'REGION' : 'ONE'))
const patternMap = computed(() => props.dungeons.find((map) => map.boss === 'HUNT_BOSS_4'))
const firstDuel = computed(() => {
  if (props.victories !== 0) return null
  const map = props.dungeons[0]
  return (
    map?.monsters
      ?.map((code) => ({ code, map: map.code, power: props.actionMap?.[code]?.battle?.power }))
      .filter((row) => Number.isFinite(row.power))
      .sort((a, b) => a.power - b.power)[0] || null
  )
})
const strongest = computed(
  () =>
    region.value?.monsters
      ?.map((code) => ({ code, map: region.value.code, power: props.actionMap?.[code]?.battle?.power }))
      .filter((row) => Number.isFinite(row.power))
      .sort((a, b) => b.power - a.power)[0],
)
function tryFirst() {
  tryDuel(firstDuel.value)
}
function tryDuel(row) {
  if (!row) return
  selectMap(row.map)
  runTimes.value = '1'
  difficulty.value = 'NORMAL'
  openTarget(row)
}
function prepOrigin() {
  if (!prepOpen.value) return null
  return {
    pane: 'DUNGEON',
    name: mode.value === 'ONE' ? monsterName(chosen.value) : region.value.label,
    inputs: [],
    runs: 1,
    focus: {
      map: selected.value,
      choice: chosen.value,
      difficulty: difficulty.value,
      times: runTimes.value,
      loadout: loadoutIndex.value,
      view: prepTab.value,
      opponent: inspectedMonster.value,
    },
  }
}
function visitSource(target) {
  const origin = prepOrigin()
  prepOpen.value = false
  emit('locate', target, origin)
}
function go(pane) {
  if (prepOpen.value) return visitSource({ type: 'pane', code: pane })
  emit('go', pane)
}
const foodBag = computed(() => props.carryBags?.find((row) => row.bag === 'FOOD'))
const stock = computed(() => battleSupplies(props.carryBags))
const equipped = computed(() =>
  (props.combatOrder || []).filter(Boolean).map((code) => ({
    code,
    name: pickName(props.battleTable?.get(code), locale.value) || code,
  })),
)
const opponents = computed(() => battleOpponents(mode.value, chosen.value, region.value))
function scout(code) {
  inspectedMonster.value = code
  prepTab.value = prepViews[2]
}
const tiles = computed(() =>
  selected.value === 'DEEP'
    ? props.deepDungeons.map((map) => ({ code: map.code, name: map.label }))
    : (region.value?.monsters || [])
        .filter(Boolean)
        .map((code) => ({ code, name: monsterName(code), power: props.actionMap[code]?.battle?.power }))
        .concat([{ code: 'REGION', name: region.value?.label, accent: true }]),
)
function selectMap(code) {
  prepOpen.value = false
  selected.value = code
  chosen.value = ''
}
function openTarget(row) {
  chosen.value = row.code
  // 整轮/副本默认先看压阵首领的情报,弹窗里再切回小怪
  const boss = region.value?.boss
  inspectedMonster.value = mode.value !== 'ONE' && boss ? boss : routeMonsters.value[0] || ''
  prepTab.value = prepViews[0]
  prepOpen.value = targetValid.value
}
function inspectDrop(item) {
  viewedMonster.value = null
  detailOpen.value = false
  emit('inspect', item, prepOrigin())
}
watch(
  () => [...props.dungeons.map((map) => map.code), ...(props.deepDungeons.length ? ['DEEP'] : [])],
  (codes) => {
    if (!codes.includes(selected.value)) selectMap(codes[0] || '')
  },
  { immediate: true },
)
/** 战报里的地图码可能是原图也可能是副本,两组都查 */
const labelOf = (code) =>
  wildLabel(props.wildIndex, code, locale.value) ||
  ([...(props.dungeons || []), ...(props.deepDungeons || [])].find((r) => r.code === code) || {}).label ||
  code
watch(
  () => props.focusMap && [...(props.dungeons || []), ...(props.deepDungeons || [])].find((map) => map.code === props.focusMap)?.code,
  (code) => {
    if (code) selectMap(code)
  },
  { immediate: true },
)
/** 本轮出现的对手:地区小怪 + 第十波压阵首领(首领不能单挑,但情报要能看) */
const routeMonsters = computed(() => [...(region.value?.monsters || []), region.value?.boss].filter(Boolean))
const inspectedMonster = ref('')
watch(
  routeMonsters,
  (codes) => {
    if (!codes.includes(inspectedMonster.value)) inspectedMonster.value = codes[0] || ''
  },
  { immediate: true },
)
const action = computed(() => props.actionMap[mode.value === 'ONE' ? chosen.value : inspectedMonster.value])
const monsterName = (code) => wildMonster(props.wildIndex, code, locale.value) || pickName(props.actionMap[code]?.battle, locale.value)
const styleName = (type) => t('games.homestead.attackTypes.' + type)
/** 弱点/抗性的多个攻击方式拼成一行 */
const styleList = (types) => (types || []).map(styleName).join(' · ')
const trait = computed(() => (action.value?.battle?.trait && action.value.battle.trait !== 'NORMAL' ? action.value.battle.trait : ''))
const hpScale = computed(() => (action.value?.battle?.[mode.value === 'DEEP' ? 'deepVitalityBp' : 'vitalityBp'] || 10000) / 10000)
const depthWarning = computed(() => mode.value === 'DEEP' && action.value?.battle?.deepPierce)
const affinity = computed(() =>
  action.value?.battle?.weak?.includes(facingStyle.value)
    ? 'advantage'
    : action.value?.battle?.tough?.includes(facingStyle.value)
      ? 'risk'
      : 'neutral',
)
const defenses = computed(() => (facing.value ? battleDefenses(action.value?.battle, facingStyle.value, facing.value.stats) : []))
const targetValid = computed(() => {
  if (!region.value) return false
  if (mode.value === 'DEEP') return chosen.value === region.value.code
  return selected.value === region.value.code && (mode.value === 'REGION' || (routeMonsters.value.includes(chosen.value) && !!action.value))
})
// 任务「前往」:定位到目标怪物所在地区(首领任务选整轮),并预填执行场次
watch(
  () => [props.initialTarget, props.initialSeq, props.dungeons.length],
  () => {
    const code = props.initialTarget
    if (!code) return
    const matches = (one) => (one.monsters || []).includes(code) || one.boss === code
    const map = props.dungeons.find((one) => one.code === props.focusMap && matches(one)) || props.dungeons.find(matches)
    if (!map) return
    selectMap(map.code)
    if (map.boss === code) {
      chosen.value = 'REGION'
      inspectedMonster.value = map.boss || routeMonsters.value[0] || ''
    } else {
      chosen.value = code
      inspectedMonster.value = code
    }
    prepTab.value = prepViews[0]
    if (props.initialRuns > 0) runTimes.value = String(Math.min(queueMaxTimes, Math.max(1, Math.floor(props.initialRuns))))
    prepOpen.value = targetValid.value
    emit('prepared')
  },
  { immediate: true },
)
watch([targetValid, () => props.tab], ([valid, tab]) => {
  if (!valid || tab !== 'FIELD') prepOpen.value = false
})
watch(
  () => props.resumePrep,
  (draft) => {
    if (!draft || ![...props.dungeons.map((one) => one.code), 'DEEP'].includes(draft.map)) return
    selectMap(draft.map)
    difficulty.value = draft.difficulty
    runTimes.value = draft.times
    loadoutIndex.value = props.loadouts?.some((row) => row.index === draft.loadout) ? draft.loadout : null
    openTarget({ code: draft.choice })
    if (prepViews.includes(draft.view)) prepTab.value = draft.view
    if (routeMonsters.value.includes(draft.opponent)) inspectedMonster.value = draft.opponent
  },
  { immediate: true },
)
const selectedGrade = computed(() => props.difficulties.find((one) => one.code === difficulty.value))
const dropRows = computed(() =>
  encounterDrops({
    action: action.value,
    code: mode.value === 'ONE' ? chosen.value : inspectedMonster.value,
    map: region.value,
    grade: selectedGrade.value,
    rates: props.findRates,
    rareBp: combatRare.value,
    campaign: props.campaign,
    learned: props.learnedPatterns,
  }),
)
const viewedMonster = ref(null)
function inspectOpponent(code, companion = false) {
  const log = lastBattle.value
  const map = [...props.dungeons, ...props.deepDungeons].find((row) => row.code === log?.region)
  const grade = props.difficulties.find((row) => row.code === (log?.difficulty || 'NORMAL'))
  const rows = code?.startsWith('WILD_')
    ? wildDrops(props.wildIndex, code, log?.region)
    : encounterDrops({
        action: props.actionMap[code],
        code,
        map,
        grade,
        companion,
        rates: props.findRates,
        rareBp: props.campaign?.rareBonusBp || 0,
        campaign: props.campaign,
        learned: props.learnedPatterns,
      })
  if (rows.length) viewedMonster.value = { code, rows, companion }
}
function powerRange(map) {
  const values = [...map.monsters, map.boss].map((code) => props.actionMap[code]?.battle?.power).filter(Number.isFinite)
  if (!values.length) return ''
  return t('games.homestead.arena.rankPower', { min: Math.min(...values), max: Math.max(...values) })
}
const multipliers = computed(() => {
  const grade = selectedGrade.value
  if (!grade || !region.value) return null
  const factor = (key, base = 10000) => +(Math.floor((grade[key] * base) / 10000) / 10000).toFixed(2)
  return {
    hp: factor('hp_bp', region.value.toughBp),
    attack: factor('atk_bp', region.value.toughBp),
    xp: factor('xp_bp'),
    coins: factor('coin_bp'),
    loot: factor('loot_bp'),
    rare: factor('rare_bp'),
  }
})
const fee = computed(() => feeOf(region.value))
const remaining = (at) => Math.max(0, Math.ceil(((at || 0) - props.arenaClock) / 1000))
const wait = computed(() => remaining(props.campaign.reviveAt))
// 服务类工作还占着唯一工作位时不另开:铁匠/兑换做完再来
const blocked = computed(
  () =>
    props.busy ||
    !!props.serviceJob ||
    (props.queueFull && Number(runTimes.value) !== 1) ||
    !targetValid.value ||
    (mode.value !== 'ONE' && props.coins < fee.value) ||
    wait.value > 0 ||
    (runTimes.value !== '' &&
      (!Number.isInteger(Number(runTimes.value)) || Number(runTimes.value) < 1 || Number(runTimes.value) > queueMaxTimes)),
)

/** 战斗排队:次数空 = 不限(一直打),填 1–999 就打满这么多场;队满或铜板不够一场时不能排 */
const queueTimes = computed(() => Number(runTimes.value))
const budget = computed(() => battleBudget(mode.value === 'ONE' ? 0 : fee.value, runTimes.value, props.coins))
const queueReady = computed(
  () => runTimes.value === '' || (Number.isInteger(queueTimes.value) && queueTimes.value >= 1 && queueTimes.value <= queueMaxTimes),
)
const queueBlocked = computed(
  () => props.busy || !targetValid.value || !!props.queueFull || (mode.value !== 'ONE' && props.coins < fee.value) || !queueReady.value,
)
async function queueBattle() {
  if (queueBlocked.value) return
  prepOpen.value = false
  // 空次数按不限场次交给服务端(0 = 一直打),有次数就原样传
  const res = await props.queueDungeon?.(
    region.value.code,
    mode.value === 'ONE' ? chosen.value : null,
    difficulty.value,
    loadoutIndex.value,
    queueTimes.value > 0 ? queueTimes.value : 0,
  )
  if (!res) return
  const ran = Number(res.queueRan) || 0
  ElMessage.success(ran > 0 ? t('games.homestead.queue.queuedAndRan', { n: ran }) : t('games.homestead.queue.queued'))
}

// 页面只负责回放。离开、重进、暂停日志或开启减少动态效果均不改变开战时间。
const followed = ref(null)
let seenSequence = -1
const phase = ref('PREP')
const running = computed(() => phase.value !== 'PREP' && phase.value !== 'END')
const earnings = computed(() => {
  const entry = props.pendingBattle?.entryId
  const e = props.campaign?.earnings
  if (entry && entry !== e?.entryId) return null
  if (!entry && running.value && phase.value === 'LOADING') return null
  return e
})
const earningsTitle = computed(() => {
  const e = earnings.value
  if (!e) return art('profits')
  return [labelOf(e.region), e.target ? monsterName(e.target) : null].filter(Boolean).join(' · ')
})
const requesting = ref(false)
// 战场只留最近一份非空日志:播完 ack 清的是服务端那份,面板里的回放还能重看
const lastBattle = ref(null)
watch(
  () => props.battle,
  (value) => {
    if (value?.id && !running.value) lastBattle.value = value
  },
  { immediate: true },
)
const roundWon = ref(true)
const roundGains = ref(null)
const appliedLoadout = ref(null)
let disposed = false
const ledger = reactive(battleSession())
const session = computed(() => ledger.result)
// 存档只带最近二十份战报。离线多轮后保留队列总场次，分开标明可追溯的战利品范围。
const priorRounds = ref(0)
const roundTotal = computed(() => priorRounds.value + session.value.rounds)
const roundNumber = computed(
  () => followed.value?.done || (['LOADING', 'FIGHT'].includes(phase.value) ? roundTotal.value + 1 : Math.max(1, roundTotal.value)),
)
const roundLoot = ref([])
const gapLeft = computed(() => remaining(followed.value?.nextAt))
const restLeft = computed(() => remaining(Math.max(props.campaign.reviveAt || 0, followed.value?.nextAt || 0)))
const endReason = ref('')
const tally = computed(() =>
  t('games.homestead.arena.tally', {
    rounds: session.value.rounds,
    wins: session.value.wins,
    waves: session.value.waves,
    xp: session.value.xp,
    coins: session.value.coins,
  }),
)
const patternName = (code) => pickName(props.gearMap[code.replace(/^BP_/, '')], locale.value) || code
const lootRows = computed(() =>
  Object.entries(session.value.loot).map(([item, qty]) => ({ item, qty, name: props.itemName?.(item) || item })),
)
const bookLoot = computed(
  () => lootRows.value.find((row) => row.item === 'BOOK_COMMON_STRIKE') || lootRows.value.find((row) => row.item.startsWith('BOOK_')),
)
const consumedRows = computed(() =>
  Object.entries(session.value.consumed).map(([item, qty]) => ({ item, qty, name: props.itemName?.(item) || item })),
)
const professionRows = computed(() =>
  Object.entries(session.value.professionXp)
    .filter(([, xp]) => Number(xp) > 0)
    .map(([code, xp]) => ({ code, xp })),
)
const detailOpen = ref(false)
const gainsOpen = ref(false)
const displayedGains = ref({})
function showGains(gains) {
  displayedGains.value = gains
  gainsOpen.value = true
}
const endText = computed(() => {
  if (!roundWon.value && wait.value && session.value.rounds) return t('games.homestead.arena.endDefeat', { s: wait.value })
  if (endReason.value === 'DEFEAT') return t('games.homestead.arena.rested')
  if (endReason.value === 'COINS') return t('games.homestead.arena.endCoins')
  if (endReason.value === 'LIMIT') return t('games.homestead.preparation.limit', { rounds: roundTotal.value })
  if (endReason.value === 'STOP')
    return priorRounds.value
      ? t('games.homestead.preparation.limit', { rounds: roundTotal.value })
      : t('games.homestead.arena.endStop', { rounds: session.value.rounds, waves: session.value.waves })
  return t('games.homestead.arena.endError')
})
function switchTab(key) {
  earningsOpen.value = false
  if (!running.value) emit('update:tab', key)
}

function startLedger() {
  prepOpen.value = false
  roundLoot.value = []
  roundGains.value = null
  appliedLoadout.value = null
  endReason.value = ''
  priorRounds.value = 0
  Object.assign(ledger, battleSession())
}

async function begin() {
  if (blocked.value || running.value) return
  startLedger()
  lastBattle.value = null
  phase.value = 'LOADING'
  requesting.value = true
  const args = [region.value.code, mode.value === 'ONE' ? chosen.value : null, difficulty.value, loadoutIndex.value]
  try {
    if (queueTimes.value !== 1) {
      // 请求发出后即使组件被卸载，服务端仍保留这格战斗。
      const res = await props.queueDungeon(...args, queueTimes.value, true)
      if (!disposed && !res) finish('ERROR')
      return
    }
    const res = await props.runDungeon(...args)
    if (disposed) return
    if (!res?.battleReport) return finish('ERROR')
    appliedLoadout.value = res.battleReport.loadoutApplied
    playReport(res.battleReport, res.battle, res.combatSkills?.levelUps)
  } catch {
    if (!disposed) finish('ERROR')
  } finally {
    requesting.value = false
  }
}
function playReport(report, log, levelUps) {
  ledger.receive(report, log?.id, levelUps)
  lastBattle.value = log
  phase.value = 'FIGHT'
  if (!log?.id) onStageDone()
}

function followBattle(job) {
  const prior = followed.value
  if (!job && !prior) return
  if (job && job.entryId !== prior?.entryId) {
    startLedger()
    const deep = props.deepDungeons.some((row) => row.code === job.region)
    selected.value = deep ? 'DEEP' : job.region
    chosen.value = deep ? job.region : job.monster || 'REGION'
    difficulty.value = job.difficulty || 'NORMAL'
    loadoutIndex.value = job.loadout
    appliedLoadout.value = job.loadout
    seenSequence = -1
    lastBattle.value = null
    phase.value = 'GAP'
  }
  if (job) {
    followed.value = job
    runTimes.value = job.times ? String(job.times) : ''
  }
  const current = job || prior
  const reports = campaignRounds(props.campaign, current, seenSequence)
  if (reports.length) {
    if (phase.value === 'FIGHT') revealRound()
    const done = job?.done || (props.battle?.entryId === prior?.entryId ? props.battle?.done : 0)
    if (done > roundTotal.value + reports.length) priorRounds.value = done - session.value.rounds - reports.length
    for (const report of reports.slice(0, -1)) {
      ledger.receive(report)
      revealRound()
    }
    const latest = reports.at(-1)
    seenSequence = latest.sequence
    const log =
      props.battle?.at === latest.at &&
      props.battle?.region === current.region &&
      (!props.battle?.entryId || props.battle.entryId === current.entryId)
        ? props.battle
        : null
    if (!job) followed.value = null
    playReport(latest, log)
  } else if (!job) {
    // 收工或切换队头时，最后一轮可能尚在回放，但战果已经发放。
    if (phase.value === 'FIGHT') revealRound()
    followed.value = null
    finish(prior.times && prior.done >= prior.times ? 'LIMIT' : 'STOP')
  } else if (phase.value !== 'FIGHT') phase.value = wait.value ? 'REST' : 'GAP'
}

watch(
  () => [
    props.pendingBattle?.entryId,
    props.pendingBattle?.done,
    props.pendingBattle?.times,
    props.pendingBattle?.nextAt,
    props.campaign?.seq,
  ],
  () => followBattle(props.pendingBattle),
  { immediate: true, flush: 'post' },
)

function revealRound(id) {
  const result = ledger.reveal(id)
  if (!result) return false
  const { report, levelUps } = result
  roundWon.value = !!report.won
  roundGains.value = report.professionXp
  roundLoot.value = Object.entries(report.loot || {})
  if (levelUps?.length && !props.textMode) {
    const list = levelUps.map((code) => pickName(props.battleTable?.get(code), locale.value) || code).join(' · ')
    ElMessage.success(t('games.homestead.battle.levelUp', { list }))
  }
  return true
}
function onStageDone(id) {
  if (phase.value !== 'FIGHT' || !revealRound(id)) return
  emit('vitals', null)
  if (followed.value) {
    phase.value = wait.value ? 'REST' : 'GAP'
    return
  }
  props.ackBattle?.(id)
  finish('LIMIT')
}
function finish(reason) {
  emit('vitals', null)
  endReason.value = reason
  phase.value = 'END'
}
async function stop() {
  if (phase.value === 'END' || requesting.value) return
  if (followed.value) {
    if (followed.value.entryId !== props.pendingBattle?.entryId) return
    requesting.value = true
    try {
      await props.stopAction()
    } finally {
      requesting.value = false
    }
    return
  }
  if (phase.value === 'FIGHT' && revealRound()) props.ackBattle?.(lastBattle.value?.id)
  finish('STOP')
}
function changeTarget() {
  prepOpen.value = false
  phase.value = 'PREP'
  chosen.value = ''
}
function restart() {
  endReason.value = ''
  phase.value = 'PREP'
  if (targetValid.value) {
    runTimes.value = '1'
    prepTab.value = prepViews[0]
    prepOpen.value = true
  }
}
onBeforeUnmount(() => {
  emit('vitals', null)
  disposed = true
})
</script>
<style scoped>
.arena-start,
.arena-ready {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 12px;
  line-height: 1.55;
  font-size: 13px;
}
.arena-start {
  padding: 10px 12px;
  border-left: 3px solid var(--gs-accent);
  background: rgba(var(--color-brand-rgb), 0.065);
  margin: 8px 0 12px;
}
.arena-start div {
  flex: 1 1 260px;
}
.arena-start b {
  color: var(--gs-accent);
  margin-right: 8px;
}
.arena-ready {
  margin-block: 8px;
}
.arena-ready:empty {
  display: none;
}
.arena-ready span {
  flex: 1 1 180px;
}
.arena-path {
  font-size: 13px;
  color: var(--color-text-secondary);
  line-height: 1.6;
  max-width: 62rem;
  margin-top: 12px;
}
.arena-ready:has(> button + button) span {
  flex-basis: 100%;
}
.arena-path button {
  margin-left: 6px;
}
.arena-note.is-invalid {
  color: var(--color-danger);
}
.arena-rating {
  color: var(--color-text-secondary);
  font-size: 12px;
  line-height: 1.4;
  overflow-wrap: anywhere;
}
.arena-supply {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 12px;
  margin: 8px 0;
  font-size: 13px;
  color: var(--color-text-secondary);
}
/* 地图目录:左列竖排地图(图标 + 名称),右侧摆这一图的对手 */
.arena-prep {
  display: grid;
  grid-template-columns: minmax(136px, 180px) minmax(0, 1fr);
  align-items: start;
  min-width: 0;
  gap: clamp(8px, 1.2vw, 14px);
}
.arena-vitals {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 3px 12px;
  font-size: 12px;
  line-height: 1.55;
}
.arena-vitals.is-low {
  color: var(--color-danger);
}
.arena-vitals small {
  font-size: 12px;
  flex-basis: 100%;
}
.arena-health {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 12px;
  font-size: 13px;
}
@media (max-width: 680px) {
  .arena-prep {
    grid-template-columns: minmax(104px, 128px) minmax(0, 1fr);
    gap: 8px;
  }
}
.arena-targets.hs-tiles {
  grid-template-columns: repeat(auto-fit, minmax(min(88px, 100%), 1fr));
  width: 100%;
  min-width: 0;
  max-width: 62rem;
}
.arena-targets :deep(.hs-tile) {
  grid-template-rows: auto auto auto;
  align-content: center;
  gap: 2px;
  min-height: 76px;
  padding: 5px 4px;
}
.arena-place-art {
  width: 48px;
  height: 48px;
}
.arena-card-name {
  font-size: 13px;
  font-weight: 650;
  line-height: 1.25;
  overflow-wrap: anywhere;
}
.arena-views {
  margin-bottom: 12px;
}
.arena-fields > label {
  display: grid;
  grid-template-columns: minmax(0, 0.8fr) minmax(0, 1.5fr);
  align-items: center;
  gap: 6px;
  font-size: 13px;
}
.arena-fields :deep(select),
.arena-fields input {
  width: 100%;
  min-width: 0;
  min-height: 32px;
  box-sizing: border-box;
  padding: 4px 8px;
  border: 1px solid var(--hs-line);
  border-radius: 6px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
}
.prep-lineup {
  display: flex;
  gap: 5px;
  margin: 4px 0 10px;
  flex-wrap: wrap;
}
.prep-lineup button {
  display: flex;
  flex: 1 1 60px;
  min-width: 0;
  box-sizing: border-box;
  align-items: center;
  justify-content: center;
  flex-direction: column;
  gap: 3px;
  border: 1px solid transparent;
  background: var(--hs-tone);
  color: var(--color-text);
  border-radius: 8px;
  font: inherit;
  font-size: 12px;
  padding: 6px 3px;
  overflow-wrap: anywhere;
  cursor: pointer;
}
.prep-lineup button:only-child {
  flex-direction: row;
  gap: 10px;
}
.prep-lineup button.is-boss {
  flex-grow: 1.45;
  flex-basis: 90px;
  flex-direction: row;
  font-weight: 600;
  color: var(--gs-accent);
}
@media (max-width: 480px) {
  .prep-lineup button {
    flex-basis: calc(25% - 5px);
  }
  .prep-lineup button.is-boss {
    flex-basis: 100%;
    gap: 8px;
  }
}
.prep-lineup small {
  display: block;
  font-weight: 400;
  font-size: 11px;
}
.prep-lineup :deep(.bestiary-portrait) {
  width: 32px;
  height: 32px;
  flex: none;
}
.prep-lineup button:hover,
.prep-lineup button[aria-pressed='true'] {
  border-color: var(--gs-accent);
}
.prep-stock,
.prep-skills {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-variant-numeric: tabular-nums;
}
.prep-skills :deep(.cs-icon) {
  display: grid;
  font-size: 21px;
}
.prep-skill-label {
  position: absolute;
  inline-size: 1px;
  block-size: 1px;
  overflow: hidden;
  clip-path: inset(50%);
}
.prep-times {
  display: grid;
  font-size: 13px;
}
.prep-times > div {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 32px 32px;
  gap: 3px;
}
.prep-times button {
  border: 1px solid var(--hs-line);
  border-radius: 6px;
  font-size: 15px;
  font-weight: 600;
  color: var(--color-text);
  background: var(--color-card);
  cursor: pointer;
}
.prep-times button[aria-pressed='true'] {
  color: var(--gs-accent);
  border-color: currentColor;
  background: var(--hs-tone);
}
.arena-cost {
  display: flex;
  gap: 3px 12px;
  flex-wrap: wrap;
  margin: 10px 0 14px;
  padding: 8px 10px;
  background: var(--hs-tone);
  color: var(--gs-accent);
  font-size: 13px;
  border-radius: 8px;
  font-variant-numeric: tabular-nums;
}
.arena-cost .is-short {
  color: var(--color-danger);
}
.arena-fields.prep-options {
  grid-template-columns: repeat(2, minmax(0, 1fr));
  margin-bottom: 14px;
}
.arena-fields.prep-options > label,
.arena-fields.prep-options > .prep-times {
  min-width: 0;
  grid-template-columns: minmax(0, 1fr);
  gap: 4px;
}
.arena-fields.prep-options :deep(select),
.arena-fields.prep-options input {
  min-height: 38px;
}
.arena-fields.prep-options > label:last-child {
  grid-column: 1 / -1;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 12px;
}
.prep-kit {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
  gap: 5px;
  margin: 8px 0;
}
.prep-kit > div {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}
.prep-kit .hs-mini {
  margin: 0;
}
.prep-kit + .arena-note {
  margin: 4px 0;
}
@media (min-width: 500px) {
  .arena-fields.prep-options {
    grid-template-columns: minmax(0, 0.8fr) minmax(0, 1.15fr) minmax(0, 1.2fr);
  }
  .arena-fields.prep-options > label:last-child {
    grid-column: auto;
    grid-template-columns: minmax(0, 1fr);
    gap: 4px;
  }
}
.opponent-heading {
  display: flex;
  align-items: center;
  gap: 10px;
}
.arena-prep .map-power {
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-secondary);
}
/* 对手情报:上半截是基础属性两列,下半截逐招抗性表(内容多时只在弹窗内部滚动) */
.arena-foe-stats {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px 12px;
  margin: 0 0 10px;
  font-size: 13px;
}
.arena-foe-stats > div {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  align-items: baseline;
  gap: 6px;
  min-width: 0;
}
.arena-foe-stats dt {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.arena-foe-stats dd {
  margin: 0;
  font-weight: 650;
  overflow-wrap: anywhere;
}
.arena-foe-defenses {
  width: 100%;
  border-collapse: collapse;
  font-size: 12.5px;
  font-variant-numeric: tabular-nums;
}
.arena-foe-defenses th,
.arena-foe-defenses td {
  padding: 5px 4px;
  border-bottom: 1px dashed var(--hs-line, var(--color-border));
  text-align: right;
  font-weight: 500;
}
.arena-foe-defenses thead th {
  color: var(--color-text-secondary);
  font-size: 11.5px;
  font-weight: 600;
}
.arena-foe-defenses :is(th:first-child, td:first-child) {
  text-align: left;
}
.arena-foe-defenses tbody th {
  font-weight: 650;
}
.arena-foe-defenses tr.is-on {
  color: var(--color-green);
}
.arena-foe-defenses tr.is-on th {
  font-weight: 800;
}
.arena {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 10px;
  min-width: 0;
  align-content: start;
}
/* Leaving the field mounted keeps the clock and acknowledgements running. */
.arena.is-earnings > :not(.arena-tabs, .earnings) {
  display: none;
}
.matchup {
  padding: 10px 12px;
  line-height: 1.55;
  border-inline-start: 3px solid var(--gs-accent, var(--color-brand));
  background: var(--hs-tone);
  font-size: 13px;
  border-radius: 6px;
  overflow-wrap: anywhere;
}
.matchup p {
  margin: 3px 0;
}
.matchup b,
.matchup small {
  color: var(--color-text-secondary);
}
.matchup b {
  margin-inline-end: 6px;
}
.arena .hs-inspector {
  display: grid;
  gap: 8px;
  min-width: 0;
}
.arena progress {
  display: block;
  width: min(9em, 40%);
  max-width: 100%;
}
/* 血量条:粗一号的凹槽条,满格时像仪表盘 */
.hs-shell .arena progress {
  appearance: none;
  height: 15px;
  overflow: hidden;
  border: 1px solid var(--hs-line);
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.1);
  box-shadow: inset 0 2px 4px rgba(var(--color-brand-rgb), 0.2);
}
.hs-shell .arena progress::-webkit-progress-bar {
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.1);
}
.hs-shell .arena progress::-webkit-progress-value {
  border-radius: 999px;
  background: linear-gradient(90deg, color-mix(in srgb, var(--color-green) 78%, white), var(--color-green));
  box-shadow: inset 0 1px 0 rgb(255 255 255 / 45%);
}
.hs-shell .arena progress::-moz-progress-bar {
  border-radius: 999px;
  background: linear-gradient(90deg, color-mix(in srgb, var(--color-green) 78%, white), var(--color-green));
}
/* 属性那两行:嵌在木头里的读数条,数字等宽 */
.hs-shell .arena .hs-inspector > p {
  padding: 5px 10px;
  border-radius: 8px;
  background: rgba(var(--color-brand-rgb), 0.05);
  font-size: 11.5px;
  line-height: 1.6;
  font-variant-numeric: tabular-nums;
}
.hs-shell .arena .hs-inspector > b {
  font-size: 14px;
  font-weight: 800;
  letter-spacing: 0.02em;
}
.arena p,
.arena h3 {
  margin: 0;
}
/* 战斗页签用淡底和描边标出当前页面。 */
.arena-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  padding: 4px;
  border: 1px solid var(--hs-line, var(--color-border));
  border-radius: 11px;
  background: var(--color-line, var(--color-bg-2));
}
.arena-tab {
  min-height: 30px;
  padding: 0 14px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: none;
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  transition:
    background 0.12s ease,
    color 0.12s ease;
}
.arena-tab:hover:where(:enabled) {
  background: var(--color-card-2);
  color: var(--color-text);
}
.arena-tab.on {
  color: var(--color-text);
  font-weight: 800;
  border-color: var(--gs-accent);
  background: color-mix(in srgb, var(--gs-accent) 15%, var(--color-card));
}
.arena-tab:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.arena-tab:disabled.on {
  opacity: 1;
}
.arena-note {
  margin: 8px 0;
  font-size: 12px;
  color: var(--color-text-secondary);
}
/* 备战弹窗底部:开战为主按钮撑满,加入队列并列在左 */
.arena-prep-actions {
  display: flex;
  gap: 8px;
}
.arena-prep-actions .hs-card-go {
  flex: 1;
}
.arena-results {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.arena-gains {
  justify-self: start;
}
.arena-gain-values {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  margin: 0;
}
.arena-gain-values dt {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.arena-gain-values dd {
  margin: 0;
  font-weight: 650;
}
.arena-detail-summary {
  margin-bottom: 4px;
}
.arena-detail-block {
  margin-top: 14px;
}
.arena-detail-block h3 {
  margin: 0 0 6px;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.arena-detail-block p {
  margin: 0;
  font-size: 12px;
  color: var(--color-text-tertiary);
}
.arena-detail-list {
  display: grid;
  gap: 2px;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 13px;
}
.arena-detail-list li {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  padding: 4px 0;
  border-bottom: 1px dashed var(--color-border);
}
.arena-detail-list li:last-child {
  border-bottom: 0;
}
.arena-detail-list span:last-child {
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
/* 通用检视卡靠起点对齐会把战场收缩成标题宽度。战斗中的血条和状态栏需要整行。 */
.arena .arena-session {
  grid-template-columns: minmax(0, 1fr);
  justify-items: stretch;
}
.arena-session-head {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 10px;
}
.arena-session-head em {
  font-size: 12px;
  font-style: normal;
  color: var(--color-text-secondary);
}
/* 读条:嵌进木头里的凹槽,进度条带一点光 */
.arena-load {
  height: 8px;
  overflow: hidden;
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.12);
  box-shadow: inset 0 1px 2px rgba(var(--color-brand-rgb), 0.24);
}
.arena-load i {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, color-mix(in srgb, var(--gs-accent) 70%, transparent), var(--gs-accent));
  box-shadow: 0 0 8px color-mix(in srgb, var(--gs-accent) 55%, transparent);
  transition: width 0.12s linear;
}
/* 战场槽位固定占位:首轮加载时还没有画面,也不让后面的内容顶上去 */
.arena-stage-slot {
  min-width: 0;
  min-height: 150px;
}
.arena-loot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px 8px;
  font-size: 13px;
}
.arena-loot > span {
  color: var(--color-text-secondary);
}
.arena-session-status {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 22px;
  font-size: 12px;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.arena-session-status .arena-load {
  flex: 0 1 140px;
}
.arena-session-foot {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.arena-stop {
  justify-self: start;
}
.arena summary {
  cursor: pointer;
}
@media (max-width: 680px) {
  /* 地图目录占掉一列后,右侧只够两列对手卡 */
  .arena-targets.hs-tiles {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-height: 480px) {
  .arena-place-art {
    width: 34px;
    height: 34px;
  }
  .arena:is([data-tab='STAGE'], [data-phase='FIGHT'], [data-phase='GAP'], [data-phase='LOADING']) > :deep(.prof-sheet) {
    display: none;
  }
  .arena .arena-session {
    gap: 5px;
  }
  .arena-stage-slot {
    min-height: 118px;
  }
  .arena-session-status {
    min-height: 18px;
  }

  .arena-targets :deep(.hs-tile) {
    min-height: 56px;
    padding: 3px 4px;
  }
  .arena-views {
    margin-bottom: 4px;
  }
  .arena-note {
    margin: 3px 0;
  }
  .arena-fields :deep(select),
  .arena-fields input {
    min-height: 26px;
    padding-block: 2px;
  }
  .arena-foe-stats {
    margin-bottom: 3px;
    gap: 2px 10px;
  }
  .arena-foe-defenses th,
  .arena-foe-defenses td {
    padding-block: 3px;
  }
}
</style>
