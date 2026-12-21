import { createApp, h, reactive } from 'vue'
import { createI18n } from 'vue-i18n'
import '@/styles/main.css'
import '@/styles/homestead-game.css'
import RiverVoyage from '@/views/games/homestead/RiverVoyage.vue'
import RiverPane from '@/views/games/homestead/RiverPane.vue'
import { homesteadApi } from '@/api'
import zh from '@/i18n/zh-CN'
import en from '@/i18n/en'

const routes = [
  { code: 'REEDS', name: '芦湾拾灯', nameEn: 'Reed Bay', steps: 3, required: 0 },
  { code: 'KILN', name: '回声窑峡', nameEn: 'Echo Gorge', steps: 4, required: 3 },
  { code: 'STARS', name: '星潮外海', nameEn: 'Starlit Sea', steps: 5, required: 8 },
].map((route) => ({
  ...route,
  desc: '灯影在水面碎成一片，赶在潮头掠过滩涂前把河灯捞回来。',
  descEn: 'Follow the drifting lanterns before the tide rises.',
  finished: 0,
  order: route.code === 'REEDS' ? {
    steps: 5, quantity: 6, tickets: 4, completed: 0, active: false, delivered: false, provisioned: false,
    cost: { PINE_TWIG: 5, P2_FOOD_T1_1: 2, P2_DRINK_T1_1: 1 },
  } : null,
  cost: { PINE_TWIG: 5 },
  item: 'STREAM_FISH',
  reward: { MINT: 1 },
}))
const crew = [
  { code: 'WOOD', name: '木匠', nameEn: 'Carpenter', level: 2, desc: '多装两件货。', descEn: 'Two more cargo slots.' },
  { code: 'STONE', name: '石匠', nameEn: 'Mason', level: 0 },
]
const page = {
  code: 'LAMP', route: 'REEDS', unlocked: false, name: '水上灯火', nameEn: 'River lights',
  hint: '沿着灯影行舟。', hintEn: 'Follow the lights.', text: '灯下有封信。', textEn: 'A letter was tucked inside.',
}
const trip = {
  route: 'REEDS', step: 3, steps: 3, crew: 'WOOD', crewLevel: 2, weather: '东风', weatherEn: 'East wind',
  title: '河灯入湾', titleEn: 'Lights in the bay', text: '船头的河灯顺着水势漂去。', textEn: 'Lights drift past the bow.',
  item: 'STREAM_FISH', cargo: 2, capacity: 5, loot: { STREAM_FISH: 2 },
  history: [{ text: '顺流而下。', textEn: 'Drifting downstream.' }, { text: '收起两尾鱼。', textEn: 'Caught two fish.' }],
  choices: [
    { code: 'SLOW', name: '贴岸缓行', nameEn: 'Hug the bank', desc: '沿浅滩慢慢驶过。', descEn: 'Pass by the shallows.', gain: 1, risk: 0, loss: 0, cost: {} },
    { code: '3:2:1', name: '追逐河灯', nameEn: 'Chase the lights', desc: '错了水道就要落货。', descEn: 'The current may wash away cargo.', gain: 3, risk: 35, loss: 2, cost: {}, page: 'LAMP' },
    { code: 'KIT', name: '借桨捞灯', nameEn: 'Reach with the oar', desc: '备好一束松枝。', descEn: 'Bundle up some pine twigs.', gain: 3, risk: 0, loss: 0, cost: { PINE_TWIG: 3 } },
  ],
}
const voyage = { routes, crew, pages: [page], remaining: 3, limit: 3, stages: 0, sailed: 0, finished: 0, trip: null, last: null }
const state = reactive({ voyage, busy: false, inventory: { PINE_TWIG: 4 } })
const calls = []
const i18n = createI18n({ legacy: false, locale: 'zh-CN', messages: { 'zh-CN': zh, en } })
const names = { P2_FOOD_T1_1: ['豆面饼','Bean Griddle Cake'], P2_DRINK_T1_1:['野莓饮','Wild Berry Drink'], SMALL_TIMBER: ['小径原木', 'Trail timber'], PINE_TWIG: ['松枝', 'Pine twig'], MINT: ['薄荷', 'Mint'], STREAM_FISH: ['溪鱼', 'Fish'] }
const itemName = (code) => names[code][i18n.global.locale.value === 'en' ? 1 : 0]
const shops = [
  ['WOOD', '乌篷船坞', 'Black Awning Boatyard', '阿桐', 'A-Tong', '伐木'],
  ['STONE', '听潮石作', 'Tidewater Stoneworks', '石伯', 'Uncle Shi', '采石'],
  ['RANCH', '暖帆坊', 'Warm Sail Loft', '云姨', 'Aunt Yun', '牧养'],
  ['FORAGE', '纸灯铺', 'Paper Lantern Shop', '小满', 'Xiaoman', '采集'],
  ['FISHING', '归潮埠', 'Home Tide Jetty', '阿鲤', 'A-Li', '钓鱼'],
  ['FARM', '半碗茶寮', 'Half Bowl Teahouse', '禾娘', 'Madam He', '种植'],
]
const places = shops.map(([code, site, siteEn, name, nameEn], index) => ({
  skill: code, resident: name, residentEn: nameEn, level: 0,
  name: site, nameEn: siteEn,
  stages: [1, 2, 3, 4].map(level => ({
    level, name: !index && level === 1 ? '垫平船台' : '建设', nameEn: 'Build',
    request: !index && level === 1 ? '这片浅滩正好下船。咱们垫几根原木作船台，再拿松枝当滚杠，把第一条船送下水。' : '备料',
    requestEn: 'Prepare', reply: '船浮起来了。', replyEn: 'The boat floats.',
    cost: { PINE_TWIG: 5 }, reward: { MINT: 1 },
  })),
}))
const river = reactive({
  day: 1, version: 1, tickets: 0, pages: 0, collected: [], active: '', goods: [],
  quay: { places, total: 0, fair: { claimed: false, reward: { MINT: 2 } } },
  voyage: { ...voyage, routes, pages: [page], trip: null, last: null, remaining: 3 },
  water: { start: 0, stops: [5, 6], end: 9, rocks: [1], lights: [10, 11, 12], maxSteps: 14, best: -1, clears: 0 },
  wharves: places.map(({skill}) => ({ skill, limit: 0, sent: 0, cargo: [{ item: 'MINT', size: 12, tier: 1, wanted: true, price: 3 }] })),
  stamps: [{ skill: 'WOOD', name: '风满篷', nameEn: 'Full Sail', price: 6, pages: 0, kind: 'GATHER', effect: 'SPEED', bp: 400 }],
})
homesteadApi.river = async () => river
const app = createApp({
  render: () => state.guide ? h(RiverPane, {
    itemName, inventory: state.inventory, textMode: state.textMode, busy: state.busy,
    key:state.key, initialFocus:state.focus,
    onRemember: focus=>{state.remembered=focus},
    skillName: (code) => i18n.global.locale.value === 'en' ? code : shops.find(row=>row[0]===code)?.[5],
    onSupply: (code, goal) => calls.push([code, goal.focus]),
    visitRiver: async (payload) => {
      calls.push(payload)
      if (payload.action === 'QUAY_RESTORE') {
        river.quay.places.find(site=>site.skill===payload.target).level = payload.quantity
        river.quay.total++
        river.voyage.stages++
        return { river, riverReceipt: { message: '建设成功', messageEn: 'Built', reward: { MINT: 1 } } }
      }
    },
  }) : h(RiverVoyage, {
    ...state,
    itemName,
    onInspect: (item) => calls.push(item),
    onSupply: (item) => calls.push(['supply',item]),
    onAct: (payload) => calls.push(payload),
  }),
})
Object.assign(window, { state, river, calls, trip, changeLocale: (locale) => { i18n.global.locale.value = locale } })
app.use(i18n).mount('#app')
