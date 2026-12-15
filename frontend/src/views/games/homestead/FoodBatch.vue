<template>
  <section class="hs-inspector">
    <label class="hs-recipe-line">
      {{ $t('games.homestead.remake.batch') }}
      <select v-model="item">
        <option v-for="row in chains" :key="row.item" :value="row.item">T{{ row.tier }} · {{ itemName(row.item) }}</option>
      </select>
    </label>
    <ol v-if="chain">
      <li v-for="step in chain.actions" :key="step">{{ pickName(actionMap[step], locale) || step }}</li>
    </ol>
    <label>{{ $t('games.homestead.workshop.qtyLabel') }} <input v-model.number="count" type="number" min="1" max="9999" /></label>
    <button class="hs-mini" type="button" :disabled="busy || queueFull || !valid" @click="submit(item, count)">
      {{ $t('games.homestead.queue.add') }}
    </button>
    <article v-for="order in orders" :key="order.index">
      <h3>{{ order.name }}</h3>
      <p>{{ pickName(actionMap[order.action], locale) }} · {{ order.done }} / {{ order.times }}</p>
      <button v-for="need in order.shortage" :key="need.item" type="button" class="hs-mini" @click="$emit('inspect', need.item)">
        {{ $t('games.homestead.remake.needIngredient', { name: itemName(need.item), n: need.missing }) }}
      </button>
    </article>
  </section>
</template>
<script setup>
import { ref, computed, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ingredientBill, pickName } from '@/utils/games/homestead'
const props = defineProps({
  chains: Array,
  itemName: Function,
  actionMap: Object,
  busy: Boolean,
  queueFull: Boolean,
  submit: Function,
  inventory: Object,
  queueRows: Array,
})
defineEmits(['inspect'])
const { locale } = useI18n()
const count = ref(1)
const item = ref('')
watch(
  () => props.chains,
  (rows) => {
    if (!rows.some((row) => row.item === item.value)) item.value = rows[0]?.item || ''
  },
  { immediate: true },
)
const chain = computed(() => props.chains.find((row) => row.item === item.value))
const valid = computed(() => chain.value && Number.isInteger(count.value) && count.value > 0 && count.value <= 9999)
const orders = computed(() =>
  (props.queueRows || [])
    .filter((row) => row.foodOrder && props.chains.some((recipe) => recipe.item === row.foodOrder.item))
    .map((row) => ({
      ...row,
      shortage: ingredientBill(props.actionMap[row.action]?.inputs, props.inventory)
        .map((input) => ({
          item: input.item,
          missing: input.qty - (props.inventory?.[input.item] || 0),
        }))
        .filter((input) => input.missing > 0),
    })),
)
</script>
