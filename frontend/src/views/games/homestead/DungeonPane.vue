<template>
  <section v-if="region" class="arena" :data-phase="phase" :data-tab="tab">
    <ProfessionSheet v-if="professions?.rows?.length" :professions="professions" :focus-profession="focusProfession" />
    <nav class="arena-tabs">
      <button
        v-for="key in TABS"
        :key="key"
        type="button"
        class="arena-tab"
        :class="{ on: tab === key }"
        :aria-pressed="tab === key"
        :disabled="running"
        @click="switchTab(key)"
      >
        {{ $t('games.homestead.battle.tabs.' + key.toLowerCase()) }}
      </button>
    </nav>

    <template v-if="tab === 'FIELD'">
      <header v-if="phase === 'PREP'" class="arena-health">
        <b>{{ $t('games.homestead.arena.health', { hp: campaign.hp, max: campaign.maxHp }) }}</b>
        <progress :value="campaign.hp" :max="campaign.maxHp" :aria-label="$t('games.homestead.arena.hp')" />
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
        <span v-else>{{ $t('games.homestead.trailLink.empty') }}</span>
      </div>

      <aside v-if="phase === 'PREP' && firstDuel" class="arena-start">
        <div>
          <b>{{ explain('debut') }}</b> <span>{{ explain('first', { name: monsterName(firstDuel.code), power: firstDuel.power }) }}</span>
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
              <strong>{{ map.label }}</strong>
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
              <small v-if="row.power != null" class="arena-rating">{{ explain('power', { n: row.power }) }}</small>
              <small v-else-if="row.cost != null" class="arena-rating">{{ explain('fee', { fee: row.cost }) }}</small>
            </template>
          </ItemTiles>
          <div v-if="selected !== 'DEEP' && region.boss" class="arena-path">
            <div>
              {{ explain('region', { boss: monsterName(region.boss), fee }) }}
            </div>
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
        <ActionDialog v-model="prepOpen" :title="mode === 'ONE' ? monsterName(chosen) : region.label">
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

          <template v-if="prepTab === prepViews[0]">
            <p class="arena-note">
              {{ mode === 'ONE' ? explain('single') : explain('region', { boss: monsterName(region.boss), fee }) }}
              <template v-if="mode !== 'ONE' && region.boss === patternMap?.boss">{{ explain('plans') }}</template>
              <template v-else-if="mode !== 'ONE' && region.tier >= 4">{{ explain('progress') }}</template>
            </p>
            <p v-if="mode === 'REGION' && strongest" class="arena-note">
              {{ explain('strongest', { name: monsterName(strongest.code), power: strongest.power }) }}
              <button type="button" class="hs-mini" @click="tryDuel(strongest)">
                {{ explain('tryOnce', { name: monsterName(strongest.code) }) }}
              </button>
            </p>
            <p v-if="action?.battle?.weak?.length && attackStyle && !loadoutIndex" class="arena-note">
              {{ explain('attack', { style: styleName(attackStyle), weak: styleList(action.battle.weak) }) }}
            </p>
            <div v-if="foodBag" class="arena-ready">
              <span>{{ foodHint }}</span>
              <button type="button" class="hs-mini" @click="go('GEAR')">{{ $t('games.homestead.tabGear') }} ↗</button>
              <button type="button" class="hs-mini" @click="go('SKILLS')">{{ $t('games.homestead.battle.tabs.skill') }} ↗</button>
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
            <div class="action-fields arena-fields">
              <label>
                <span>{{ $t('games.homestead.preparation.difficulty') }}</span>
                <select v-model="difficulty">
                  <option v-for="key in ['NORMAL', 'HARD', 'NIGHTMARE']" :key="key" :value="key">
                    {{ $t('games.homestead.preparation.' + key) }}
                  </option>
                </select>
              </label>
              <label>
                <span>{{ $t('games.homestead.queue.times') }}</span>
                <input
                  :value="runTimes"
                  type="text"
                  inputmode="numeric"
                  autocomplete="off"
                  maxlength="4"
                  :placeholder="$t('games.homestead.queue.timesHint')"
                  @input="runTimes = digitsOnly($event.target.value)"
                />
              </label>
              <LoadoutSelect v-model="loadoutIndex" :loadouts="loadouts" />
            </div>
            <p class="arena-note" :class="{ 'is-invalid': runTimes !== '' && !queueReady }">
              {{ runTimes === '' || queueReady ? explain('times') : explain(queueTimes > queueMaxTimes ? 'queueLimit' : 'invalid') }}
            </p>
            <p v-if="serviceJob" class="arena-note">{{ $t('games.homestead.arena.serviceBusy') }}</p>
            <p v-else-if="wait" class="arena-note">{{ $t('games.homestead.arena.revive', { s: wait }) }}</p>
            <p v-else-if="mode !== 'ONE' && coins < fee" class="arena-note is-invalid">
              {{ explain('feeShort', { n: fee - coins }) }}
              <button type="button" class="hs-mini" @click="go('TRADE')">{{ $t('games.homestead.services.bargain') }} ↗</button>
            </p>
            <p v-else-if="queueFull" class="arena-note">{{ $t('games.homestead.queue.full') }}</p>
            <p v-else-if="currentAction" class="arena-note">{{ $t('games.homestead.arena.idleStop') }}</p>
          </template>
          <template v-else>
            <div v-if="mode !== 'ONE'" class="action-fields arena-fields">
              <label>
                <span>{{ $t('games.homestead.preparation.opponents') }}</span>
                <select v-model="inspectedMonster">
                  <option v-for="code in routeMonsters" :key="code" :value="code">
                    {{ monsterName(code) }}{{ code === region.boss ? ' · ' + $t('games.homestead.battleKind.BOSS') : '' }}
                  </option>
                </select>
              </label>
            </div>
            <template v-if="prepTab === prepViews[1] && action?.battle">
              <dl class="arena-foe-stats">
                <div>
                  <dt>{{ $t('games.homestead.arena.foe.power') }}</dt>
                  <dd>{{ action.battle.power }}</dd>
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
                  <dt>{{ $t('games.homestead.arena.foe.dodge') }}</dt>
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
                    <th scope="col">{{ $t('games.homestead.defenseColumns.hit') }}</th>
                    <th scope="col">{{ $t('games.homestead.defenseColumns.evade') }}</th>
                    <th scope="col">{{ $t('games.homestead.defenseColumns.resist') }}</th>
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
              <div v-if="dropRows.length" class="arena-drop-list">
                <div class="arena-drop-head" aria-hidden="true">
                  <span>{{ $t('games.homestead.arena.dropItem') }}</span>
                  <span>{{ $t('games.homestead.arena.dropQty') }}</span>
                  <span>{{ $t('games.homestead.arena.dropChance') }}</span>
                </div>
                <ul class="arena-drops">
                  <li v-for="row in dropRows" :key="row.item">
                    <button type="button" class="hs-mini" @click="inspectDrop(row.item)">{{ itemName(row.item) }}</button>
                    <span class="arena-drop-qty">×{{ row.qty }}</span>
                    <span class="arena-drop-chance">{{ chancePercent(row.ppm / 100) }}%</span>
                  </li>
                </ul>
              </div>
            </template>
          </template>
          <template #footer>
            <div class="arena-prep-actions">
              <button type="button" class="hs-mini" :disabled="queueBlocked" @click="queueBattle">
                {{ $t('games.homestead.queue.addBattle') }}
              </button>
              <button type="button" class="hs-card-go" :disabled="blocked" @click="begin">
                {{
                  mode === 'ONE'
                    ? $t('games.homestead.arena.startOne', { name: monsterName(chosen) })
                    : $t(mode === 'DEEP' ? 'games.homestead.arena.startDeep' : 'games.homestead.arena.startRun', { fee })
                }}
              </button>
            </div>
          </template>
        </ActionDialog>
      </article>

      <!-- 开打:加载几秒 → 逐轮战斗 → 每轮间隔 1 秒 → 自动下一轮 / 随时终止 -->
      <article v-else class="hs-inspector arena-session" aria-live="polite">
        <header class="arena-session-head">
          <b>{{ $t('games.homestead.arena.roundN', { n: phase === 'END' ? session.rounds : session.rounds + 1 }) }}</b>
          <em>{{ tally }}</em>
        </header>
        <!-- 战场常驻:加载与间隔期间保留上一场画面,血量条不闪退,底部按钮不上下跳 -->
        <div v-if="lastBattle || phase !== 'END'" class="arena-stage-slot">
          <BattleStage
            v-if="lastBattle && (phase !== 'LOADING' || session.rounds > 0)"
            :text-mode="textMode"
            :battle="lastBattle"
            :table="battleTable"
            :name-of="monsterName"
            :locale="locale"
            @done="onStageDone"
          />
        </div>
        <div class="arena-session-status" role="status">
          <template v-if="phase === 'LOADING'">
            <div class="arena-load"><i :style="{ width: loadPct + '%' }" /></div>
            <span>{{ $t('games.homestead.arena.loading') }}</span>
          </template>
          <span v-else-if="phase === 'GAP'">{{ $t('games.homestead.arena.nextIn', { s: gapLeft }) }}</span>
          <span v-else-if="phase === 'REST'">{{ $t('games.homestead.arena.resting', { s: restLeft }) }}</span>
          <span v-else-if="phase === 'END'">{{ endText }}</span>
        </div>
        <div v-if="phase === 'END' && session.rounds > 0" class="arena-ready">
          <template v-if="bookLoot">
            <span>{{ explain('readyBook', { name: bookLoot.name }) }}</span>
            <button type="button" class="hs-mini is-main" @click="go('SKILLS')">{{ $t('games.homestead.battle.tabs.skill') }} ↗</button>
          </template>
          <template v-else-if="!roundWon">
            <span>{{ explain('loss') }}</span>
            <button type="button" class="hs-mini" @click="go('GEAR')">{{ $t('games.homestead.tabGear') }} ↗</button>
          </template>
          <button v-for="code in session.blueprints" :key="code" type="button" class="hs-mini is-main" @click="$emit('blueprint', code)">
            {{ explain('blueprint') }} · {{ patternName(code) }} ↗
          </button>
        </div>
        <div v-if="phase === 'END'" class="arena-results">
          <button type="button" class="hs-mini" @click="changeTarget">{{ explain('choose') }}</button>
          <button type="button" class="hs-mini" @click="detailOpen = true">{{ $t('games.homestead.arena.details') }}</button>
          <button type="button" class="hs-card-go" @click="restart">{{ $t('games.homestead.arena.again') }}</button>
        </div>
        <p v-if="appliedLoadout">{{ $t('games.homestead.preparation.changed', { n: appliedLoadout }) }}</p>
        <div class="arena-session-foot">
          <button v-if="phase !== 'END'" type="button" class="hs-mini arena-stop" @click="stop()">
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
    <ActionDialog v-model="detailOpen" :title="$t('games.homestead.arena.details')">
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
            <button type="button" class="hs-mini" @click="inspectDrop(row.item)">{{ row.name }} ↗</button>
            <span>×{{ row.qty }}</span>
          </li>
        </ul>
        <p v-else>{{ $t('games.homestead.arena.detail.none') }}</p>
      </section>
      <section class="arena-detail-block">
        <h3>{{ $t('games.homestead.arena.detail.used') }}</h3>
        <ul v-if="consumedRows.length" class="arena-detail-list">
          <li v-for="row in consumedRows" :key="row.item">
            <span>{{ row.name }}</span>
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
import { ElMessage } from '@/utils/overlayFeedback'
import { battleDefenses, battleDropRows, chancePercent, pickName } from '@/utils/games/homestead.js'
import { digitsOnly } from '@/utils/games/homesteadTimes'
import BattleStage from './BattleStage.vue'
import { feeOf, useBattleGuide } from './battleGuide'
import { wildLabel, wildMonster } from './wildNames'
import BestiaryPortrait from './BestiaryPortrait.vue'
import PlaceArt from './PlaceArt.vue'
import BattleReport from './BattleReport.vue'
import ItemTiles from './ItemTiles.vue'
import LoadoutSelect from './LoadoutSelect.vue'
import ProfessionSheet from './ProfessionSheet.vue'
import ActionDialog from './ActionDialog.vue'
const props = defineProps({
  campaign: Object,
  trailSupply: Object,
  wildIndex: Array,
  textMode: Boolean,
  loadouts: Array,
  professions: Object,
  focusProfession: String,
  victories: Number,
  carryBags: Array,
  dungeons: { type: Array, default: () => [] },
  difficulties: { type: Array, default: () => [] },
  deepDungeons: { type: Array, default: () => [] },
  /** 任务板「前往」跳过来时,先把这张地图选上 */
  focusMap: { type: String, default: '' },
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
const emit = defineEmits(['inspect', 'update:tab', 'prepared', 'trail', 'wild', 'go', 'blueprint'])
const explain = useBattleGuide()
const { t, locale } = useI18n()
const TABS = ['FIELD', 'STAGE', 'LOG']
const selected = ref(props.dungeons?.[0]?.code || '')
const chosen = ref('')
const prepOpen = ref(false)
const prepViews = ['games.homestead.battle.tabs.field', 'games.homestead.preparation.scouting', 'games.homestead.preparation.drops']
const prepTab = ref(prepViews[0])
const difficulty = ref('NORMAL')
// 第一次尝试只打一场，仍可自行清空次数。读取初值，结算时胜场变化不能让已选的一场变成无限。
const runTimes = ref(props.victories === 0 || props.campaign?.bossKills === 0 ? '1' : '')
const loadoutIndex = ref(null)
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
function go(pane) {
  prepOpen.value = false
  emit('go', pane)
}
const foodBag = computed(() => props.carryBags?.find((row) => row.bag === 'FOOD'))
const foodHint = computed(() => {
  if (loadoutIndex.value) return explain('presets')
  if (!foodBag.value.cap) return explain('pack', { hint: foodBag.value.hint })
  const packed = foodBag.value.slots.filter((slot) => slot.qty > 0).map((row) => row.name + ' ×' + row.qty)
  return packed.length ? explain('packed', { name: packed.join(' · ') }) : explain('empty')
})
const tiles = computed(() =>
  selected.value === 'DEEP'
    ? props.deepDungeons.map((map) => ({ code: map.code, name: map.label, cost: feeOf(map) }))
    : (region.value?.monsters || [])
        .filter(Boolean)
        .map((code) => ({ code, name: monsterName(code), power: props.actionMap[code]?.battle?.power }))
        .concat([
          { code: 'REGION', name: explain('full', { boss: monsterName(region.value?.boss) }), cost: feeOf(region.value), accent: true },
        ]),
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
  detailOpen.value = false
  prepOpen.value = false
  emit('inspect', item)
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
const defenses = computed(() => battleDefenses(action.value?.battle, props.attackStyle, props.campaign?.stats))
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
    const map = props.dungeons.find((one) => (one.monsters || []).includes(code) || one.boss === code)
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
    if (props.initialRuns > 0) runTimes.value = String(Math.min(9999, Math.max(1, Math.floor(props.initialRuns))))
    prepOpen.value = targetValid.value
    emit('prepared')
  },
  { immediate: true },
)
watch([targetValid, () => props.tab], ([valid, tab]) => {
  if (!valid || tab !== 'FIELD') prepOpen.value = false
})
const dropRows = computed(() => battleDropRows(action.value))
const multipliers = computed(() => {
  const grade = props.difficulties.find((one) => one.code === difficulty.value)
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
    !targetValid.value ||
    (mode.value !== 'ONE' && props.coins < fee.value) ||
    wait.value > 0 ||
    (runTimes.value !== '' && (!Number.isInteger(Number(runTimes.value)) || Number(runTimes.value) < 1 || Number(runTimes.value) > 9999)),
)

/** 战斗排队:次数空 = 不限(一直打),填 1–999 就打满这么多场;队满或铜板不够一场时不能排 */
const queueMaxTimes = 999
const queueTimes = computed(() => Number(runTimes.value))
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

// ---------- 整轮:加载 → 逐轮结算与回放 → 每轮间隔 1 秒 ----------
const LOAD_MS = 2400
const GAP_MS = 1000
/** 休养倒计时多等一点点,别在服务端还没清掉复活标记时又发一轮 */
const REST_PAD_MS = 1200
const phase = ref('PREP')
// 战场只留最近一份非空日志:播完 ack 清的是服务端那份,面板里的回放还能重看
const lastBattle = ref(null)
watch(
  () => props.battle,
  (value) => {
    if (value?.id) lastBattle.value = value
  },
  { immediate: true },
)
const roundWon = ref(true)
const roundGains = ref(null)
const appliedLoadout = ref(null)
let sessionId = 0
const session = reactive({ rounds: 0, wins: 0, waves: 0, xp: 0, coins: 0, loot: {}, consumed: {}, professionXp: {}, blueprints: [] })
const loadPct = ref(0)
const gapLeft = ref(1)
/** 战败后按服务端复活时刻倒计时;到点自动接着打下一轮(不限次数就一直循环) */
const restLeft = ref(0)
const endReason = ref('')
let stopped = false
let doneFor = ''
let tickTimer = null
let stepTimer = null
const running = computed(() => phase.value !== 'PREP' && phase.value !== 'END')
const tally = computed(() =>
  t('games.homestead.arena.tally', {
    rounds: session.rounds,
    wins: session.wins,
    waves: session.waves,
    xp: session.xp,
    coins: session.coins,
  }),
)
const patternName = (code) => pickName(props.gearMap[code.replace(/^BP_/, '')], locale.value) || code
const lootRows = computed(() => Object.entries(session.loot).map(([item, qty]) => ({ item, qty, name: props.itemName?.(item) || item })))
const bookLoot = computed(
  () => lootRows.value.find((row) => row.item === 'BOOK_COMMON_STRIKE') || lootRows.value.find((row) => row.item.startsWith('BOOK_')),
)
const consumedRows = computed(() =>
  Object.entries(session.consumed).map(([item, qty]) => ({ item, qty, name: props.itemName?.(item) || item })),
)
const professionRows = computed(() =>
  Object.entries(session.professionXp)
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
  if (endReason.value === 'DEFEAT') return t('games.homestead.arena.endDefeat', { s: remaining(props.campaign.reviveAt) })
  if (endReason.value === 'COINS') return t('games.homestead.arena.endCoins')
  if (endReason.value === 'LIMIT') return t('games.homestead.preparation.limit', { rounds: session.rounds })
  if (endReason.value === 'STOP') return t('games.homestead.arena.endStop', { rounds: session.rounds, waves: session.waves })
  return t('games.homestead.arena.endError')
})
function clearTimers() {
  clearInterval(tickTimer)
  clearTimeout(stepTimer)
  tickTimer = null
  stepTimer = null
}
function switchTab(key) {
  if (!running.value) emit('update:tab', key)
}
function begin() {
  if (blocked.value || running.value) return
  prepOpen.value = false
  clearTimers()
  stopped = false
  doneFor = ''
  roundGains.value = null
  appliedLoadout.value = null
  sessionId++
  endReason.value = ''
  restLeft.value = 0
  Object.assign(session, { rounds: 0, wins: 0, waves: 0, xp: 0, coins: 0, loot: {}, consumed: {}, professionXp: {}, blueprints: [] })
  phase.value = 'LOADING'
  loadPct.value = 0
  const started = performance.now()
  tickTimer = setInterval(() => {
    loadPct.value = Math.min(100, Math.round(((performance.now() - started) / LOAD_MS) * 100))
  }, 60)
  stepTimer = setTimeout(() => {
    clearTimers()
    loadPct.value = 100
    playRound()
  }, LOAD_MS)
}
/** 发一轮:服务端当场结算并回本轮战报,拿不到就把这一轮记成没打起来 */
async function playRound() {
  if (stopped) return
  const id = sessionId
  if (!targetValid.value) {
    finish('ERROR')
    return
  }
  let res
  try {
    res = await props.runDungeon?.(region.value.code, mode.value === 'ONE' ? chosen.value : null, difficulty.value, loadoutIndex.value)
  } catch {
    if (!stopped && id === sessionId) finish('ERROR')
    return
  }
  const report = res?.battleReport
  if (stopped || id !== sessionId || phase.value === 'PREP') return
  if (!report) {
    finish('ERROR')
    return
  }
  session.rounds += 1
  for (const code of report.blueprints || []) if (!session.blueprints.includes(code)) session.blueprints.push(code)
  roundGains.value = report.professionXp
  appliedLoadout.value = report.loadoutApplied
  session.waves += Number(report.waves?.length) || 0
  if (report.won) session.wins += 1
  session.xp += Number(report.xp) || 0
  session.coins += Number(report.coins) || 0
  for (const [item, qty] of Object.entries(report.loot || {})) session.loot[item] = (session.loot[item] || 0) + qty
  for (const [item, qty] of Object.entries(report.consumed || {})) session.consumed[item] = (session.consumed[item] || 0) + qty
  for (const [code, xp] of Object.entries(report.professionXp || {})) {
    session.professionXp[code] = (session.professionXp[code] || 0) + Number(xp)
  }
  if (res.battle?.id) lastBattle.value = res.battle
  roundWon.value = !!report.won
  if (!res.battle?.id) {
    afterRound()
    return
  }
  phase.value = 'FIGHT'
}
function onStageDone(id) {
  if (phase.value !== 'FIGHT') return
  const key = id || lastBattle.value?.id
  if (key && key === doneFor) return
  doneFor = key || doneFor
  props.ackBattle?.(key)
  afterRound()
}
/** 一轮播完:次数打满 / 铜板不够就收工;被打倒就休养,到点自动接着打(不填次数就一直打下去) */
function afterRound() {
  if (stopped) return
  if (Number(runTimes.value) > 0 && session.rounds >= Number(runTimes.value)) {
    finish('LIMIT')
    return
  }
  if (mode.value !== 'ONE' && props.coins < fee.value) {
    finish('COINS')
    return
  }
  if (!roundWon.value) {
    restThenContinue()
    return
  }
  phase.value = 'GAP'
  const until = performance.now() + GAP_MS
  gapLeft.value = 1
  tickTimer = setInterval(() => {
    gapLeft.value = Math.max(0, Math.ceil((until - performance.now()) / 1000))
  }, 100)
  stepTimer = setTimeout(() => {
    clearTimers()
    playRound()
  }, GAP_MS)
}
/** 战败:按服务端的复活时刻休养,到点自动开下一轮;休养期间随时可以终止 */
function restThenContinue() {
  phase.value = 'REST'
  const until = (Number(props.campaign.reviveAt) || 0) + REST_PAD_MS
  const clockAt = props.arenaClock
  const startedAt = performance.now()
  const left = () => Math.ceil((until - (clockAt + (performance.now() - startedAt))) / 1000)
  restLeft.value = Math.max(0, left())
  tickTimer = setInterval(() => {
    restLeft.value = Math.max(0, left())
    if (restLeft.value <= 0) {
      clearTimers()
      playRound()
    }
  }, 250)
}
function finish(reason) {
  clearTimers()
  stopped = true
  endReason.value = reason
  phase.value = 'END'
}
function stop() {
  if (phase.value === 'END') return
  finish('STOP')
}
function changeTarget() {
  prepOpen.value = false
  phase.value = 'PREP'
  chosen.value = ''
}
function restart() {
  clearTimers()
  stopped = false
  endReason.value = ''
  restLeft.value = 0
  phase.value = 'PREP'
  if (targetValid.value) {
    prepTab.value = prepViews[0]
    prepOpen.value = true
  }
}
onBeforeUnmount(() => {
  stopped = true
  clearTimers()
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
/* 掉落:竖排一行一件,物品 / 数量 / 概率三列对齐 */
.arena-drop-list {
  display: grid;
  gap: 2px;
  min-width: 0;
}
.arena-drop-head,
.arena-drops > li {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto 5.2em;
  align-items: center;
  gap: 8px;
}
.arena-drop-head {
  padding: 0 2px 4px;
  color: var(--color-text-secondary);
  font-size: 11.5px;
}
.arena-drop-head > span:not(:first-child) {
  text-align: right;
}
.arena-drops {
  display: grid;
  margin: 0;
  padding: 0;
  list-style: none;
}
.arena-drops > li {
  padding: 4px 2px;
  border-bottom: 1px dashed var(--hs-line, var(--color-border));
  font-size: 12.5px;
}
.arena-drops > li:last-child {
  border-bottom: 0;
}
.arena-drops > li > button {
  justify-self: start;
  min-width: 0;
  overflow-wrap: anywhere;
  text-align: left;
}
.arena-drop-qty {
  color: var(--color-text-secondary);
  text-align: right;
  font-variant-numeric: tabular-nums;
}
.arena-drop-chance {
  text-align: right;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
  color: var(--color-green);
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
  min-height: 150px;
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
  .arena:is([data-tab='STAGE'], [data-phase='FIGHT'], [data-phase='GAP'], [data-phase='LOADING']) > :deep(.prof-sheet),
  .arena:is([data-phase='FIGHT'], [data-phase='GAP'], [data-phase='LOADING']) > .arena-tabs {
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
