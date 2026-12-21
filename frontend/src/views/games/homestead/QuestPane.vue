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
      </header>
      <p class="hs-quest-target">
        <ReferenceIcon
          :code="row.artCode"
          :data-hs-item="row.artCode"
          :monster="row.type === 'HUNT' ? row.action : undefined"
          :skill="row.skill"
          :size="22"
        />{{ row.targetText }}
      </p>
      <details v-if="row.acceptedItems" class="hs-inspector">
        <summary>{{ $t('games.homestead.remake.deliveryOptions') }}</summary>
        <p>{{ row.acceptedItems }}</p>
        <p v-if="row.spendText">{{ $t('games.homestead.remake.deliverySpend', { items: row.spendText }) }}</p>
      </details>
      <p v-if="row.rewardText" class="hs-quest-line">{{ row.rewardText }}</p>
      <i18n-t v-if="row.materials?.length" keypath="games.homestead.quest.materialLine" tag="p" scope="global" class="hs-quest-line">
        <template #list>
          <template v-for="(material, i) of row.materials" :key="material.item">
            <template v-if="i"> · </template
            ><span :data-hs-item="material.item"
              ><ReferenceIcon :code="material.item" :size="17" />{{ itemName(material.item) }} ×{{ material.qty }}</span
            >
          </template>
        </template>
      </i18n-t>
      <p v-else-if="row.materialText" class="hs-quest-line">{{ row.materialText }}</p>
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
          {{ $t(row.nonce >= 4 ? 'games.homestead.quest.refreshCapped' : 'games.homestead.quest.refresh', { n: row.refreshCost }) }}
        </button>
        <button
          v-if="!row.blocked && questInfo.blocks < questInfo.blockMax && (!row.map || questInfo.combatBlock)"
          type="button"
          class="hs-mini"
          :disabled="busy || questInfo.taskToken < row.blockCost"
          @click="blockQuest(row.slot, row.map ? row.map.code : '')"
        >
          {{
            $t(row.map ? 'games.homestead.quest.blockMap' : 'games.homestead.quest.block', {
              n: row.blockCost,
              map: row.map ? row.map.name : '',
            })
          }}
        </button>
        <button v-if="!row.claimable" type="button" class="hs-mini" :disabled="busy" @click="deleteQuest(row.slot)">
          {{ $t('games.homestead.quest.delete') }}
        </button>
      </div>
    </article>
  </div>

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.quest.visitor') }}</span>
    <em>{{ $t('games.homestead.quest.visitorHint', { min: questInfo.visitor.min, max: questInfo.visitor.max }) }}</em>
  </h2>
  <div class="hs-visitor">
    <span v-for="gift in questInfo.visitor.gift" :key="gift.item" class="hs-visitor-item" :data-hs-item="gift.item"
      ><ReferenceIcon :code="gift.item" />{{ itemName(gift.item) }} ×{{ gift.qty }}
    </span>
    <button type="button" class="hs-mini is-main" :disabled="busy || questInfo.visitor.claimed" @click="claimVisitorRow">
      {{ questInfo.visitor.claimed ? $t('games.homestead.quest.visitorClaimed') : $t('games.homestead.quest.visitorClaim') }}
    </button>
  </div>

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.quest.exchange') }}</span>
    <em>{{ $t('games.homestead.quest.exchangeHint') }}</em>
  </h2>
  <div class="hs-shop-grid">
    <article v-for="item in heldTallies" :key="item.code" class="hs-shop-item" :data-hs-item="item.code">
      <b><ReferenceIcon :code="item.code" />{{ item.name }} ×{{ item.qty }}</b>
      <FindRedemption :item="item" :busy="busy" :queue-full="queueFull" :service-eta-text="serviceEtaText" @redeem="redeemFind" />
    </article>
    <article
      v-for="row in exchangeRows"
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
          {{
            row.kind === 'UPGRADE'
              ? $t('games.homestead.quest.upgrade')
              : $t('games.homestead.serviceJob.exchangeStart', { eta: serviceEtaText('EXCHANGE', 1, 1) })
          }}
        </button>
        <button
          v-if="row.kind !== 'UPGRADE'"
          type="button"
          class="hs-mini"
          :disabled="busy || queueFull || !row.ok"
          @click="exchangeQuestRow(row, true)"
        >
          {{ $t('games.homestead.queue.add') }}
        </button>
      </div>
    </article>
  </div>
</template>

<script setup>
import ReferenceIcon from './ReferenceIcon.vue'
import { yardPageArt } from './yardPageArt'
// 任务页:任务板、任务装备、访客、凭证兑换。委托内容不落库,只落每格状态。
import FindRedemption from './FindRedemption.vue'
import TaskGearStrip from './TaskGearStrip.vue'
import ProfessionGains from './ProfessionGains.vue'
import { ref } from 'vue'

const props = defineProps({
  abandonQuest: null,
  acceptQuest: null,
  blockQuest: null,
  bpToPercent: null,
  busy: null,
  claimQuest: null,
  claimVisitorRow: null,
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
})
defineEmits(['enhance', 'ascend', 'go'])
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
