<template>
  <section v-if="skies.length" class="hs-inspector">
    <div class="hs-item-acts" role="group" :aria-label="$t('games.homestead.remake.starField')">
      <button
        v-for="sky in skies"
        :key="sky.name"
        type="button"
        class="hs-mini"
        :class="{ 'is-main': sky.name === field }"
        :aria-pressed="sky.name === field"
        @click="selectField(sky.name)"
      >
        {{ pickName(sky, locale) }}
      </button>
    </div>
    <div v-if="fieldRoutes.length" class="hs-item-acts" role="group" :aria-label="$t('games.homestead.remake.starRoute')">
      <span>{{ localized(fieldRoutes[0].anchor, fieldRoutes[0].anchorEn) }} →</span>
      <button
        v-for="row in fieldRoutes"
        :key="row.code"
        type="button"
        class="hs-mini"
        :class="{ 'is-main': row.code === choice }"
        :aria-pressed="row.code === choice"
        :aria-label="
          $t('games.homestead.remake.starPath', { anchor: localized(row.anchor, row.anchorEn), star: localized(row.star, row.starEn) })
        "
        @click="choice = row.code"
      >
        {{ localized(row.star, row.starEn) }}
      </button>
    </div>
    <template v-if="route">
      <p>
        {{ pickName(route, locale) }}
        · {{ $t('games.homestead.level', { n: route.level }) }}
      </p>
      <p>{{ itemName(route.recordItem) }} ×{{ status.records || 0 }} · {{ itemName(route.mapItem) }} ×{{ status.maps || 0 }}</p>
      <template v-if="route.regionName">
        <p>
          {{
            $t('games.homestead.remake.starTrip', {
              region: localized(route.regionName, route.regionNameEn),
              minutes: route.expeditionMinutes,
              coins: route.expeditionFee.toLocaleString(locale),
            })
          }}
          ·
          {{
            $t('games.homestead.remake.starEntry', {
              skill: skillName?.(route.expeditionSkill) || route.expeditionSkill,
              level: route.expeditionLevel,
              power: route.expeditionPower,
            })
          }}
        </p>
        <p v-if="supplies.length">
          {{ $t('games.homestead.workshop.inputs') }} ·
          {{ supplies.map((row) => `${itemName(row.item)} ${status.stock?.[row.item] || 0}/${row.qty}`).join(' · ') }}
        </p>
        <p>{{ $t('games.homestead.explore.eventKind.' + route.eventKind) }} · {{ $t('games.homestead.remake.starRisk') }}</p>
        <p v-if="route.rewardItem">
          {{ $t('games.homestead.preparation.gain') }} · {{ itemName(route.rewardItem) }} ×{{ route.rewardQty }}
          <template v-if="route.blueprintTier && patternPpm">
            · {{ $t('games.homestead.remake.planChance', { n: patternPpm / 10000 }) }}</template
          >
        </p>
        <p v-if="expedition" class="hs-item-buff" aria-live="polite">
          {{ $t('games.homestead.explore.quota', { used: expedition.used, limit: expedition.limit }) }}
          <template v-if="expedition.active"> · {{ $t('games.homestead.remake.starActive') }}</template>
        </p>
      </template>
      <div class="hs-item-acts">
        <button type="button" class="hs-mini" :disabled="busy || !status.unlocked || !status.records" @click="read(route.code)">
          {{ $t('games.homestead.remake.readStars') }}
        </button>
        <button type="button" class="hs-card-go" :disabled="!canVisit" @click="visit(route.code)">
          {{ $t('games.homestead.remake.visitStars') }}
        </button>
      </div>
    </template>
  </section>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { pickName } from '@/utils/games/homestead'

const props = defineProps({
  patternPpm: Number,
  routes: { type: Array, default: () => [] },
  progress: { type: Array, default: () => [] },
  expedition: Object,
  itemName: Function,
  skillName: Function,
  busy: Boolean,
  read: Function,
  visit: Function,
})
const { locale } = useI18n()
const field = ref('')
const choice = ref('')
const skies = computed(() => [...new Map(props.routes.map((row) => [row.sky, { name: row.sky, nameEn: row.skyEn }])).values()])
const fieldRoutes = computed(() => props.routes.filter((row) => row.sky === field.value))
const route = computed(() => props.routes.find((row) => row.code === choice.value))
const status = computed(() => props.progress.find((row) => row.code === choice.value) || {})
const supplies = computed(() => {
  const selected = route.value
  if (!selected) return []
  if (status.value.needed) {
    return Object.entries(status.value.needed)
      .filter(([item]) => item !== selected.mapItem)
      .map(([item, qty]) => ({ item, qty }))
  }
  const amounts = new Map((selected.expeditionSupplies || []).map((row) => [row.item, Number(row.qty)]))
  if (selected.supplyItem) amounts.set(selected.supplyItem, (amounts.get(selected.supplyItem) || 0) + selected.supplyQty)
  return [...amounts.entries()].map(([item, qty]) => ({ item, qty }))
})
const canVisit = computed(
  () =>
    !props.busy &&
    status.value.unlocked &&
    status.value.maps > 0 &&
    status.value.canEnter !== false &&
    status.value.canAfford !== false &&
    !props.expedition?.active &&
    (!props.expedition || props.expedition.used < props.expedition.limit),
)

const localized = (name, nameEn) => pickName({ name, nameEn }, locale.value)

function selectField(name) {
  field.value = name
  const unlocked = fieldRoutes.value.find((row) => props.progress.some((progress) => progress.code === row.code && progress.unlocked))
  choice.value = unlocked?.code || fieldRoutes.value[0]?.code || ''
}

watch(
  () => props.routes,
  () => {
    if (!fieldRoutes.value.some((row) => row.code === choice.value)) selectField(skies.value[0]?.name || '')
  },
  { immediate: true },
)
</script>
