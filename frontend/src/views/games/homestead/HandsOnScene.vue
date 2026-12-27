<template>
  <section v-show="active" class="hands-scene" :data-skill="site.skill" :aria-label="skillName(site.skill)">
    <header class="location">
      <button type="button" class="return" @click="emit('back')">‹ {{ t('back') }}</button>
      <label v-if="row" class="target">
        <MaterialIcon :code="row.outputs[0]?.item" />
        <span>{{ skillName(site.skill) }} · {{ row.name }}</span
        ><b aria-hidden="true">⌄</b>
        <select :value="row.code" :aria-label="t('target')" :disabled="sending" @change="changeTarget($event.target.value)">
          <option v-for="r in choices" :key="r.code" :value="r.code">
            {{ r.name }} · Lv.{{ r.level }}{{ r.tagText ? ' · ' + r.tagText : '' }}
          </option>
        </select>
      </label>
      <strong v-else>{{ t('empty') }}</strong>
      <button type="button" class="around" @click="emit('room')">{{ t('room') }} ›</button>
    </header>
    <div v-if="row" class="ingredients">
      <button
        v-for="input in row.inputs"
        :key="input.item"
        type="button"
        :aria-label="t('inspect', { item: input.name })"
        :class="{ lack: input.have < input.qty }"
        @click="emit('source', input.item)"
      >
        <MaterialIcon :code="input.item" />{{ input.name }} ×{{ input.qty }}
      </button>
      <span v-if="!row.inputs.length">{{ t('noCost') }}</span>
      <span
        >→ <span class="product">{{ row.outputs[0]?.name }}</span> ×{{ row.outputs[0] && quantity(row.outputs[0]) }} ·
        {{ $t('games.homestead.village.cost', { n: row.per }) }}</span
      >
    </div>
    <component
      v-if="row"
      :is="game"
      :key="round"
      :active="playing"
      :skill="site.skill"
      :item="row.name"
      :round="round"
      :tier="gameTier(row, site.tier)"
      @complete="complete"
    />
    <footer v-if="row" class="tally">
      <div role="status" class="outcome">
        <strong>{{ message }}</strong>
        <small v-if="note">{{ note }}</small>
        <small v-else-if="workGains.length">{{ workGains.map((g) => g.name + ' +' + g.qty).join(' · ') }}</small>
      </div>
      <button v-if="result && !sending" type="button" class="replay" @click="restart()">{{ t('again') }} ↻</button>
      <button v-else-if="!result && practice && !reason" type="button" class="replay" @click="restart()">{{ t('ready') }}</button>
      <button v-else-if="!result && !practice" type="button" class="drill" @click="practice = true">{{ t('choice') }}</button>
      <button v-if="queueRows.length || result === 'failed'" type="button" class="queued" @click="emit('queue')">
        {{ t('queue') }} {{ queueRows.length }}
        <WorkProgress v-if="timer" :timer="timer" :label="queueRows[0]?.name || t('queue')" />
      </button>
    </footer>
  </section>
</template>
<script setup>
import { computed, defineAsyncComponent, h, ref, watch, onMounted, onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import MaterialIcon from './MaterialIcon.vue'
import WorkProgress from './WorkProgress.vue'
import { sceneChoices, quantity } from './sceneWork'
import { gameTier, practiceReason, handsMessages } from './handsGame'
const props = defineProps({
  site: Object,
  active: Boolean,
  siteActions: Function,
  jobs: Array,
  planWork: Function,
  skillName: Function,
  workGains: Array,
  queueRows: Array,
  queueFull: Boolean,
  busy: Boolean,
  timer: Object,
  enqueue: Function,
})
const emit = defineEmits(['back', 'room', 'queue', 'source'])
const { t } = useI18n({ useScope: 'local', messages: handsMessages })
const game = defineAsyncComponent({
  loadingComponent: () => h('strong', { role: 'status', class: 'preparing' }, t('preparing')),
  loader: ['WOOD', 'FISHING'].includes(props.site.skill)
    ? () => import('./AnglingAndAxe.vue')
    : ['COOKING', 'BREWING'].includes(props.site.skill)
      ? () => import('./HearthGame.vue')
      : props.site.tier
        ? () => import('./FieldHands.vue')
        : () => import('./ArtisanBench.vue'),
})
const choices = computed(() => sceneChoices(props.siteActions(props.site.skill, props.site.tier), props.jobs, props.site.tier))
const firstDish =
  ['COOKING', 'BREWING'].includes(props.site.skill) &&
  choices.value.find((r) => r.state === choices.value[0].state && r.code.includes('_FINISH_'))
const target = ref(props.site.recipe || firstDish?.code || choices.value[0]?.code)
const row = computed(() => choices.value.find((r) => r.code === target.value))
const reason = computed(() => {
  const r = row.value
  const tail = r?.inputs.length && props.queueRows.length ? props.planWork(r.code, 1).atTail : null
  return practiceReason(r, props.queueFull, props.queueRows, tail)
})
const round = ref(1),
  result = ref(''),
  practice = ref(!!reason.value)
const sending = computed(() => result.value === 'submitting')
const visible = ref(true)
function visibility() {
  visible.value = !document.hidden
}
onMounted(() => {
  visibility()
  document.addEventListener('visibilitychange', visibility)
})
onBeforeUnmount(() => document.removeEventListener('visibilitychange', visibility))
const playing = computed(() => props.active && visible.value && !result.value)
watch(
  reason,
  (why) => {
    if (why && !result.value) practice.value = true
  },
  { flush: 'sync' },
)
const message = computed(() => t(result.value || (practice.value ? 'practice' : props.queueRows.length ? 'wait' : 'send')))
const note = computed(() => {
  if (result.value || !reason.value) return ''
  if (reason.value === 'locked') return row.value.tagText || t('locked')
  return t(reason.value, { items: row.value?.missingText })
})
function restart() {
  if (sending.value) return
  result.value = ''
  practice.value = !!reason.value
  round.value++
}
function changeTarget(code) {
  if (sending.value) return
  target.value = code
  restart()
}
async function complete() {
  if (result.value || !row.value) return
  if (practice.value) {
    result.value = 'practiceDone'
    return
  }
  if (reason.value || props.busy) {
    result.value = 'changed'
    return
  }
  const code = row.value.code
  result.value = 'submitting'
  try {
    const ack = await props.enqueue(code, 1)
    result.value = !ack ? 'failed' : props.queueRows.length > 1 ? 'queued' : 'accepted'
  } catch {
    // 网络中断时请求可能已送达，不能自动重发。
    result.value = 'failed'
  }
}
</script>
<style scoped>
.hands-scene {
  position: absolute;
  inset: 0;
  isolation: isolate;
  color: #fff2cf;
  user-select: none;
  background: linear-gradient(#122b2cc9, transparent 25%, transparent 64%, #111f22cf);
  font: 600 15px/1.35 var(--hs-font);
}
.hands-scene :deep(.preparing) {
  position: absolute;
  top: 48%;
  left: 50%;
  transform: translateX(-50%);
  background: #142c28ec;
  padding: 8px 18px;
  border-radius: 20px;
  white-space: nowrap;
}
.location,
.tally,
.ingredients {
  position: absolute;
  z-index: 3;
  left: 50%;
  transform: translateX(-50%);
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
}
.location {
  top: 12px;
  width: min(960px, 96%);
  justify-content: space-between;
}
.hands-scene button,
.target {
  background: #132f2eed;
  border: 1px solid #d6b677;
  border-radius: 22px;
  box-shadow:
    0 3px 8px #08130f40,
    inset 0 0 0 3px #26433b;
  color: inherit;
  font: inherit;
  padding: 6px 16px;
  min-height: 42px;
  cursor: pointer;
  white-space: nowrap;
}
.hands-scene button:focus-visible,
.target:focus-within {
  outline: 3px solid #fff;
}
.target {
  position: relative;
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
  font-size: 18px;
  background: linear-gradient(110deg, #723b28, #993f27, #723b28);
  box-shadow: inset 0 0 0 3px #712d1e;
}
.target select {
  opacity: 0;
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  cursor: pointer;
  color: var(--color-text);
  background: var(--hs-panel);
}
.target span,
.outcome > * {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: block;
}
.ingredients {
  top: 60px;
  max-width: 96%;
  overflow-x: auto;
  justify-content: safe center;
  white-space: nowrap;
  padding: 1px 14px;
  gap: 8px;
  background: #1c261ce0;
  border-radius: 24px;
  font-size: 14px;
  scrollbar-width: thin;
}
.ingredients span {
  padding-block: 6px;
}
.ingredients button {
  padding: 0 3px;
  min-height: 34px;
  background: none;
  border: none;
  box-shadow: none;
  display: flex;
  gap: 4px;
  align-items: center;
}
.ingredients .lack {
  color: #ffb993;
}
.hs-material-icon {
  width: 24px;
  height: 24px;
  flex-shrink: 0;
}
.tally {
  bottom: 82px;
  max-width: 96%;
  width: max-content;
  padding: 6px 9px 6px 20px;
  box-sizing: border-box;
  min-height: 55px;
  gap: 10px;
  border-block: 1px solid #b09259;
  background: linear-gradient(90deg, #112c29ed, #153a34f7, #122d27ed);
  border-radius: 32px;
}
.outcome {
  min-width: 0;
  text-align: center;
  padding-right: 4px;
}
.outcome small {
  color: #ffdc94;
  font-size: 13px;
}
.tally button {
  font-size: 14px;
  padding: 4px 12px;
  min-height: 40px;
}
.tally .replay {
  background: #ffdf9a;
  color: #422519;
  box-shadow: inset 0 0 0 3px #e4b571;
}
.tally .queued {
  min-width: 74px;
}
.tally .work-progress {
  height: 4px;
  width: 100%;
}
@container (max-width:620px) {
  .ingredients:has(button:nth-child(3)) .product {
    display: none;
  }
  .ingredients:has(button:nth-child(3)) button {
    font-size: 12px;
    padding-inline: 0;
  }
  .ingredients:has(button:nth-child(3)) .hs-material-icon {
    width: 18px;
    height: 18px;
  }
  .hands-scene {
    font-size: 14px;
  }
  .location {
    top: 9px;
    gap: 4px;
  }
  .location button,
  .target,
  .tally button {
    padding: 4px 10px;
    font-size: 13px;
  }
  .target {
    gap: 4px;
    font-size: 15px;
  }
  .ingredients {
    top: 56px;
    font-size: 12px;
    gap: 5px;
  }
  .tally {
    gap: 4px;
    bottom: 78px;
    padding-left: 12px;
  }
  .tally .queued {
    min-width: 54px;
  }
  .outcome small {
    font-size: 12px;
  }
}
@container (max-width:370px) {
  .ingredients .product {
    display: none;
  }
  .ingredients {
    padding-inline: 7px;
    gap: 4px;
  }
}
@container (max-height:570px) and (max-width:519px) {
  .tally {
    bottom: 8px;
    min-height: 44px;
  }
  .location button,
  .target,
  .tally button {
    font-size: 12px;
    padding-inline: 7px;
  }
}
@container (max-height:570px) and (min-width:520px) {
  .location {
    top: 4px;
    gap: 4px;
    justify-content: flex-start;
  }
  .location button,
  .target,
  .tally button {
    font-size: 13px;
    min-height: 37px;
    padding: 4px 10px;
  }
  .location .around {
    margin-left: auto;
  }
  .target {
    max-width: 30%;
  }
  .ingredients {
    top: 6px;
    max-width: 36%;
    left: auto;
    right: calc(max(2%, 50% - 480px) + 82px);
    transform: none;
    font-size: 12px;
  }
  .tally {
    bottom: 6px;
    min-height: 42px;
    font-size: 14px;
    padding-block: 2px;
  }
}
</style>
