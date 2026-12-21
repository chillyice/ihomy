<template>
  <div class="hs-qty-panel">
    <label
      >{{ $t('games.homestead.services.redeemLabel') }} <ReferenceIcon :code="target" :data-hs-item="target" /><select
        v-model="target"
        :disabled="busy"
      >
        <option v-for="material in item.redeemTargets" :key="material.code" :value="material.code">{{ material.name }}</option>
      </select>
    </label>
    <p v-if="serviceEtaText" class="hs-item-buff">
      {{ $t('games.homestead.serviceJob.etaHint', { eta: serviceEtaText('REDEEM', 1, 1) }) }}
    </p>
    <button class="hs-mini" type="button" :disabled="busy || !target" @click="$emit('redeem', item.code, target)">
      {{ $t('games.homestead.services.redeemOne') }}
    </button>
    <button class="hs-mini" type="button" :disabled="busy || queueFull || !target" @click="$emit('redeem', item.code, target, true)">
      {{ $t('games.homestead.queue.add') }}
    </button>
  </div>
</template>
<script setup>
import ReferenceIcon from './ReferenceIcon.vue'
import { ref, watch } from 'vue'
const props = defineProps({ item: { type: Object, required: true }, busy: Boolean, queueFull: Boolean, serviceEtaText: Function })
defineEmits(['redeem'])
const target = ref('')
watch(
  () => props.item.code,
  () => {
    target.value = props.item.redeemTargets[0]?.code || ''
  },
  { immediate: true },
)
</script>
