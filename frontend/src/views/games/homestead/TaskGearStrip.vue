<template>
  <div class="hs-taskgear">
    <div v-for="row in taskGearRows" :key="row.slot" class="hs-taskgear-slot">
      <b>{{ row.slotName }}</b>
      <template v-if="row.worn">
        <span class="hs-taskgear-worn">{{ row.worn.name }} +{{ row.worn.enhance }}</span>
        <button type="button" class="hs-mini" :disabled="busy" @click="unwearTaskGear(row)">
          {{ $t('games.homestead.quest.unwear') }}
        </button>
      </template>
      <template v-else>
        <span class="hs-taskgear-empty">{{ $t('games.homestead.quest.noGear') }}</span>
        <button v-for="gear in row.owned" :key="gear.id" type="button" class="hs-mini" :disabled="busy" @click="wearTaskGear(gear.id)">
          {{ gear.name }} +{{ gear.enhance }}
        </button>
      </template>
    </div>
  </div>
</template>

<script setup>
// 任务装备三格:只显示/穿脱,不参与战力与套装;任务页与右栏共用。
defineProps({
  busy: null,
  slotName: null,
  taskGearRows: null,
  unwearTaskGear: null,
  wearTaskGear: null,
})
</script>
