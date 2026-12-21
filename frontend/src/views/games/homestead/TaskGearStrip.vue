<template>
  <div class="hs-taskgear">
    <div v-for="row in taskGearRows" :key="row.slot" class="hs-taskgear-slot">
      <b>{{ row.slotName }}</b>
      <template v-if="row.worn">
        <span class="hs-taskgear-worn" :data-hs-item="row.worn.code">
          <GearIcon :code="row.worn.code" /> {{ row.worn.name }}
          <em v-if="row.worn.qualityText">· {{ row.worn.qualityText }}</em>
          +{{ row.worn.enhance }}
        </span>
        <button type="button" class="hs-mini" :disabled="busy" @click="unwearTaskGear(row)">
          {{ $t('games.homestead.quest.unwear') }}
        </button>
        <button type="button" class="hs-mini" :disabled="busy" @click="$emit('enhance', row.worn.id)">
          {{ $t('games.homestead.gear.enhance') }}
        </button>
        <button v-if="row.worn.canAscend" type="button" class="hs-mini" :disabled="busy" @click="$emit('ascend', row.worn.id)">
          {{ $t('games.homestead.enhance.ascendTask') }}
        </button>
      </template>
      <template v-else>
        <span class="hs-taskgear-empty">{{ $t('games.homestead.quest.noGear') }}</span>
      </template>
      <span v-for="gear in row.owned" :key="gear.id" class="hs-taskgear-own">
        <button type="button" class="hs-mini" :disabled="busy" :data-hs-item="gear.code" @click="wearTaskGear(gear.id)">
          <GearIcon :code="gear.code" /> {{ gear.name }}<template v-if="gear.qualityText"> · {{ gear.qualityText }}</template> +{{
            gear.enhance
          }}
        </button>
        <button type="button" class="hs-mini" :disabled="busy" @click="$emit('enhance', gear.id)">
          {{ $t('games.homestead.gear.enhance') }}
        </button>
        <button v-if="gear.canAscend" type="button" class="hs-mini" :disabled="busy" @click="$emit('ascend', gear.id)">
          {{ $t('games.homestead.enhance.ascendTask') }}
        </button>
      </span>
    </div>
  </div>
</template>

<script setup>
import GearIcon from './GearIcon.vue'
// 任务装备三格:显示品质与强化,可穿脱、去强化、升阶;战力与套装仍按主线 12 格算。
defineProps({
  busy: null,
  slotName: null,
  taskGearRows: null,
  unwearTaskGear: null,
  wearTaskGear: null,
})
defineEmits(['enhance', 'ascend'])
</script>
