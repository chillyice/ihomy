<template>
  <PageHead :art="yardPageArt.YARD" :title="$t('games.homestead.tabYard')" :desc="$t('games.homestead.pageDesc.YARD')">
    <button class="hs-mini" type="button" @click="$emit('apprentices')">{{ $t('games.homestead.tabApprentice') }} ↗</button>
  </PageHead>
  <YardScroll
    v-if="!textMode"
    v-bind="{
      groups,
      buildingRows,
      busy,
      itemName,
      upgradeBuilding,
      hireWorker,
      investBuilding,
      coins,
      initialCode,
      inventory,
    }"
    @enter="$emit('enter', $event)"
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
          v-bind="{
            row,
            inventory,
            busy,
            itemName,
            upgradeBuilding,
            hireWorker,
            investBuilding,
            coins,
          }"
          @inspect="$emit('inspect', $event)"
        />
      </div>
    </div>
  </template>
</template>

<script setup>
// 场地页:各栋建筑(含第四轮专属场地与 1 级工坊摆件)的建造与升级。
import { computed } from 'vue'
import PageHead from './PageHead.vue'
import { yardPageArt } from './yardPageArt'
import YardBuild from './YardBuild.vue'
import YardScroll from './YardScroll.vue'

defineEmits(['enter', 'inspect', 'supply', 'apprentices'])
const props = defineProps({
  itemName: Function,
  buildingRows: null,
  busy: null,
  textMode: Boolean,
  initialCode: String,
  inventory: Object,
  upgradeBuilding: Function,
  hireWorker: Function,
  investBuilding: Function,
  coins: Number,
})
/** 按 group 分两段:可升级场地在前,1 级工坊摆件在后 */
const groups = computed(() => {
  const rows = (props.buildingRows || []).slice().sort((a, b) => Number(b.code === 'ACADEMY') - Number(a.code === 'ACADEMY'))
  return [
    { key: 'YARD', title: 'games.homestead.yard.sites', rows: rows.filter((row) => (row.group || 'YARD') !== 'DECOR') },
    { key: 'DECOR', title: 'games.homestead.yard.decor', rows: rows.filter((row) => row.group === 'DECOR') },
  ].filter((group) => group.rows.length)
})
</script>

<style scoped>
/* 场地页按 group 分「技能场地 / 工坊摆件」两段 */
.hs-yard-section + .hs-yard-section {
  margin-top: 20px;
}
.hs-yard-section .section-label {
  margin-bottom: 10px;
}
</style>
