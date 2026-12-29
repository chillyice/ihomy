<template>
  <div class="tt-kind-picker">
    <div class="tt-kinds">
      <button v-for="k in visible" :key="k" type="button" class="tt-btn" @click="emit('choose', k)">
        <span aria-hidden="true">{{ symbols[k] }}</span
        >{{ t(k) }}
      </button>
    </div>
    <button class="tt-link tt-wide" type="button" :aria-expanded="expanded" @click="expanded = !expanded">
      {{ t(expanded ? 'lessKinds' : 'moreKinds') }} <span aria-hidden="true">{{ expanded ? '▴' : '▾' }}</span>
    </button>
  </div>
</template>
<script setup>
import { computed, ref } from 'vue'
import { useTouchText } from './messages'
import { resources, dynamic, symbols } from './model'
const emit = defineEmits(['choose'])
const { t } = useTouchText()
const expanded = ref(false)
const common = ['RECIPE', 'VIDEO', 'MEDIA', 'ALBUM', 'BOOK', 'ITEM', 'TODAY_MEALS', 'MESSAGE']
const other = [...resources, ...dynamic].filter((k) => !common.includes(k))
const visible = computed(() => (expanded.value ? [...common, ...other] : common))
</script>
