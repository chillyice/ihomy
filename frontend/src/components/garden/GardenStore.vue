<template>
  <div class="ledger">
    <p class="balance">{{ t('garden.trade.wallet', { coins: world.player.coins }) }}</p>
    <section>
      <h3>{{ t('garden.trade.harvests') }}</h3>
      <form v-if="fruits.length" @submit.prevent="emit('exchange', 'sell', fruit, qty)">
        <label
          >{{ t('garden.trade.produce') }}
          <select v-model="fruit" :disabled="locked">
            <option v-for="f in fruits" :key="f.itemCode" :value="f.itemCode">{{ name(f.cropCode) }} ×{{ f.qty }}</option>
          </select>
        </label>
        <label
          >{{ t('garden.trade.quantity') }}
          <input v-model.number="qty" type="number" min="1" :max="stock" step="1" required :disabled="locked" />
        </label>
        <button :disabled="locked || !Number.isInteger(qty) || qty < 1 || qty > stock">{{ t('garden.trade.sell') }}</button>
      </form>
      <p v-else>{{ t('garden.trade.noFruit') }}</p>
      <p v-for="item in otherStock" :key="item.itemCode">{{ name(item.cropCode || item.itemCode) }} ×{{ item.qty }}</p>
    </section>
    <section>
      <h3>{{ t('garden.trade.shop') }}</h3>
      <form v-if="crops.length" @submit.prevent="emit('exchange', 'buy', seed, 1)">
        <label
          >{{ t('garden.trade.packet') }}
          <select v-model="seed" :disabled="locked">
            <option v-for="c in crops" :key="c.code" :value="c.code">
              {{ t('garden.trade.offer', { crop: c.name, coins: c.seedPrice }) }}
            </option>
          </select>
        </label>
        <button :disabled="locked">{{ t('garden.trade.buy') }}</button>
      </form>
      <p>{{ t('garden.trade.stock') }}</p>
      <ul v-if="world.seeds?.length">
        <li v-for="s in world.seeds" :key="s.itemCode">{{ t('garden.trade.packetStock', { crop: name(s.cropCode), qty: s.qty }) }}</li>
      </ul>
      <p v-else>{{ t('garden.trade.noSeeds') }}</p>
    </section>
    <div class="slip" role="status" aria-live="polite">
      <template v-if="trade.pending">
        <strong>{{ t('garden.trade.unknown') }}</strong>
        <p>
          {{
            t(trade.pending.kind === 'buy' ? 'garden.trade.pendingBuy' : 'garden.trade.pendingSell', {
              crop: name(trade.pending.code),
              qty: trade.pending.qty,
            })
          }}
        </p>
        <p>{{ t('garden.trade.before', { qty: trade.pending.packsOrFruit, coins: trade.pending.coins }) }}</p>
        <button type="button" @click="emit('check')">{{ t('garden.trade.check') }}</button>
        <button v-if="trade.checked" type="button" :disabled="disabled" @click="emit('resume')">{{ t('garden.trade.resume') }}</button>
        <button v-if="trade.checked" type="button" :disabled="disabled" @click="emit('acknowledge')">
          {{ t('garden.trade.checked') }}
        </button>
      </template>
      <template v-else-if="trade.error">{{ trade.error === 'funds' ? t('garden.trade.funds') : trade.error }}</template>
      <template v-else-if="receipt">
        <strong>{{ t('garden.trade.receipt') }}</strong>
        <p v-if="receipt.alreadyDone">{{ t('garden.trade.recorded') }}</p>
        <p v-if="receipt.coinsSpent != null || receipt.coinsGranted != null">
          {{
            t(receipt.kind === 'buy' ? 'garden.trade.bought' : 'garden.trade.sold', {
              crop: name(receipt.code),
              qty: receipt.qty,
              coins: receipt.coinsSpent ?? receipt.coinsGranted,
            })
          }}
        </p>
        <p v-if="receipt.unitPrice != null">
          {{
            t('garden.trade.terms', { price: receipt.unitPrice, season: receipt.priceBp, batch: receipt.batchBp, cost: receipt.seedCost })
          }}
        </p>
        <p>{{ t('garden.trade.after', { coins: receipt.walletCoins, used: receipt.inventoryUsed }) }}</p>
      </template>
    </div>
  </div>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
const props = defineProps({ world: { type: Object, required: true }, trade: { type: Object, required: true }, disabled: Boolean })
const emit = defineEmits(['exchange', 'check', 'acknowledge', 'resume'])
const { t } = useI18n()
const crops = computed(() => props.world.unlockedCrops || [])
const fruits = computed(() => (props.world.fruits || []).filter((f) => f.itemType === 'FRUIT' && f.qty > 0))
const otherStock = computed(() => (props.world.fruits || []).filter((f) => f.itemType !== 'FRUIT' && f.qty > 0))
const fruit = ref('')
const seed = ref('')
const qty = ref(1)
const locked = computed(() => props.disabled || !!props.trade.pending)
const receipt = computed(() => props.trade.receipt)
const stock = computed(() => fruits.value.find((f) => f.itemCode === fruit.value)?.qty || 0)
watch(
  fruits,
  (rows) => {
    if (!rows.some((r) => r.itemCode === fruit.value)) fruit.value = rows[0]?.itemCode || ''
  },
  { immediate: true },
)
watch(
  crops,
  (rows) => {
    if (!rows.some((r) => r.code === seed.value)) seed.value = rows[0]?.code || ''
  },
  { immediate: true },
)
watch(fruit, () => {
  qty.value = 1
})
function name(code) {
  return crops.value.find((c) => c.code === code)?.name || code
}
</script>
<style scoped>
.ledger {
  font-size: 14px;
}
.ledger p,
.ledger ul {
  margin: 6px 0;
}
.ledger ul {
  padding-inline-start: 20px;
}
.ledger section {
  border-top: 1px dashed #b7ab8c;
  padding: 8px 0;
}
.ledger h3 {
  font-size: 16px;
  margin: 3px 0 8px;
}
.balance {
  color: #5a643e;
  font-weight: 600;
}
form,
.slip {
  display: flex;
  align-items: end;
  flex-wrap: wrap;
  gap: 6px;
}
label {
  display: grid;
  gap: 3px;
  max-width: 100%;
}
button,
input,
select {
  font: inherit;
  color: inherit;
  min-height: 44px;
  max-width: 100%;
  border: 1px solid #aaa181;
  border-radius: 6px;
  background: #fff9e9;
  padding: 4px 8px;
  box-sizing: border-box;
}
input {
  width: 5em;
}
button {
  cursor: pointer;
  background: #4b644a;
  color: #fff9e9;
}
button:disabled {
  opacity: 0.65;
  cursor: default;
}
.slip:not(:empty) {
  padding: 9px;
  margin-block: 6px;
  background: #ece6cf;
  border-left: 3px solid #79836b;
}
.slip p,
.slip strong {
  flex-basis: 100%;
  margin: 0;
}
</style>
