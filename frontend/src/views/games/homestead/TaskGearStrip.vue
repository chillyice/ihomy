<template>
  <div class="hs-taskgear">
    <div v-for="row in taskGearRows" :key="row.slot" class="hs-taskgear-slot">
      <b>{{ row.slotName }}</b>
      <span v-if="!row.worn" class="hs-taskgear-empty">{{ $t('games.homestead.quest.noGear') }}</span>
      <button
        v-for="gear in [row.worn, ...row.owned].filter(Boolean)"
        :key="gear.id"
        type="button"
        class="hs-mini"
        :data-hs-item="gear.code"
        aria-haspopup="dialog"
        @click="$emit('inspect', gear)"
      >
        <GearIcon :code="gear.code" /> {{ gear.name }}<template v-if="gear.enhance"> +{{ gear.enhance }}</template>
        <template v-if="gear.qualityText"> · {{ gear.qualityText }}</template>
        <template v-if="gear === row.worn"> · {{ $t('games.homestead.gear.worn') }}</template>
      </button>
    </div>
  </div>
</template>
<script setup>
import GearIcon from './GearIcon.vue'
defineProps({ taskGearRows: Array })
defineEmits(['inspect'])
</script>
