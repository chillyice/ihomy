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
  { code: 'LOOM', name: '染溪寻梭', nameEn: 'Lost Shuttle', required: 10 },
  { code: 'HERON', name: '鹭洲送药', nameEn: 'Heron Island', required: 12 },
  { code: 'BELL', name: '沉钟归港', nameEn: 'Sunken Bell', required: 16 },
].map((route) => ({
  inns: 2,
  ...route,
  desc: '灯影在水面碎成一片，赶在潮头掠过滩涂前把河灯捞回来。',
  descEn: 'Follow the drifting lanterns before the tide rises.',
  finished: 0,
  order: route.code === 'REEDS' ? {
    steps: 5, quantity: 6, tickets: 4, completed: 0, active: false, delivered: false, provisioned: false,
    cost: { PINE_TWIG: 5, P2_FOOD_T1_1: 2, P2_DRINK_T1_1: 1 },
  } : null,
  cost: { PINE_TWIG: 5 },
  supplies: [1,2,3].map(loads => ({
    loads, cost: { PINE_TWIG: 5 * loads }, orderCost: { PINE_TWIG: 5 * loads, P2_FOOD_T1_1: 2, P2_DRINK_T1_1: 1 },
    reward: { MINT: loads }, material: loads + 1, patternPercent: 10 + loads * 10,
    chestPercent: 35, chestShells: 1, clearPercent: 75, clearShells: 1 + 2 * loads,
  })),
  item: 'STREAM_FISH',
  reward: { MINT: 1 },
}))
const crew = [
  { code: 'WOOD', name: '木匠', nameEn: 'Carpenter', level: 2, desc: '工作多得 2 舟钱。', descEn: 'Earn two more coins per job.' },
  { code: 'STONE', name: '石匠', nameEn: 'Mason', level: 0 },
]
const page = {
  code: 'LAMP', route: 'REEDS', unlocked: false, name: '水上灯火', nameEn: 'River lights',
  hint: '沿着灯影行舟。', hintEn: 'Follow the lights.', text: '灯下有封信。', textEn: 'A letter was tucked inside.',
}
const trip = {
  loads: 1, shells: 0, rowShifts: [0,1,2,1,2,3,2,3,4],
  route: 'REEDS', step: 3, steps: 80, crew: 'WOOD', crewLevel: 2, position: 9, inns: 1, found: 0,
  pack: {level:1, xp:4, next:6, coins:12, life:30, maxLife:100, blade:1, coat:1, tonics:1, bombs:0, heal:24},
  cells:[
    {id:0,kind:'START',done:true,moves:[]},
    {id:1,kind:'WORK',done:true,moves:[]},
    {id:2,kind:'PROCESS',done:true,moves:[]},
    {id:3,kind:'WORK',moves:[{code:'WORK',coins:3,xp:1}],challenge:{
      code:'G2_WOOD_T1_MAIN',name:'小径原木',nameEn:'Trail timber',level:1,risk:4,linked:true,
      job:{skill:'WOOD',trained:13,item:'SMALL_TIMBER',goal:12,perMs:3000,limitMs:12000,minYield:4,maxYield:8,efficiencyBp:2400,successBp:8480}
    }},
    {id:11,kind:'PROCESS',moves:[{code:'PROCESS',coins:4,xp:1},{code:'BOMB',bombs:-1,life:-10,coins:0}],challenge:{
      code:'P2_WOOD_T3_CARE',name:'护木楔包',nameEn:'Wood Bracing Pack',level:25,risk:7,rush:true,
      job:{skill:'CRAFT',trained:13,item:'P2_WOOD_T3_CARE_ITEM',goal:8,perMs:4000,limitMs:16000,minYield:2,maxYield:2,efficiencyBp:1200,successBp:7040}
    }},
    {id:9,kind:'INN',done:true,moves:[{code:'REST',life:24,coins:-12}]},
    {id:10,kind:'FIGHT',danger:3,moves:[{code:'FIGHT',life:0,xp:2,coins:3}],challenge:{
      code:'CLEAN_HOUSE',name:'灶灰灵',nameEn:'Hearth ash sprite',level:1,risk:13,
      battle:{hp:150,level:5,weapon:'BASH',enemies:[
        {slot:4,code:'CLEAN_HOUSE',name:'灶灰灵',nameEn:'Hearth ash sprite',move:'FIRE',hp:90,weak:['WATER','BASH'],tough:['BOW','FIRE']}
      ]}
    }},
    {id:18,kind:'CHEST',moves:[{code:'OPEN',life:0,xp:1,coins:2,tonics:1,bombs:1}]},
  ],
}
const voyage = { routes, crew, pages:[page,...['b','c'].map(code=>({...page,code,name:code}))], thresholds:[15,35,60], extraPercent:25,
 remaining:1, limit:1, stages:0, sailed:0, finished:0, trip:null, last:null }
const state = reactive({ voyage, busy: false, inventory: { PINE_TWIG: 4 } })
const calls = []
const i18n = createI18n({ legacy: false, locale: 'zh-CN', messages: { 'zh-CN': zh, en } })
const names = { P2_FOOD_T1_1: ['豆面饼','Bean Griddle Cake'], P2_DRINK_T1_1:['野莓饮','Wild Berry Drink'], SMALL_TIMBER: ['小径原木', 'Trail timber'], PINE_TWIG: ['松枝', 'Pine twig'], MINT: ['薄荷', 'Mint'], STREAM_FISH: ['溪鱼', 'Fish'] }
const itemName = (code) => (names[code]||[code,code])[i18n.global.locale.value === 'en' ? 1 : 0]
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
  voyage: structuredClone(voyage),
  voyageShop: { shells: 3, offers: [{code:'HEALTH',rank:0,max:5,price:3,amount:8}],
    trades:[{code:'TONICS',price:2,amount:1,remaining:0}], materials:[] },
  water: { start: 0, stops: [5, 6], end: 9, rocks: [1], lights: [10, 11, 12], maxSteps: 14, best: -1, clears: 0 },
  wharves: places.map(({skill}) => ({ skill, limit: 0, sent: 0, cargo: [{ item: 'MINT', size: 12, tier: 1, wanted: true, price: 3 }] })),
  stamps: [{ skill: 'WOOD', name: '风满篷', nameEn: 'Full Sail', price: 6, pages: 0, kind: 'GATHER', effect: 'SPEED', bp: 400 }],
})
// End-to-end panel clock fixture. Only a read after each real deadline can reveal the next roll.
let startedAt = 0
function workState() {
  const snapshot = JSON.parse(JSON.stringify(river))
  const board = snapshot.voyage.trip
  const elapsedMs = Math.floor(performance.now()-startedAt)
  const rounds = [
    {atMs:3000,total:6,drawBp:4010,success:true,baseYield:6},
    {atMs:6000,total:12,drawBp:5000,success:true,baseYield:6},
  ].filter(row=>row.atMs<=elapsedMs)
  board.work = {id:3,elapsedMs,nextMs:[3000,6000,0][rounds.length],rounds,pushCost:2}
  return snapshot
}
homesteadApi.river = async () => startedAt ? workState() : river
const app = createApp({
  render: () => state.guide ? h(RiverPane, {
    itemName, inventory: state.inventory, textMode: state.textMode, busy: state.busy,
    key:state.key, initialFocus:state.focus,
    onRemember: focus=>{state.remembered=focus},
    skillName: (code) => i18n.global.locale.value === 'en' ? code : shops.find(row=>row[0]===code)?.[5],
    onSupply: (code, goal) => calls.push([code, goal.focus]),
    visitRiver: async (payload) => {
      calls.push(payload)
      if (payload.target === '3:WORK') {
        startedAt = performance.now()
        river.version++
        return {river:workState(),riverReceipt:{}}
      }
      if (payload.target === '3:SETTLE') {
        const {rounds} = workState().voyage.trip.work
        if(rounds.length !== 2) throw Error('Settled before the second cycle')
        startedAt = 0
        river.version++
        const board = river.voyage.trip
        const cell = board.cells.find(row=>row.id === 3)
        board.step++
        board.position = 3
        cell.done=true
        return {river,riverReceipt:{challenge:{id:3,brief:cell.challenge,rounds,won:true,xp:18,loot:{SMALL_TIMBER:1}}}}
      }
      if (payload.action === 'FERRY_TRAIN') {
        river.voyageShop.shells -= 3
        Object.assign(river.voyageShop.offers[0],{rank:1,price:6})
        return { river, riverReceipt: { message:'永久提升一级',messageEn:'Upgraded',reward:{} } }
      }
      if (payload.action === 'FERRY_EXCHANGE') {
        river.voyageShop.shells -= 2
        river.voyageShop.trades[0].remaining--
        return { river, riverReceipt: { message:'已补给',messageEn:'Supplied',reward:{} } }
      }
      if (payload.action === 'QUAY_RESTORE') {
        river.quay.places.find(site=>site.skill===payload.target).level = payload.quantity
        river.quay.total++
        river.voyage.stages++
        return { river, riverReceipt: { message: '建设成功', messageEn: 'Built', reward: { MINT: 1 } } }
      }
    },
  }) : h(RiverVoyage, {
    ...state,
    skillName: code => i18n.global.locale.value === 'en' ? code : code === 'WOOD' ? '拾柴' : '木作',
    itemName,
    onInspect: (item) => calls.push(item),
    onSupply: (item) => calls.push(['supply',item]),
    onPrepare: (payload) => calls.push(payload),
    onAct: (payload) => calls.push(payload),
  }),
})
Object.assign(window, { state, river, calls, trip, changeLocale: (locale) => { i18n.global.locale.value = locale } })
app.use(i18n).mount('#app')
