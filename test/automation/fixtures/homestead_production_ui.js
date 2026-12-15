import { createApp, h, reactive } from 'vue'
import { createI18n } from 'vue-i18n'
import zh from '@/i18n/zh-CN'
import { homesteadApi } from '@/api'
import GatheringWork from '@/views/games/homestead/GatheringWork.vue'
import FoodBatch from '@/views/games/homestead/FoodBatch.vue'
import ChainPane from '@/views/games/homestead/ChainPane.vue'
import ExplorePane from '@/views/games/homestead/ExplorePane.vue'

const data = __PRODUCTION_FIXTURE__
const state = reactive({ page: 'gather', request: '', seq: 0, focus: '', account: 7 })
const calls = []
const record = (kind) => (...args) => { calls.push([kind, ...args]); return true }
Object.assign(window, { fixture: state, fixtureCalls: calls })
const actionMap = Object.fromEntries(data.actions.map((action) => [action.code, action]))
const itemMap = Object.fromEntries(data.items.map((item) => [item.code, item]))
const name = (code) => itemMap[code]?.name || code
const rows = data.actions.filter((action) => action.skill === 'WOOD').map((action) => ({
  ...action, state: 'READY', currentLevel: 150, per: action.seconds, inputs: [], outputs: action.yields,
  rareRows: [], essenceRows: [],
}))
homesteadApi.actionPreview = async (code) => ({ code, perMs: 1000, xp: 1, xpPerHour: 1, outputPerHour: 1, saveBp: 0 })
homesteadApi.startExpedition = record('dispatch')
const chain = data.foodChains[0]
const app = createApp({
  render() {
    if (state.page === 'gather') {
      return h(GatheringWork, {
        jobs: data.gatheringJobs, rows, materials: data.materials, itemName: name, level: 150, account: state.account,
        requestedAction: state.request, initialRuns: 7, initialSeq: state.seq, loadouts: [],
        enqueueAction: record('queue'), startAction: record('start'),
        onPrepared() { record('prepared')(state.request); state.request = '' },
      })
    }
    if (state.page === 'food') {
      return h(FoodBatch, {
        chains: [chain], itemName: name, actionMap, inventory: {},
        queueRows: [{ index: 0, foodOrder: { item: chain.item }, action: chain.actions[0], done: 0, times: 7, name: name(chain.item) }],
        submit: record('batch'), onInspect(code) { state.focus = code; state.page = 'chain' },
      })
    }
    if (state.page === 'chain') return h(ChainPane, { focus: state.focus, content: data })
    return h(ExplorePane, {
      expedition: { used: 0, limit: 3 }, regionRows: [{
        code: 'HILL_PATH', name: '后山小径', fieldSupplies: [{
          item: 'P2_WOOD_T1_FIELD_ITEM', qty: 2, name: name('P2_WOOD_T1_FIELD_ITEM'), score: 2, event: '侦察',
        }], events: [], ok: true, minutes: 10,
      }], tripHistory: [], pad2: String, compact: String, dispatch: (row, fieldItem) => homesteadApi.startExpedition(row.code, fieldItem),
    })
  },
})
app.use(createI18n({ legacy: false, locale: 'zh-CN', messages: { 'zh-CN': zh } }))
app.component('ElDialog', {
  props: ['modelValue', 'title'],
  setup: (props, { slots }) => () => props.modelValue ? h('section', { role: 'dialog', 'aria-label': props.title }, [
    slots.default?.(), slots.footer?.(),
  ]) : null,
})
app.mount('#app')
