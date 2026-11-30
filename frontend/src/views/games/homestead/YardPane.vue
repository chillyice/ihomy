<template>
  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.yard.title') }}</span>
    <em>{{ $t('games.homestead.yard.hint') }}</em>
  </h2>
  <div class="hs-yard-grid">
    <article v-for="row in buildingRows" :key="row.code" class="hs-tool hs-building" :class="{ 'is-maxed': row.maxed }">
      <div class="hs-tool-head">
        <span class="hs-tool-icon" aria-hidden="true">{{ row.icon }}</span>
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
</template>

<script setup>
// 场地页:21 栋建筑的建造与升级。

defineEmits(['inspect'])
defineProps({
  itemName: Function,
  buildingRows: null,
  busy: null,
  pane: null,
  upgradeBuilding: null,
})
</script>
