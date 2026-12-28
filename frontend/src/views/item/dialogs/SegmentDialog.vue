<template>
  <el-dialog v-model="open" append-to-body class="dialog-sm" :title="$t('windowTools.segment')">
    <el-form label-position="top" @submit.prevent="submit">
      <el-form-item :label="$t('windowTools.measureLength') + ' (m)'">
        <el-input-number v-model="length" :min="0.001" :max="1000" :precision="3" :step="0.1" controls-position="right" />
      </el-form-item>
      <el-form-item :label="$t('windowTools.bearing')">
        <div class="directions">
          <button
            type="button"
            v-for="(key, i) in ['right', 'down', 'left', 'up']"
            :key="key"
            :aria-pressed="angle === i * 90"
            @click="angle = i * 90"
          >
            <svg width="20" height="20" viewBox="0 0 24 24" :style="{ transform: 'rotate(' + 90 * i + 'deg)' }" aria-hidden="true">
              <path d="M3 12H20m-7-7 7 7-7 7" fill="none" stroke="currentColor" stroke-width="2" /></svg
            >{{ $t('windowTools.' + key) }}
          </button>
        </div>
      </el-form-item>
      <el-form-item :label="$t('windowTools.customAngle') + ' (°)'">
        <el-input-number v-model="angle" :min="-360" :max="360" :precision="2" controls-position="right" />
        <small>{{ $t('windowTools.angleTip') }}</small>
      </el-form-item>
    </el-form>
    <template #footer
      ><el-button @click="open = false">{{ $t('common.cancel') }}</el-button
      ><el-button type="primary" :disabled="!valid" @click="submit">{{ $t('windowTools.addPoint') }}</el-button></template
    >
  </el-dialog>
</template>
<script setup>
import { computed, ref } from 'vue'
const open = defineModel({ type: Boolean })
const emit = defineEmits(['add'])
const length = ref(3),
  angle = ref(0)
const valid = computed(() => Number.isFinite(angle.value) && Number.isFinite(length.value) && length.value > 0)
function submit() {
  if (!valid.value) return
  emit('add', length.value, angle.value)
  open.value = false
}
</script>
<style scoped>
.directions {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  width: 100%;
}
button {
  color: var(--color-text);
  background: var(--color-card-2);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  flex: 1;
  min-height: 44px;
  display: grid;
  align-content: center;
  justify-items: center;
  padding: 8px;
  cursor: pointer;
}
button[aria-pressed='true'] {
  border-color: currentColor;
  color: var(--color-brand);
  background: rgba(var(--color-brand-rgb), 0.1);
}
small {
  color: var(--color-text-secondary);
  margin-inline-start: 8px;
}
</style>
