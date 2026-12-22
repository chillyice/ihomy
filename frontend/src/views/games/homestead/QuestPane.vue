<template>
  <PageHead :art="yardPageArt.QUEST" :title="$t('games.homestead.tabQuest')" :desc="$t('games.homestead.pageDesc.QUEST')">
    <span class="hs-page-chip hs-token" data-hs-item="TASK_TOKEN"
      >🎟 {{ $t('games.homestead.quest.token') }} {{ compact(questInfo.taskToken) }}</span
    >
    <span class="hs-quest-gift">
      <span class="hs-quest-gift-points hs-token" data-hs-item="QUEST_POINTS">{{ questInfo.points || 0 }}/{{ QUEST_GIFT_POINTS }}</span>
      <button type="button" class="hs-mini is-main" :disabled="busy || !canClaimGift" @click="openGift">
        {{ $t('games.homestead.quest.openGift') }}
      </button>
    </span>
  </PageHead>
  <div v-if="giftReceipt" class="hs-visitor">
    <span>
      {{ $t('games.homestead.quest.rewardLine', { coins: giftReceipt.coins, tokens: giftReceipt.tokens }) }}
      <template v-for="(qty, code) in giftReceipt.materials" :key="code">
        <span :data-hs-item="code">· <ReferenceIcon :code="code" />{{ itemName(code) }} ×{{ qty }}</span>
      </template>
    </span>
  </div>

  <nav class="hs-page-tabs" :aria-label="$t('games.homestead.tabQuest')">
    <button
      v-for="item in tabs"
      :key="item"
      type="button"
      class="hs-filter-chip"
      :class="{ 'is-on': tab === item }"
      :aria-pressed="tab === item"
      @click="tab = item"
    >
      {{ $t('games.homestead.quest.tabs.' + item) }}
    </button>
  </nav>

  <template v-if="tab === 'quest'">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.quest.boardTitle') }}</span>
      <em>
        {{
          $t('games.homestead.quest.boardHint', {
            count: questInfo.count,
            max: questInfo.maxTasks,
            h: questInfo.spawnHours,
          })
        }}
      </em>
    </h2>
    <ProfessionGains :gains="claimGains" />
    <div class="hs-quest-grid">
      <article v-for="(row, index) in questSlotRows" :key="row.slot" class="hs-quest" :class="'is-' + row.tone">
        <header class="hs-quest-head">
          <span class="hs-quest-index">{{ index + 1 }}</span>
          <b class="hs-quest-name">{{ row.name }}</b>
          <span v-if="row.rarity" class="hs-quest-rarity" :class="'is-' + String(row.rarity).toLowerCase()">
            {{ $t('games.homestead.quest.rarity.' + row.rarity) }}
          </span>
          <em v-if="row.metaText" class="hs-quest-meta">{{ row.metaText }}</em>
        </header>
        <div class="hs-quest-body">
          <span class="hs-quest-art">
            <ReferenceIcon
              :code="row.artCode"
              :data-hs-item="row.artCode"
              :monster="row.type === 'HUNT' ? row.action : undefined"
              :skill="row.skill"
              :size="52"
            />
          </span>
          <div class="hs-quest-info">
            <p class="hs-quest-target">{{ row.targetText }}</p>
            <details v-if="row.acceptedItems" class="hs-inspector">
              <summary>{{ $t('games.homestead.remake.deliveryOptions') }}</summary>
              <p>{{ row.acceptedItems }}</p>
              <p v-if="row.spendText">{{ $t('games.homestead.remake.deliverySpend', { items: row.spendText }) }}</p>
            </details>
            <div v-if="row.rewards?.length" class="hs-quest-rewards">
              <span v-for="reward in row.rewards" :key="reward.key" class="hs-quest-reward" :data-hs-item="reward.code">
                <ReferenceIcon v-if="reward.code" :code="reward.code" :size="17" />{{ reward.text }}
              </span>
            </div>
          </div>
        </div>
        <div v-if="row.total > 0" class="hs-quest-bar">
          <i :style="{ width: Math.round(row.ratio * 100) + '%' }"></i>
          <span>{{ row.progress }}/{{ row.total }}</span>
        </div>
        <div class="hs-quest-foot">
          <span v-if="row.note" class="hs-quest-note">{{ row.note }}</span>
          <button v-if="row.claimable" type="button" class="hs-mini is-main" :disabled="busy" @click="claim(row.slot)">
            {{ $t('games.homestead.quest.claim') }}
          </button>
          <button v-if="row.goable" type="button" class="hs-mini is-main" :disabled="busy" @click="$emit('go', row)">
            {{ $t('games.homestead.quest.go') }}
          </button>
          <button
            v-if="!row.claimable"
            type="button"
            class="hs-mini hs-token"
            :data-hs-item="row.nonce >= 4 ? undefined : 'COIN'"
            :disabled="busy || coins < row.refreshCost"
            @click="refreshQuest(row.slot)"
          >
            {{
              $t(row.nonce >= 4 ? 'games.homestead.quest.refreshCapped' : 'games.homestead.quest.refresh', {
                n: row.refreshCost,
              })
            }}
          </button>
          <button v-if="!row.claimable" type="button" class="hs-mini" :disabled="busy" @click="deleteQuest(row.slot)">
            {{ $t('games.homestead.quest.delete') }}
          </button>
        </div>
      </article>
    </div>
    <WeeklyPane
      :weekly="weekly"
      :reset-text="weeklyResetText"
      :busy="busy"
      :skill-name="skillName"
      :item-name="itemName"
      :focus-seq="weeklyFocusSeq"
      @claim="claimWeekly"
      @go="$emit('weekly-go', $event)"
    />
  </template>

  <template v-else-if="tab === 'upgrade'">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.quest.taskGear') }}</span>
      <em>{{ $t('games.homestead.quest.taskGearHint', { n: bpToPercent(questInfo.setRewardBp) }) }}</em>
    </h2>
    <TaskGearStrip :task-gear-rows="taskGearRows" @inspect="$emit('inspect', $event)" />
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.quest.upgrade') }}</span>
      <em>{{ $t('games.homestead.quest.upgradeHint') }}</em>
    </h2>
    <div class="hs-upgrade-grid">
      <article v-for="row in upgradeRows" :key="row.code" class="hs-upgrade-card" :class="{ 'is-sold': row.soldOut }">
        <header class="hs-upgrade-head">
          <b>{{ row.name }}</b>
          <em class="hs-token" data-hs-item="TASK_TOKEN">{{ $t('games.homestead.quest.tokenCost', { n: row.tokens }) }}</em>
        </header>
        <p class="hs-craft-line">{{ row.desc }}</p>
        <div class="hs-craft-foot">
          <span>{{ row.note }}</span>
          <button type="button" class="hs-mini is-main" :disabled="busy || !row.ok" @click="exchangeQuestRow(row)">
            {{ $t('games.homestead.quest.upgradeAction') }}
          </button>
        </div>
      </article>
    </div>
  </template>

  <template v-else-if="tab === 'exchange'">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.quest.exchange') }}</span>
      <em>{{ $t('games.homestead.quest.exchangeHint') }}</em>
    </h2>
    <div class="hs-shop-grid">
      <article
        v-for="row in exchangeShopRows"
        :key="row.code"
        class="hs-shop-item"
        :class="{ 'is-sold': row.soldOut }"
        :data-hs-item="row.item || row.code"
      >
        <header class="hs-shop-head">
          <b><ReferenceIcon :code="row.item || row.code" :size="25" />{{ row.name }}</b>
          <em class="hs-token" data-hs-item="TASK_TOKEN">{{ $t('games.homestead.quest.tokenCost', { n: row.tokens }) }}</em>
        </header>
        <p class="hs-craft-line">{{ row.desc }}</p>
        <p v-if="row.remainText" class="hs-craft-line">{{ row.remainText }}</p>
        <div class="hs-craft-foot">
          <span>{{ row.note }}</span>
          <button type="button" class="hs-mini is-main" :disabled="busy || !row.ok" @click="exchangeQuestRow(row)">
            {{ $t('games.homestead.quest.exchangeAction') }}
          </button>
        </div>
      </article>
    </div>
    <template v-if="heldTallies.length">
      <h2 class="hs-pane-title">
        <span>{{ $t('games.homestead.services.convert') }}</span>
      </h2>
      <div class="hs-shop-grid">
        <article v-for="item in heldTallies" :key="item.code" class="hs-shop-item" :data-hs-item="item.code">
          <b><ReferenceIcon :code="item.code" />{{ item.name }} ×{{ item.qty }}</b>
          <FindRedemption :item="item" :busy="busy" :queue-full="queueFull" :service-eta-text="serviceEtaText" @redeem="redeemFind" />
        </article>
      </div>
    </template>
  </template>

  <template v-else>
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.quest.blockTitle') }}</span>
      <em>{{ $t('games.homestead.quest.blockManageHint') }}</em>
    </h2>
    <div class="hs-block-summary">
      <span>{{
        $t('games.homestead.quest.blockSummaryOwned', { owned: questInfo.blockSkillSlots || 0, max: questInfo.blockSkillSlotMax || 9 })
      }}</span>
      <span>
        {{
          $t('games.homestead.quest.blockSummaryCombat', {
            state: questInfo.combatBlockUnlocked
              ? $t('games.homestead.quest.blockCombatUnlocked')
              : $t('games.homestead.quest.blockCombatLocked'),
          })
        }}
      </span>
      <span v-if="questInfo.blockSkillSlots < questInfo.blockSkillSlotMax">
        {{ $t('games.homestead.quest.blockNextCost', { n: nextBlockCost }) }}
      </span>
      <span v-else>{{ $t('games.homestead.quest.blockSkillFull') }}</span>
      <span v-if="!questInfo.combatBlockUnlocked">
        {{ $t('games.homestead.quest.blockCombatUnlockCost', { n: combatUnlockCost }) }}
      </span>
    </div>
    <h3 class="section-label">{{ $t('games.homestead.quest.blockSkillTitle') }}</h3>
    <div class="hs-block-list">
      <article v-for="row in blockSkillRows" :key="row.slot" class="hs-block-row" :class="{ 'is-locked': !row.unlocked }">
        <span class="hs-block-index">{{ row.slot + 1 }}</span>
        <ReferenceIcon v-if="row.unlocked && row.skillCode" :code="row.skillCode" :skill="row.skillCode" :size="24" />
        <span class="hs-block-main">
          <b>{{ $t('games.homestead.quest.blockSlotLabel', { n: row.slot + 1 }) }}</b>
          <em v-if="!row.unlocked">{{ $t('games.homestead.quest.blockSlotLocked') }}</em>
          <em v-else-if="row.skillName">{{ $t('games.homestead.quest.blockSlotSelected', { skill: row.skillName }) }}</em>
          <em v-else>{{ $t('games.homestead.quest.blockSlotEmpty') }}</em>
        </span>
        <select
          v-if="row.unlocked"
          class="hs-block-select"
          :value="row.skillCode"
          :disabled="busy"
          :aria-label="$t('games.homestead.quest.blockSlotLabel', { n: row.slot + 1 })"
          @change="onBlockSkillChange(row, $event)"
        >
          <option value="">{{ $t('games.homestead.quest.blockEmptyOption') }}</option>
          <option v-for="opt in blockSkillOptions" :key="opt.code" :value="opt.code" :disabled="isBlockSkillTaken(opt.code, row)">
            {{ opt.icon }} {{ opt.name }}
          </option>
        </select>
        <button
          v-else-if="row.slot === questInfo.blockSkillSlots && nextBlockUpgradeRow"
          type="button"
          class="hs-mini hs-token"
          data-hs-item="TASK_TOKEN"
          :disabled="busy || !nextBlockUpgradeRow.ok"
          @click="exchangeQuestRow(nextBlockUpgradeRow)"
        >
          {{ $t('games.homestead.quest.blockUnlockSlot', { n: nextBlockUpgradeRow.tokens }) }}
        </button>
      </article>
    </div>
    <h3 class="section-label">{{ $t('games.homestead.quest.blockCombatTitle') }}</h3>
    <div class="hs-block-list">
      <article class="hs-block-row" :class="{ 'is-locked': !questInfo.combatBlockUnlocked }">
        <span class="hs-block-index">10</span>
        <span class="hs-block-main">
          <b>{{ $t('games.homestead.quest.blockCombatSlot') }}</b>
          <em v-if="!questInfo.combatBlockUnlocked">{{ $t('games.homestead.quest.blockCombatLockedHint') }}</em>
          <em v-else>
            {{ questInfo.combatBlock ? $t('games.homestead.quest.blockCombatOnHint') : $t('games.homestead.quest.blockCombatOffHint') }}
          </em>
        </span>
        <button
          v-if="questInfo.combatBlockUnlocked"
          type="button"
          class="hs-mini"
          :class="{ 'is-main': questInfo.combatBlock }"
          :aria-pressed="questInfo.combatBlock"
          :disabled="busy"
          @click="toggleBlockCombat(!questInfo.combatBlock)"
        >
          {{ questInfo.combatBlock ? $t('games.homestead.quest.blockCombatOn') : $t('games.homestead.quest.blockCombatOff') }}
        </button>
        <button
          v-else-if="combatUpgradeRow"
          type="button"
          class="hs-mini is-main hs-token"
          data-hs-item="TASK_TOKEN"
          :disabled="busy || !combatUpgradeRow.ok"
          @click="exchangeQuestRow(combatUpgradeRow)"
        >
          {{ $t('games.homestead.quest.blockUnlockCombat', { n: combatUpgradeRow.tokens }) }}
        </button>
      </article>
    </div>
  </template>
</template>

<script setup>
import PageHead from './PageHead.vue'
import ReferenceIcon from './ReferenceIcon.vue'
import { yardPageArt } from './yardPageArt'
// 任务页:顶部四个分页（任务、升级、凭证兑换所、屏蔽），委托下方展示技能周常。委托内容不落库,只落每格状态。
import FindRedemption from './FindRedemption.vue'
import TaskGearStrip from './TaskGearStrip.vue'
import ProfessionGains from './ProfessionGains.vue'
import WeeklyPane from './WeeklyPane.vue'
import { QUEST_GIFT_POINTS } from '@/utils/games/homesteadBadges'
import { computed, ref } from 'vue'

const props = defineProps({
  abandonQuest: null,
  acceptQuest: null,
  setBlockSlot: null,
  setBlockCombat: null,
  blockSkillRows: Array,
  blockSkillOptions: Array,
  bpToPercent: null,
  busy: null,
  claimQuest: null,
  questGift: Function,
  coins: null,
  compact: null,
  deleteQuest: null,
  exchangeQuestRow: null,
  exchangeRows: null,
  /** 队列满了:「加入队列」按不动 */
  queueFull: Boolean,
  heldTallies: Array,
  redeemFind: Function,
  index: null,
  itemName: null,
  pane: null,
  questInfo: null,
  questResetText: null,
  questSlotRows: null,
  refreshQuest: null,
  serviceEtaText: Function,
  taskGearRows: null,
  weekly: Object,
  weeklyResetText: String,
  skillName: Function,
  claimWeekly: Function,
  weeklyFocusSeq: { type: Number, default: 0 },
  initialTab: String,
})
defineEmits(['inspect', 'go', 'weekly-go'])
const tabs = ['quest', 'upgrade', 'exchange', 'block']
const tab = ref(props.initialTab && tabs.includes(props.initialTab) ? props.initialTab : 'quest')
const upgradeRows = computed(() => (props.exchangeRows || []).filter((row) => row.kind === 'UPGRADE'))
const exchangeShopRows = computed(() => (props.exchangeRows || []).filter((row) => row.kind !== 'UPGRADE'))
const nextBlockUpgradeRow = computed(() => upgradeRows.value.find((row) => row.code === 'BLOCK_CAP' && !row.soldOut))
const combatUpgradeRow = computed(() => upgradeRows.value.find((row) => row.code === 'COMBAT_BLOCK' && !row.soldOut))
const nextBlockCost = computed(() => {
  if (nextBlockUpgradeRow.value) return Number(nextBlockUpgradeRow.value.tokens) || 0
  const costs = props.questInfo?.blockCosts || []
  const index = Math.min(Number(props.questInfo?.blockSkillSlots) || 0, Math.max(0, costs.length - 1))
  return Number(costs[index]) || 0
})
const combatUnlockCost = computed(() => Number(combatUpgradeRow.value?.tokens) || 200)
const takenBlockSkillCodes = computed(
  () => new Set((props.blockSkillRows || []).filter((row) => row.unlocked && row.skillCode).map((row) => row.skillCode)),
)
function isBlockSkillTaken(code, row) {
  return code !== row.skillCode && takenBlockSkillCodes.value.has(code)
}
async function onBlockSkillChange(row, event) {
  const skillCode = event.target.value || null
  const result = await props.setBlockSlot(row.slot, skillCode)
  if (!result) event.target.value = row.skillCode || ''
}
async function toggleBlockCombat(blocked) {
  await props.setBlockCombat(blocked)
}
const canClaimGift = computed(() => Number(props.questInfo?.points) >= QUEST_GIFT_POINTS)
const giftReceipt = ref(null)
async function openGift() {
  const receipt = (await props.questGift())?.questClaim
  if (receipt?.kind !== 'GIFT') return
  giftReceipt.value = receipt
}
const claimGains = ref(null)
async function claim(slot) {
  const result = await props.claimQuest(slot)
  if (result) claimGains.value = result.questClaim?.professionXp
}
</script>
