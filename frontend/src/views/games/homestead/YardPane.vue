<template>
  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.yard.title') }}</span>
  </h2>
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
  <div v-for="group in groups" :key="group.key" class="hs-yard-section">
    <h3 class="section-label">{{ $t(group.title) }}</h3>
    <div class="hs-yard-grid">
      <article v-for="row in group.rows" :key="row.code" class="hs-tool hs-building" :class="{ 'is-maxed': row.maxed }">
        <div class="hs-tool-head">
          <PlaceArt v-if="placeArt[row.code]" :code="row.code" :size="30" />
          <span v-else class="hs-place-fallback" aria-hidden="true">{{ row.icon }}</span>
          <span class="hs-tool-name">{{ row.name }}</span>
          <b class="hs-tool-tier">{{ $t('games.homestead.yard.level', { n: row.level, max: row.maxLevel }) }}</b>
        </div>
        <i class="hs-steps"><b v-for="step in row.maxLevel" :key="step" :class="{ 'is-on': step <= row.level }"></b></i>
        <p v-if="row.effectText" class="hs-tool-effect">{{ row.effectText }}</p>
        <p v-if="row.unlockText" class="hs-tool-desc">{{ row.unlockText }}</p>
        <p v-if="row.scheduleText" class="hs-tool-desc">{{ row.scheduleText }}</p>
        <div v-if="row.phaseText" class="hs-tool-foot">
          <strong>{{ row.phaseText }}</strong>
          <span>{{ row.finishText }}</span>
        </div>
        <div v-else class="hs-tool-foot">
          <span class="hs-tool-cost">
            {{ row.costText }}
            <button v-for="m in row.materials" type="button" :key="m.item" class="hs-mini" @click="$emit('inspect', m.item)">
              {{ itemName(m.item) }} ×{{ m.qty }}
            </button>
            <em v-if="row.lackText">{{ $t('games.homestead.costLack', { list: row.lackText }) }}</em>
          </span>
          <button type="button" class="hs-mini is-main" :disabled="busy || !row.ok" @click="upgradeBuilding(row.code)">
            {{
              row.maxed
                ? $t('games.homestead.yard.maxed')
                : row.level > 0
                  ? $t('games.homestead.yard.upgrade')
                  : $t('games.homestead.yard.build')
            }}
          </button>
          <template v-if="row.alternate">
            <span class="hs-tool-cost">{{ row.alternate.text }}</span>
            <button type="button" class="hs-mini" :disabled="busy || !row.alternate.ok" @click="upgradeBuilding(row.code, true)">
              {{ $t('games.homestead.services.useFind', { name: row.alternate.name }) }}
            </button>
          </template>
        </div>
      </article>
    </div>
  </div>
</template>

<script setup>
// 场地页:各栋建筑(含第四轮专属场地与 1 级工坊摆件)的建造与升级。
import { computed, ref } from 'vue'
import { homesteadApi } from '@/api/index.js'
import PlaceArt from './PlaceArt.vue'
import { placeArt } from './placeArt'

defineEmits(['inspect'])
const props = defineProps({
  itemName: Function,
  buildingRows: null,
  busy: null,
  pane: null,
  upgradeBuilding: null,
})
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
/* 新场地还没有绘制图鉴位时退到 emoji 图标,避免卡片头空一块 */
.hs-place-fallback {
  display: inline-block;
  flex: none;
  width: 30px;
  font-size: 20px;
  line-height: 30px;
  text-align: center;
}
</style>
