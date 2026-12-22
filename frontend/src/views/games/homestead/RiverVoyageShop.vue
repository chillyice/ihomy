<template>
  <section class="shop">
    <header>
      <svg viewBox="0 0 56 52" aria-hidden="true">
        <path
          d="M22 46Q3 31 3 19Q3 12 10 12Q12 6 19 7Q28 -1 37 7Q44 6 46 12Q53 12 53 19Q53 31 34 46L34 49H22Z"
          fill="#edc47a"
          stroke="#966035"
          stroke-width="2"
        />
        <path
          d="M10 13L24 42 19 8 27 42 28 5 29 42 37 8 32 42 46 13M21 45H35"
          fill="none"
          stroke="#ae7442"
          stroke-width="1.7"
          stroke-linecap="round"
        />
      </svg>
      <div>
        <strong class="hs-token" data-hs-item="SHELLS">{{ t('balance', { n: shop.shells }) }}</strong>
        <p>{{ t('source') }}</p>
      </div>
      <button type="button" class="hs-mini" @click="$emit('sail')">{{ t('go') }} ↗</button>
    </header>
    <nav>
      <button
        v-for="key in sections"
        :key="key"
        type="button"
        class="hs-mini"
        :class="{ 'is-main': section === key }"
        :aria-pressed="section === key"
        @click="section = key"
      >
        {{ sectionLabel(key) }}
        <small v-if="key === 'stamps'">{{ collectedCount }}/{{ stampTotal }}</small>
      </button>
    </nav>
    <template v-if="section === 'train'">
      <small>{{ t('permanent') }}</small>
      <div class="offers">
        <article v-for="offer in shop.offers" :key="offer.code">
          <div class="line">
            <strong>{{ t(offer.code + '.name') }}</strong
            ><span>{{ offer.rank }} / {{ offer.max }}</span>
          </div>
          <div class="marks" aria-hidden="true"><i v-for="n in offer.max" :key="n" :class="{ active: n <= offer.rank }"></i></div>
          <p>{{ t(offer.code + '.effect') }}</p>
          <div class="line">
            <b
              >{{ offer.rank * offer.amount }} <span v-if="offer.price"> → {{ (offer.rank + 1) * offer.amount }}</span></b
            >
            <button
              type="button"
              class="hs-mini"
              :class="{ 'is-main': offer.price && shop.shells >= offer.price }"
              :disabled="busy || !offer.price || shop.shells < offer.price"
              :aria-label="t(offer.code + '.name') + ' · ' + price(offer)"
              data-hs-item="SHELLS"
              @click="$emit('act', { action: 'FERRY_TRAIN', target: offer.code })"
            >
              {{ price(offer) }}
            </button>
          </div>
        </article>
      </div>
    </template>
    <template v-else-if="section === 'trade'">
      <template v-for="kind in ['trades', 'materials']" :key="kind">
        <div>
          <strong>{{ t(kind) }}</strong>
          <p>{{ t(kind + 'Hint') }}</p>
        </div>
        <div v-if="shop[kind]?.length" class="offers trades">
          <article v-for="row in shop[kind]" :key="row.code" :data-hs-item="row.code">
            <div class="line">
              <strong>{{ kind === 'trades' ? t(row.code) : itemName(row.code) }} ×{{ row.amount }}</strong>
              <small v-if="row.remaining >= 0">{{ t('left', { n: row.remaining }) }}</small>
            </div>
            <button
              type="button"
              class="hs-mini"
              :class="{ 'is-main': shop.shells >= row.price && row.remaining !== 0 }"
              :disabled="busy || shop.shells < row.price || row.remaining === 0"
              data-hs-item="SHELLS"
              @click="$emit('act', { action: 'FERRY_EXCHANGE', target: row.code })"
            >
              {{ t('redeem', { n: row.price }) }}
            </button>
          </article>
        </div>
      </template>
    </template>
    <template v-else-if="section === 'stamps'">
      <p>{{ riverLabel('pages', { n: pages }) }} · {{ riverLabel('oneStamp') }}</p>
      <div class="stamps">
        <article
          v-for="(seal, index) in seals"
          :key="seal.skill"
          ref="sealPanels"
          :data-skill="seal.skill"
          tabindex="-1"
          :class="{ active: seal.active }"
        >
          <div class="row">
            <span
              v-if="!textMode"
              class="seal"
              aria-hidden="true"
              :style="{ backgroundPosition: (index % 3) * 50 + '% ' + Math.floor(index / 3) * 100 + '%' }"
            ></span>
            <div>
              <strong>{{ local(seal) }}</strong>
              <p>{{ riverLabel(seal.kind) }} · {{ riverLabel(seal.effect) }} +{{ seal.bp / 100 }}%</p>
            </div>
          </div>
          <button v-if="!seal.site.level" type="button" class="hs-mini" @click="$emit('restore', seal.skill)">
            {{ riverLabel('needPlace', { place: local(seal.site) }) }} ↗
          </button>
          <button v-else-if="seal.pages > pages" type="button" class="hs-mini" @click="$emit('sail')">
            {{ riverLabel('needPages', { n: seal.pages }) }} ↗
          </button>
          <button
            v-else
            type="button"
            class="hs-mini"
            :class="{ 'is-main': seal.active }"
            :disabled="busy || seal.active || (!seal.owned && tickets < seal.price)"
            :data-hs-item="seal.owned ? undefined : 'TICKETS'"
            @click="$emit('act', { action: 'FERRY_STAMP', target: seal.skill })"
          >
            {{ riverLabel(seal.active ? 'active' : seal.owned ? 'use' : 'unlockStamp')
            }}<template v-if="!seal.owned"> · {{ riverLabel('tokens', { n: seal.price }) }}</template>
          </button>
        </article>
      </div>
    </template>
  </section>
</template>
<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
const props = defineProps({
  shop: Object,
  seals: { type: Array, default: () => [] },
  pages: { type: Number, default: 0 },
  tickets: { type: Number, default: 0 },
  collectedCount: { type: Number, default: 0 },
  stampTotal: { type: Number, default: 0 },
  showStamps: Boolean,
  textMode: Boolean,
  busy: Boolean,
  itemName: Function,
})
defineEmits(['sail', 'act', 'restore'])
const section = ref('train')
const sections = computed(() => ['train', 'trade', ...(props.showStamps ? ['stamps'] : [])])
const sealPanels = ref([])
watch(
  () => props.showStamps,
  (shown) => {
    if (!shown && section.value === 'stamps') section.value = 'train'
  },
)
const { t, locale } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      balance: '持有 {n} 枚渡贝',
      source: '行舟开宝箱或抵达终点时有机会获得渡贝。高阶航线能带回更多。',
      go: '去行舟',
      buy: '{n} 渡贝升级',
      max: '已满级',
      permanent: '升级永久保留，从下次启航起对所有航线生效。每局仍从 1 级、空装备开始。',
      train: '升级',
      trade: '补给与素材',
      trades: '驿站补给',
      tradesHint: '每新停靠一处驿站，三种补给各多一次兑换机会。补给送到船上，本局结束后清空。',
      materials: '航线专属素材',
      materialsHint: '完成对应航线的委托并抵达终点后，可反复兑换。素材存入小院仓库。',
      redeem: '{n} 渡贝兑换',
      left: '可换 {n} 次',
      TONICS: '伤药',
      BOMBS: '火雷',
      COINS: '舟钱',
      CAMP: { name: '安寝', effect: '提高驿站疗伤的恢复量' },
      FORGE: { name: '修造', effect: '强化短刃或护甲时节省舟钱' },
      BOUNTY: { name: '追赏', effect: '获胜后额外获得舟钱' },
      SALVAGE: { name: '探宝', effect: '打开宝箱额外获得舟钱' },
      MOOR: { name: '通商', effect: '首次停靠每处驿站额外获得舟钱' },
      SCOUT: { name: '养息', effect: '完成加工后额外回复气血' },
      POWDER: { name: '精火', effect: '用火雷开路时少耗气血' },
      HEALTH: { name: '强身', effect: '提高初始气血和气血上限' },
      GUARD: { name: '御敌', effect: '减少每场战斗受到的伤害' },
      LABOR: { name: '巧作', effect: '减少采集和工作失败消耗的气血' },
      TONIC: { name: '调息', effect: '提高每份伤药的恢复量' },
      LEARNING: { name: '识途', effect: '每探索 5 格额外获得经验' },
    },
    en: {
      balance: '{n} shells',
      source: 'Earn shells from chests and arrivals. Higher routes offer more.',
      go: 'Go sailing',
      buy: 'Upgrade · {n} shells',
      max: 'Max level',
      permanent: 'Upgrades are permanent on all routes starting next voyage. Each run still starts at level 1 with no equipment.',
      train: 'Upgrades',
      trade: 'Supplies & materials',
      trades: 'Inn provisions',
      tradesHint: 'Each new inn grants one purchase of each provision. Supplies last until this voyage ends.',
      materials: 'Route materials',
      materialsHint: 'Complete an errand and reach the destination to unlock repeat purchases for your yard.',
      redeem: 'Exchange · {n} shells',
      left: '{n} left',
      TONICS: 'Tonic',
      BOMBS: 'Bomb',
      COINS: 'Coins',
      CAMP: { name: 'Rest', effect: 'Extra HP when healing at inns' },
      FORGE: { name: 'Smithing', effect: 'Coins saved on blade or armor upgrades' },
      BOUNTY: { name: 'Bounty', effect: 'Extra coins for winning a fight' },
      SALVAGE: { name: 'Salvage', effect: 'Extra coins per chest' },
      MOOR: { name: 'Commerce', effect: 'Extra coins on first mooring at each inn' },
      SCOUT: { name: 'Respite', effect: 'Extra HP for completing workshop orders' },
      POWDER: { name: 'Powder', effect: 'HP saved when blasting a passage' },
      HEALTH: { name: 'Vigor', effect: 'Extra initial and maximum HP' },
      GUARD: { name: 'Guard', effect: 'Damage prevented per fight' },
      LABOR: { name: 'Handiwork', effect: 'HP saved when gathering or failing a job' },
      TONIC: { name: 'Recovery', effect: 'Extra HP restored per tonic' },
      LEARNING: { name: 'Navigation', effect: 'Extra XP per 5 cells explored' },
    },
  },
})
const { t: riverText } = useI18n({ useScope: 'global' })
const riverLabel = (key, params) => riverText('games.homestead.river.' + key, params || {})
const sectionLabel = (key) => (key === 'stamps' ? riverLabel('stamps') : t(key))
const local = (row, key = 'name') => (locale.value.startsWith('en') && row[key + 'En']) || row[key]
const price = (offer) => (offer.price ? t('buy', { n: offer.price }) : t('max'))
async function open(target = 'train', skill = '') {
  section.value = sections.value.includes(target) ? target : 'train'
  await nextTick()
  if (section.value !== 'stamps') return
  const panel = sealPanels.value.find((row) => row.dataset.skill === skill) || sealPanels.value[0]
  panel?.focus({ preventScroll: true })
  panel?.scrollIntoView({ block: 'nearest' })
}
defineExpose({ open })
</script>
<style scoped>
.shop {
  display: grid;
  gap: 14px;
  container-type: inline-size;
}
header,
article {
  background: var(--hs-paper);
  border: 1px solid var(--hs-line);
  border-radius: var(--hs-radius);
  padding: 16px;
}
nav,
header,
.row,
.line {
  display: flex;
  align-items: center;
  gap: 8px 14px;
  flex-wrap: wrap;
}
header {
  background: var(--hs-grain), var(--hs-wood);
}
header > div {
  flex: 1 1 180px;
}
header svg {
  width: 45px;
}
strong,
b {
  color: var(--hs-wood-ink);
  font-size: 16px;
}
header strong {
  font-size: 19px;
}
p,
small {
  font-size: 13px;
  color: var(--color-text-secondary);
  margin: 0;
  line-height: 1.55;
}
.offers {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}
article {
  display: grid;
  align-content: space-between;
  gap: 12px;
}
.stamps {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(240px, 100%), 1fr));
  gap: 10px;
}
.stamps article.active {
  border-color: var(--color-brand);
  box-shadow: var(--hs-lift);
}
.stamps article.active .hs-mini {
  opacity: 1;
}
.seal {
  width: 76px;
  height: 76px;
  background: url('@/assets/games/homestead/river-seals.webp') no-repeat;
  background-size: 300% 200%;
  border: 1px solid var(--hs-line);
  border-radius: 12px;
}
.stamps p {
  font-size: 12px;
}
.trades {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}
@container (max-width: 990px) {
  .offers:not(.trades) {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
@container (max-width: 740px) {
  .offers,
  .offers:not(.trades) {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@container (max-width: 500px) {
  .offers,
  .offers:not(.trades) {
    grid-template-columns: minmax(0, 1fr);
  }
}
.line {
  justify-content: space-between;
}
.marks {
  display: flex;
  gap: 4px;
}
.marks i {
  flex: 1;
  height: 6px;
  border-radius: 4px;
  background: var(--hs-line);
}
.marks .active {
  background: var(--color-brand);
}
</style>
