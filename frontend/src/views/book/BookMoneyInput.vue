<template>
  <div class="book-money">
    <el-input
      v-model="value"
      inputmode="decimal"
      autocomplete="off"
      placeholder="0.00"
      :aria-label="label"
      @keydown.up="stepKey($event, higher)"
      @keydown.down="stepKey($event, lower)"
    >
      <template v-if="!signed" #prepend>
        <el-button :icon="Minus" :aria-label="$t('book.decreaseAmount', { step })" :disabled="lower == null" @click="value = lower" />
      </template>
      <template #append>
        <el-button v-if="signed" :aria-label="$t('book.toggleBalanceSign')" :disabled="opposite == null" @click="value = opposite"
          >±</el-button
        >
        <el-button
          v-else
          :icon="Plus"
          :aria-label="$t('book.increaseAmount', { step })"
          :disabled="higher == null"
          @click="value = higher"
        />
      </template>
    </el-input>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { Minus, Plus } from '@element-plus/icons-vue'
import { stepBookAmount, toggleBalanceSign } from '@/utils/bookMoney'

const value = defineModel({ type: [Number, String] })
const props = defineProps({
  label: { type: String, required: true },
  step: { type: Number, default: 10 },
  signed: Boolean,
})
const lower = computed(() => stepBookAmount(value.value, -props.step))
const higher = computed(() => stepBookAmount(value.value, props.step))
const opposite = computed(() => toggleBalanceSign(value.value))

function stepKey(event, next) {
  if (props.signed || next == null || event.isComposing || event.altKey || event.ctrlKey || event.metaKey) return
  event.preventDefault()
  value.value = next
}
</script>

<style scoped>
.book-money {
  width: 100%;
  min-width: 0;
}
.book-money :deep(input) {
  text-align: center;
  font-variant-numeric: tabular-nums;
}
.book-money :deep(.el-input-group__append),
.book-money :deep(.el-input-group__prepend) {
  padding: 0;
}
.book-money :deep(.el-button) {
  margin: 0;
  padding: 0;
  min-width: 36px;
  color: var(--color-text-secondary);
}
@media (max-width: 768px) {
  .book-money :deep(.el-button) {
    min-width: 44px;
    min-height: 44px;
  }
}
</style>
