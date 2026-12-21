<template>
  <header class="hs-now">
    <div class="hs-now-top">
      <img class="hs-yard-page-art" :src="yardPageArt.QUEST" alt="" width="36" height="36" />
      <div class="hs-now-text">
        <b class="hs-now-title">{{ $t('games.homestead.quest.title') }}</b>
        <span class="hs-now-sub">
          {{
            questInfo.count >= questInfo.maxTasks
              ? $t('games.homestead.quest.boardFull', { max: questInfo.maxTasks })
              : $t('games.homestead.quest.epochIn', { time: questResetText })
          }}
        </span>
      </div>
      <span class="hs-quest-token">🎟 {{ $t('games.homestead.quest.token') }} {{ compact(questInfo.taskToken) }}</span>
    </div>
    <p class="hs-now-sub">
      {{
        $t('games.homestead.quest.bonusLine', {
          s: bpToPercent(questInfo.taskSpeedBp),
          d: bpToPercent(questInfo.taskDamageBp),
          r: bpToPercent(questInfo.setBonusBp),
        })
      }}
    </p>
    <div class="hs-visitor">
      <span>{{ $t('games.homestead.quest.giftPoints', { n: questInfo.points || 0 }) }}</span>
      <button type="button" class="hs-mini is-main" :disabled="busy || !(questInfo.points >= 50)" @click="openGift">
        {{ $t('games.homestead.quest.openGift') }}
      </button>
      <span v-if="giftReceipt">
        {{ $t('games.homestead.quest.rewardLine', { coins: giftReceipt.coins, tokens: giftReceipt.tokens }) }}
        <template v-for="(qty, code) in giftReceipt.materials" :key="code">
          <span :data-hs-item="code">· <ReferenceIcon :code="code" />{{ itemName(code) }} ×{{ qty }}</span>
        </template>
      </span>
    </div>
  </header>

  <nav class="hs-quest-tabs" :aria-label="$t('games.homestead.quest.title')">
    <button v-for="item in tabs" :key="item" type="button" class="hs-quest-tab" :aria-pressed="tab === item" @click="tab = item">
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
            class="hs-mini"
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
  </template>

  <template v-else-if="tab === 'upgrade'">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.quest.taskGear') }}</span>
      <em>{{ $t('games.homestead.quest.taskGearHint', { n: bpToPercent(questInfo.setRewardBp) }) }}</em>
    </h2>
    <TaskGearStrip
      v-bind="{ busy, slotName, taskGearRows, unwearTaskGear, wearTaskGear }"
      @enhance="$emit('enhance', $event)"
      @ascend="$emit('ascend', $event)"
    />
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.quest.upgrade') }}</span>
      <em>{{ $t('games.homestead.quest.upgradeHint') }}</em>
    </h2>
    <div class="hs-upgrade-grid">
      <article v-for="row in upgradeRows" :key="row.code" class="hs-upgrade-card" :class="{ 'is-sold': row.soldOut }">
        <header class="hs-upgrade-head">
          <b>{{ row.name }}</b>
          <em>{{ $t('games.homestead.quest.tokenCost', { n: row.tokens }) }}</em>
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
          <em>{{ $t('games.homestead.quest.tokenCost', { n: row.tokens }) }}</em>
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
      <span>{{ $t('games.homestead.quest.blockSummary', { n: questInfo.blocks, max: questInfo.blockMax }) }}</span>
      <span v-if="questInfo.blocks < questInfo.blockMax">
        {{ $t('games.homestead.quest.blockNextCost', { n: nextBlockCost }) }}
      </span>
      <span v-else>{{ $t('games.homestead.quest.blockFull') }}</span>
    </div>
    <h3 class="section-label">{{ $t('games.homestead.quest.blockedTitle') }}</h3>
    <div v-if="blockedRows.length" class="hs-block-list">
      <article v-for="row in blockedRows" :key="row.slot" class="hs-block-row">
        <ReferenceIcon :code="row.artCode" :monster="row.type === 'HUNT' ? row.action : undefined" :skill="row.skill" :size="26" />
        <span class="hs-block-main">
          <b>{{ row.blockedLabel }}</b>
          <em>{{ row.name }} · {{ row.targetText }}</em>
        </span>
      </article>
    </div>
    <p v-else class="hs-empty">{{ $t('games.homestead.quest.blockEmpty') }}</p>
    <h3 class="section-label">{{ $t('games.homestead.quest.blockableTitle') }}</h3>
    <div v-if="blockableRows.length" class="hs-block-list">
      <article v-for="row in blockableRows" :key="row.slot" class="hs-block-row">
        <ReferenceIcon :code="row.artCode" :monster="row.type === 'HUNT' ? row.action : undefined" :skill="row.skill" :size="30" />
        <span class="hs-block-main">
          <b>{{ row.name }} · {{ row.targetText }}</b>
          <em v-if="row.mapName">{{ row.mapName }}</em>
        </span>
        <span v-if="row.blockLocked" class="hs-block-note">{{ $t('games.homestead.quest.blockLocked') }}</span>
        <button
          v-else
          type="button"
          class="hs-mini"
          :disabled="busy || !row.blockReady || questInfo.taskToken < row.blockCost"
          @click="blockQuest(row.slot, row.blockTarget)"
        >
          {{
            $t(row.map ? 'games.homestead.quest.blockMap' : 'games.homestead.quest.block', {
              n: row.blockCost,
              map: row.mapName,
            })
          }}
        </button>
      </article>
    </div>
    <p v-else class="hs-empty">{{ $t('games.homestead.quest.blockNoEligible') }}</p>
  </template>
</template>

<script setup>
import ReferenceIcon from './ReferenceIcon.vue'
import { yardPageArt } from './yardPageArt'
// 任务页:顶部四个分页（任务、升级、凭证兑换所、屏蔽）。委托内容不落库,只落每格状态。
import FindRedemption from './FindRedemption.vue'
import TaskGearStrip from './TaskGearStrip.vue'
import ProfessionGains from './ProfessionGains.vue'
import { computed, ref } from 'vue'

const props = defineProps({
  abandonQuest: null,
  acceptQuest: null,
  blockQuest: null,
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
  slotName: null,
  taskGearRows: null,
  unwearTaskGear: null,
  wearTaskGear: null,
  initialTab: String,
})
defineEmits(['enhance', 'ascend', 'go'])
const tabs = ['quest', 'upgrade', 'exchange', 'block']
const tab = ref(props.initialTab && tabs.includes(props.initialTab) ? props.initialTab : 'quest')
const upgradeRows = computed(() => (props.exchangeRows || []).filter((row) => row.kind === 'UPGRADE'))
const exchangeShopRows = computed(() => (props.exchangeRows || []).filter((row) => row.kind !== 'UPGRADE'))
const blockedRows = computed(() => (props.questSlotRows || []).filter((row) => row.blocked && row.type))
const blockableRows = computed(() => (props.questSlotRows || []).filter((row) => !row.blocked && row.type))
const nextBlockCost = computed(() => {
  const costs = props.questInfo?.blockCosts || []
  if (!costs.length) return 0
  const index = Math.min(Number(props.questInfo?.blocks) || 0, costs.length - 1)
  return Number(costs[index]) || 0
})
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
