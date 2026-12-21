<template>
  <article class="hs-tool hs-building" :class="{ 'is-maxed': row.maxed }">
    <div class="hs-tool-head">
      <span class="hs-tool-name"><ReferenceIcon :code="row.code" :size="24" />{{ row.name }}</span>
      <b class="hs-tool-tier">{{ $t('games.homestead.yard.level', { n: row.level, max: row.maxLevel }) }}</b>
    </div>
    <i class="hs-steps"><b v-for="step in row.maxLevel" :key="step" :class="{ 'is-on': step <= row.level }"></b></i>
    <p v-if="row.effectText" class="hs-tool-effect">{{ row.effectText }}</p>
    <p v-if="row.unlockText" class="hs-tool-desc">{{ row.unlockText }}</p>
    <p v-if="row.scheduleText" class="hs-tool-desc">{{ row.scheduleText }}</p>
    <WorkProgress v-if="row.timer" :timer="row.timer" :label="row.name" />
    <div v-if="row.phaseText" class="hs-tool-foot">
      <strong>{{ row.phaseText }}</strong>
      <span>{{ row.finishText }}</span>
    </div>
    <div v-else class="hs-tool-foot">
      <span class="hs-tool-cost">
        {{ row.costText }}
        <button
          v-for="m in row.materials"
          type="button"
          :key="m.item"
          class="hs-mini"
          :data-hs-item="m.item"
          @click="$emit('inspect', m.item)"
        >
          <ReferenceIcon :code="m.item" :size="18" />{{ itemName(m.item) }} ×{{ m.qty }}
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
</template>

<script setup>
import ReferenceIcon from './ReferenceIcon.vue'
import WorkProgress from './WorkProgress.vue'

defineProps({ row: Object, itemName: Function, busy: Boolean, upgradeBuilding: Function })
defineEmits(['inspect'])
</script>

<style scoped>
.hs-tool-foot {
  flex-wrap: wrap;
}
.hs-tool-cost {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.hs-tool-cost em {
  flex-basis: 100%;
}
.illustrated.hs-building {
  border: 0;
  background: none;
  padding: 0;
  gap: 6px;
  justify-content: center;
  min-width: 0;
}
.illustrated .hs-tool-name {
  font-size: 17px;
}
.illustrated .hs-tool-tier,
.illustrated .hs-tool-desc,
.illustrated .hs-tool-cost,
.illustrated .hs-tool-effect {
  font-size: 13px;
}
.illustrated .hs-tool-desc {
  color: var(--color-text-secondary);
}
.illustrated .hs-tool-foot {
  gap: 8px;
  font-size: 13px;
}
.illustrated .hs-tool-foot > .hs-mini {
  min-height: 34px;
  padding-inline: 16px;
  font-size: 13px;
}
.illustrated .hs-tool-cost {
  flex: 1 1 60%;
}
.illustrated .hs-steps {
  max-width: 230px;
}
</style>
