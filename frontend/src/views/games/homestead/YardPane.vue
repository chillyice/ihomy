<template>
  <PageHead :art="yardPageArt.YARD" :title="$t('games.homestead.tabYard')" :desc="$t('games.homestead.pageDesc.YARD')" />
  <YardScroll
    v-if="!textMode"
    v-bind="{ groups, buildingRows, busy, itemName, upgradeBuilding, initialCode, inventory }"
    @inspect="$emit('inspect', $event)"
    @supply="(item, goal) => $emit('supply', item, goal)"
  />
  <template v-else>
    <div v-for="group in groups" :key="group.key" class="hs-yard-section">
      <h3 class="section-label">{{ $t(group.title) }}</h3>
      <div class="hs-yard-grid">
        <YardBuild
          v-for="row in group.rows"
          :key="row.code"
          v-bind="{ row, busy, itemName, upgradeBuilding }"
          @inspect="$emit('inspect', $event)"
        />
      </div>
    </div>
  </template>
  <section class="hs-yard-visitor">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.quest.visitor') }}</span>
      <em>{{ $t('games.homestead.quest.visitorHint', { min: visitor.min, max: visitor.max }) }}</em>
    </h2>
    <div class="hs-visitor">
      <span v-for="gift in visitor.gift" :key="gift.item" class="hs-visitor-item" :data-hs-item="gift.item">
        <ReferenceIcon :code="gift.item" />{{ itemName(gift.item) }} ×{{ gift.qty }}
      </span>
      <button type="button" class="hs-mini is-main" :disabled="busy || visitor.claimed" @click="claimVisitor">
        {{ visitor.claimed ? $t('games.homestead.quest.visitorClaimed') : $t('games.homestead.quest.visitorClaim') }}
      </button>
    </div>
  </section>
  <details class="hs-inspector" @toggle="loadRanking">
    <summary>{{ $t('games.homestead.ranking.title') }}</summary>
    <p v-if="loading" role="status">{{ $t('common.loading') }}</p>
    <p v-else-if="failed">{{ $t('games.homestead.ranking.failed') }}</p>
    <ol v-else-if="ranking.length">
      <li v-for="row in ranking" :key="row.userId" :value="row.rank">
        {{ row.name }} · {{ $t('games.homestead.professions.combatLevel', { n: row.combatLevel }) }}
      </li>
    </ol>
    <p v-else>{{ $t('games.homestead.ranking.empty') }}</p>
  </details>
</template>

<script setup>
// 场地页:各栋建筑(含第四轮专属场地与 1 级工坊摆件)的建造与升级。
import { computed, ref } from 'vue'
import PageHead from './PageHead.vue'
import { yardPageArt } from './yardPageArt'
import { homesteadApi } from '@/api'
import YardBuild from './YardBuild.vue'
import YardScroll from './YardScroll.vue'
import ReferenceIcon from './ReferenceIcon.vue'

defineEmits(['inspect', 'supply'])
const props = defineProps({
  itemName: Function,
  buildingRows: null,
  busy: null,
  textMode: Boolean,
  initialCode: String,
  inventory: Object,
  upgradeBuilding: null,
  questInfo: Object,
  claimVisitorRow: Function,
})
const visitor = computed(() => props.questInfo?.visitor || { min: 1, max: 3, claimed: true, gift: [] })
const claimVisitor = () => props.claimVisitorRow?.()
/** 按 group 分两段:可升级场地在前,1 级工坊摆件在后 */
const groups = computed(() => {
  const rows = props.buildingRows || []
  return [
    { key: 'YARD', title: 'games.homestead.yard.sites', rows: rows.filter((row) => (row.group || 'YARD') !== 'DECOR') },
    { key: 'DECOR', title: 'games.homestead.yard.decor', rows: rows.filter((row) => row.group === 'DECOR') },
  ].filter((group) => group.rows.length)
})
const ranking = ref([])
const loading = ref(false)
const failed = ref(false)
async function loadRanking(event) {
  if (!event.currentTarget.open || loading.value) return
  loading.value = true
  failed.value = false
  try {
    const result = await homesteadApi.ranking()
    ranking.value = [...(result.ranking || [])]
    if (result.me && !ranking.value.some((row) => row.userId === result.me.userId)) ranking.value.push(result.me)
  } catch {
    failed.value = true
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
/* 场地页按 group 分「技能场地 / 工坊摆件」两段 */
.hs-yard-section + .hs-yard-section {
  margin-top: 20px;
}
.hs-yard-section .section-label {
  margin-bottom: 10px;
}
.hs-yard-visitor {
  margin: 4px 0 14px;
}
.hs-yard-visitor .hs-pane-title {
  margin-bottom: 6px;
}
</style>
