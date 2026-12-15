import { createApp, h, reactive } from 'vue'
import { createI18n } from 'vue-i18n'
import zh from '@/i18n/zh-CN'
import en from '@/i18n/en'
import { homesteadApi } from '@/api'
import WorkPane from '@/views/games/homestead/WorkPane.vue'
import { actionStage, processedItemCodes } from '@/utils/games/homestead'
import GatheringWork from '@/views/games/homestead/GatheringWork.vue'
import ExplorePane from '@/views/games/homestead/ExplorePane.vue'

const data = __PRODUCTION_FIXTURE__
const state = reactive({ page: 'gather', request: '', seq: 0, skill: 'WOOD', account: 7, level: 150 })
const calls = []
const record = (kind) => (...args) => { calls.push([kind, ...args]); return true }
const i18n = createI18n({ legacy: false, locale: 'zh-CN', messages: { 'zh-CN': zh, en } })
Object.assign(window, { fixture: state, fixtureCalls: calls, fixtureLocale: i18n.global.locale })
const itemMap = Object.fromEntries(data.materials.map((item) => [item.item, item]))
const name = (code) => (i18n.global.locale.value === 'en' ? itemMap[code]?.nameEn : itemMap[code]?.name) || code
function gatherRows() {
  return data.actions.filter((row) => row.skill === state.skill).map((action) => {
    const scene = data.zones.find((zone) => action.code === 'G2_' + zone.skill + '_T' + zone.tier + '_ALL')
    return {
      ...action, state: action.level > state.level ? 'LOCKED' : 'READY', currentLevel: state.level, per: action.seconds,
      name: i18n.global.locale.value === 'en' ? action.name_en : action.name,
      inputs: [], outputs: action.yields.map((out) => ({...out, name: name(out.item), qtyMax: out.qty_max})),
      zone: !!scene, gatherAll: !!scene, zoneTier: scene?.tier, rareRows: [], essenceRows: [],
    }
  })
}
homesteadApi.actionPreview = async (code) => ({ code, perMs: 1000, xp: 1, xpPerHour: 1, outputPerHour: 1, saveBp: 0 })
homesteadApi.startExpedition = record('dispatch')
const app = createApp({
  render() {
    if (state.page === 'gather') {
      return h(GatheringWork, {
        jobs: data.gatheringJobs.filter((job) => job.skill === state.skill), rows: gatherRows(), materials: data.materials,
        itemName: name, level: state.level, account: state.account,
        requestedAction: state.request, initialRuns: 7, initialSeq: state.seq, loadouts: [],
        enqueueAction: record('queue'), startAction: record('start'),
        onPrepared() { record('prepared')(state.request); state.request = '' },
      })
    }
    if (state.page === 'process') {
      const prepared = processedItemCodes(data.skills, data.work)
      const actionRows = data.work.filter(row => row.skill === state.skill).map(action => ({
        ...action, state: 'READY', stage: actionStage(action, prepared), currentLevel: 150,
        per: action.seconds, rareRows: [], essenceRows: [], outputs: action.yields,
        inputs: action.inputs.map(input => ({ ...input, name: name(input.item), have: 99 })),
      }))
      return h(WorkPane, {
        actionRows, stageSplit: true, loadouts: [], initialWork: state.request, initialSeq: state.seq,
        enqueueAction: record('queue'), startAction: record('start'),
        onPrepared() { state.request = '' },
      })
    }
    return h(ExplorePane, {
      expedition: { used: 0, limit: 3 }, regionRows: [{
        code: 'HILL_PATH', name: '后山小径', fieldSupplies: [{
          item: 'P2_WOOD_T1_FIELD_ITEM', qty: 2, name: '侦察', score: 2, event: '侦察',
        }], events: [], ok: true, minutes: 10,
      }], tripHistory: [], pad2: String, compact: String, dispatch: (row, fieldItem) => homesteadApi.startExpedition(row.code, fieldItem),
    })
  },
})
app.use(i18n)
app.component('ElDialog', {
  props: ['modelValue', 'title'],
  setup: (props, { slots }) => () => props.modelValue ? h('section', { role: 'dialog', 'aria-label': props.title }, [
    slots.default?.(), slots.footer?.(),
  ]) : null,
})
app.mount('#app')
