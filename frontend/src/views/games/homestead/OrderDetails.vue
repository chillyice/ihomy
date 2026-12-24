<template>
  <div class="order-sheet order-details">
    <div class="line fine">
      <span>{{ t('cycle') }} · {{ duration(preview?.perMs || row.perMs) }}</span
      ><span>{{ t('xp') }} +{{ preview?.xp ?? row.xp }}</span>
    </div>
    <section v-if="row.inputs.length">
      <div class="line fine">
        <b>{{ t('materials') }}</b
        ><span>{{ t(count ? 'stock' : 'unitStock') }}</span>
      </div>
      <button v-for="need in row.inputs" :key="need.item" class="line material" @click="emit('inspect', need.item)">
        <span><MaterialIcon :code="need.item" /> {{ need.name || need.item }} × {{ need.qty }}</span>
        <b :class="{ short: need.have < need.qty * estimateCount }">{{ need.have }} / {{ need.qty * estimateCount }} ›</b>
      </button>
    </section>
    <section>
      <b class="fine">{{ row.zone || row.gatherAll ? t('possible') : t('output') }}</b>
      <div class="line" v-for="out in row.outputs" :key="out.item">
        <button type="button" class="yield" @click="emit('inspect', out.item)"><MaterialIcon :code="out.item" /> {{ out.name }} ›</button
        ><b>× {{ quantity(out) }}</b>
      </div>
    </section>
    <slot />
    <div class="line counter">
      <span>{{ t('runs') }}</span
      ><button :disabled="!count" @click="count = count > 1 ? count - 1 : 0">−</button>
      <input
        type="number"
        min="1"
        max="9999"
        step="1"
        :aria-label="t('runs')"
        placeholder="∞"
        :title="t('endless')"
        :value="count || ''"
        @input="setCount($event.target)"
      />
      <button :disabled="count >= 9999" @click="count++">＋</button>
      <button :disabled="!cap" @click="count = plan ? cap : 10">{{ plan ? t('max', { n: cap }) : t('ten') }}</button>
    </div>
    <p v-if="(row.tagText || count > cap) && !admission.check" class="short">{{ row.tagText || t('notEnough') }}</p>
    <p v-if="!count" class="fine">{{ t('endless') }}</p>
    <div class="estimate">
      <div class="line">
        <span>{{ t(count ? 'estimate' : 'cycle') }} · {{ duration(estimate.estimatedMs) }}</span
        ><b>{{ t('xp') }} +{{ (preview?.xp ?? row.xp) * estimateCount }}</b>
      </div>
      <div v-for="o in estimate.outputs" :key="o.item">{{ o.name }} × {{ quantity(o) }}</div>
    </div>
  </div>
</template>
<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import MaterialIcon from './MaterialIcon.vue'
import { quantity, capFor } from './sceneWork'
import { orderMessages } from './orderMessages'
import { batchEstimate, queueAdmission } from '@/utils/games/homesteadPlan'
const { t } = useI18n({ useScope: 'local', messages: orderMessages })
const props = defineProps({ row: Object, preview: Object, plan: Object, duration: Function })
const emit = defineEmits(['inspect'])
const count = defineModel({ type: Number, required: true })
const estimateCount = computed(() => count.value || 1)
const cap = computed(() => capFor(props.plan))
const admission = computed(() => queueAdmission(props.row.state, count.value, props.plan?.atTail))
const estimate = computed(() => batchEstimate(props.row, estimateCount.value, props.preview))
function setCount(input) {
  count.value = input.value === '' ? 0 : Math.max(1, Math.min(9999, Math.trunc(Number(input.value)) || 1))
  input.value = count.value || ''
}
</script>
<style scoped src="./sceneWork.css"></style>
<style scoped>
.order-sheet.order-details {
  position: static;
  transform: none;
  width: 100%;
  max-height: none;
  overflow: visible;
  padding: 0;
  border: 0;
  background: none;
  box-shadow: none;
  overflow-wrap: anywhere;
}
.order-sheet .counter {
  flex-wrap: wrap;
  gap: 4px;
}
.order-sheet .yield {
  display: flex;
  align-items: center;
  gap: 6px;
  border: 0;
  background: none;
  font: inherit;
  padding: 0;
}
</style>
