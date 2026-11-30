<template>
  <div class="hs-bench">
    <ItemTiles :rows="tiles" :selected="row?.code" :label="$t('games.homestead.tabWork')" @select="chosen = $event.code" />
    <article v-if="row" class="hs-inspector">
      <header class="hs-card-head">
        <b class="hs-card-name">{{ row.name }}</b>
        <span class="hs-card-lv">{{ $t('games.homestead.level', { n: row.level }) }}</span>
      </header>
      <p v-if="row.state !== 'READY'" class="hs-card-tag" :class="'is-' + row.state.toLowerCase()">{{ row.tagText }}</p>
      <p class="hs-card-line">{{ $t('games.homestead.actionMeta', { s: row.per, xp: row.xp }) }}</p>
      <template v-if="row.battleText">
        <p class="hs-card-line is-battle">{{ row.battleText }} · {{ $t('games.homestead.weakTo', { types: row.weakText }) }}</p>
        <details class="hs-defenses">
          <summary>{{ $t('games.homestead.compareStyles') }}</summary>
          <table>
            <thead>
              <tr>
                <th v-for="column in ['style', 'hit', 'evade', 'resist']" :key="column" scope="col">
                  {{ $t('games.homestead.defenseColumns.' + column) }}
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="defense in row.defenseRows" :key="defense.type">
                <th scope="row">
                  {{ defense.name }} <small v-if="defense.equipped">({{ $t('games.homestead.current') }})</small>
                </th>
                <td>{{ defense.hitBp / 100 }}%</td>
                <td>{{ defense.dodgeBp / 100 }}%</td>
                <td>{{ defense.resistBp / 100 }}%</td>
              </tr>
            </tbody>
          </table>
        </details>
      </template>
      <div v-if="row.inputs.length" class="hs-recipe-line">
        <strong>{{ $t('games.homestead.workshop.inputs') }}</strong>
        <button v-for="need in row.inputs" :key="need.item" class="hs-mini" @click="$emit('inspect', need.item)">
          {{ need.name }} · {{ need.have }} / {{ need.qty }}
        </button>
      </div>
      <div class="hs-recipe-line">
        <strong>{{ $t('games.homestead.workshop.outputs') }}</strong>
        <button v-for="out in row.outputs" :key="out.item" class="hs-mini" @click="$emit('inspect', out.item)">
          {{ out.name }} ×{{ out.qty }}
        </button>
      </div>
      <p v-for="(rare, ri) in row.rareRows" :key="ri" class="hs-card-line is-rare">
        <button type="button" class="hs-mini" @click="$emit('inspect', rare.item)">
          {{ $t('games.homestead.actionRare', { p: rare.percent, list: rare.text }) }}
        </button>
      </p>
      <p v-if="row.missingText" class="hs-card-line is-warn">
        {{ $t('games.homestead.actionMissing', { list: row.missingText }) }}
      </p>
      <p v-if="row.toolText" class="hs-card-line is-tool">{{ row.toolText }}</p>
      <button
        type="button"
        class="hs-card-go"
        :class="{ 'is-stop': row.current }"
        :disabled="busy || (!row.current && row.state !== 'READY')"
        @click="row.current ? stopAction() : startAction(row.code)"
      >
        {{ row.current ? $t('games.homestead.stop') : $t('games.homestead.start') }}
      </button>
    </article>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import ItemTiles from './ItemTiles.vue'
const { t } = useI18n()
const props = defineProps({ actionRows: Array, busy: Boolean, startAction: Function, stopAction: Function })
defineEmits(['inspect'])
const chosen = ref('')
const row = computed(
  () => props.actionRows.find((r) => r.code === chosen.value) || props.actionRows.find((r) => r.current) || props.actionRows[0],
)
const tiles = computed(() =>
  props.actionRows.map((r) => ({
    ...r,
    badge: r.current ? t('games.homestead.current') : t('games.homestead.level', { n: r.level }),
    muted: r.state !== 'READY',
  })),
)
</script>

<style scoped>
.hs-defenses summary {
  cursor: pointer;
}
.hs-defenses table {
  margin-block: 0.5rem;
  width: 100%;
  font-variant-numeric: tabular-nums;
}
.hs-defenses th,
.hs-defenses td {
  text-align: end;
  padding: 0.2rem;
}
.hs-defenses th:first-child {
  text-align: start;
}
</style>
