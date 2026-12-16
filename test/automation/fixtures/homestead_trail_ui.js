import { createApp, h, reactive } from 'vue'
import { createI18n } from 'vue-i18n'
import zh from '@/i18n/zh-CN'
import en from '@/i18n/en'
import { homesteadApi } from '@/api'
import '@/styles/main.css'
import '@/styles/homestead-game.css'
import TrailPane from '@/views/games/homestead/TrailPane.vue'

const trades = {
  WOOD: '拾柴',
  STONE: '挖矿',
  RANCH: '牧养',
  FORAGE: '采撷',
  FISHING: '垂钓',
  FARM: '田作',
}
const items = {
  RABBIT_FUR: '兔毛',
  SMALL_TIMBER: '小径原木',
  P2_WOOD_T2_CARE_ITEM: '护木楔包',
  P2_WOOD_T2_FIELD_ITEM: '二阶引火炊具包',
  PHEASANT_FEATHER: '雉羽',
  P2_WOOD_T1_FIELD_ITEM: '引火炊具包',
  P2_DRINK_T1_1: '野莓饮',
  P2_WOOD_T1_WORK_ITEM: '木作引火束',
  P2_FORAGE_T1_CARE_ITEM: '藤纤修具索',
  P2_WOOD_T9_FIELD_ITEM: '行军炊具包',
  P2_DRINK_T9_1: '行军饮',
}
const names = {
  TRAIL_WOOD_A: '踏风腕箍',
  TRAIL_WOOD_B: '量枝腕尺',
  TRAIL_WOOD_PAIR: '逐风双环',
}
const stats = { ATK_SPEED: '攻速', CRIT: '暴击率', ACCURACY: '命中' }
const lines = Object.keys(trades).map((skill) => ({
  skill,
  level: 0,
  name: '一里归途',
  nameEn: 'The Last Mile',
  stages: ['A', 'B', 'PAIR'].map((suffix, index) => ({
    level: index + 1,
    name: '兔道上的信',
    nameEn: 'Mail on the Rabbit Run',
    request: '山邮差的信散在兔道上。削几根矮路桩，给桩头裹层兔毛，雾里伸手也能认路。',
    requestEn: 'Wrap the posts in fur so that the postman can find the way through heavy fog.',
    reply: '邮差把腕箍借你描了一张图。',
    replyEn: 'The postman loaned you his cuff to trace.',
    workSkill: skill,
    workHave: index ? 0 : 6,
    workNeed: index === 1 ? 12 : 6,
    battleHave: skill === 'WOOD' && !index ? 3 : 1,
    battleNeed: 3,
    monster: 'HUNT_RABBIT',
    battle: '青篱猎径每胜一波 +1，目标领阵 +2，15 秒内取胜 +1',
    battleEn: 'Hedgerow trail • Win a wave +1, marked foe in the lead +2, finish within 15s +1',
    blueprint: 'BP_TRAIL_' + skill + '_' + suffix,
    cost:
      index === 1
        ? {
            PHEASANT_FEATHER: 2,
            P2_WOOD_T2_CARE_ITEM: 4,
            P2_WOOD_T2_FIELD_ITEM: 2,
          }
        : { RABBIT_FUR: 1, SMALL_TIMBER: 4 },
    reward: { P2_WOOD_T1_FIELD_ITEM: 1 },
  })),
}))
const kits = Object.keys(trades).map((skill, index) => ({
  skill,
  name: index ? '山间战备' : '松风行散',
  nameEn: 'Pinewind Dust',
  description: '抢先出手，三阶起兼顾命中。适合常被躲开的对手。',
  descriptionEn: 'Act faster. Gain accuracy from rank three.',
  rank: index === 1 ? 9 : 2,
  requiredWins: 6,
  wins: 5,
  charges: index === 1 ? 999 : 0,
  spent: 7,
  stats: { ATK_SPEED: 580 },
  bonus: { CRIT: 350 },
  resonance: index === 1,
  lifeBp: 100,
  recipes: Array.from({ length: 9 }, (_, i) => ({
    tier: i + 1,
    cost: {
      ['P2_WOOD_T' + (i + 1) + '_FIELD_ITEM']: 1,
      ['P2_DRINK_T' + (i + 1) + '_1']: 1,
    },
    output: 4 * (i + 1),
  })),
  monster: 'HUNT_RABBIT',
  study: index === 1 ? {} : { RABBIT_FUR: 2, P2_WOOD_T1_WORK_ITEM: 1, P2_FORAGE_T1_CARE_ITEM: 1 },
  nextStats: { ATK_SPEED: 645, ACCURACY: 150 },
}))
const i18n = createI18n({ legacy: false, locale: 'zh-CN', messages: { 'zh-CN': zh, en } })
const facilities = [
  ['TRADE', '驿路货架', 'Waystation Shelf', '每批战备多得 2 份。', 'Prepare two extra supplies per batch.'],
  ['ENHANCE', '补缀台', 'Mending Table', '每种战备每胜五波返还一份。', 'Each kit refunds one supply every fifth win.'],
  ['STARGAZING', '观星台', 'Lookout', '符合条件的胜利每波额外得 1 点战功。', 'Earn one extra point per qualifying win.'],
  ['GEMCUTTING', '映彩匣', 'Prism Case', '共鸣属性加成提高五成。', 'Resonance bonuses increase by half.'],
].map(([code, name, nameEn, description, descriptionEn], index) => ({
  code,
  name,
  nameEn,
  description,
  descriptionEn,
  required: index + 1,
  built: false,
  cost: { SMALL_TIMBER: 2 },
}))
const workNames = { TRADE: '交易', ENHANCE: '整备', STARGAZING: '观星', GEMCUTTING: '琢石' }
const englishNames = {
  TRADE: 'Trade',
  ENHANCE: 'Maintenance',
  STARGAZING: 'Stargazing',
  GEMCUTTING: 'Gem cutting',
  WOOD: 'Firewood',
  STONE: 'Mining',
  RANCH: 'Ranching',
  FORAGE: 'Foraging',
  FISHING: 'Fishing',
  FARM: 'Farming',
  ATK_SPEED: 'Attack speed',
  CRIT: 'Critical chance',
  ACCURACY: 'Accuracy',
  RABBIT_FUR: 'Rabbit Fur',
  SMALL_TIMBER: 'Small Timber',
  P2_WOOD_T1_FIELD_ITEM: 'Firestarter Kit',
  P2_DRINK_T1_1: 'Wild Berry Drink',
  P2_WOOD_T1_WORK_ITEM: 'Kindling Bundle',
  P2_FORAGE_T1_CARE_ITEM: 'Repair Rope',
  TRAIL_WOOD_B: 'Forester’s Gauge',
}
function localized(entries, code) {
  return (i18n.global.locale.value === 'en' && englishNames[code]) || entries[code] || code
}
const state = (window.demo = reactive({
  view: { lines, kits, facilities, active: '', bossOnly: false, version: 1 },
  events: [],
  fail: false,
  stale: false,
  inventory: {
    RABBIT_FUR: 6,
    SMALL_TIMBER: 4,
    P2_WOOD_T1_FIELD_ITEM: 1,
    P2_DRINK_T1_1: 1,
    P2_WOOD_T9_FIELD_ITEM: 3,
    P2_DRINK_T9_1: 3,
    P2_WOOD_T1_WORK_ITEM: 1,
    P2_FORAGE_T1_CARE_ITEM: 1,
  },
  textMode: false,
  focus: {},
}))
window.english = () => {
  i18n.global.locale.value = 'en'
}
const copy = () => JSON.parse(JSON.stringify(state.view))
homesteadApi.trail = async () => copy()
async function visit(data) {
  state.events.push(data)
  if (state.fail) return null
  const trail = state.view
  if (trail.version !== data.version) throw Error('wrong version')
  trail.version++
  if (state.stale) return { trail: copy() }
  if (data.action === 'TRAIL_CLAIM') trail.lines[0].level++
  if (data.action === 'TRAIL_PACK') trail.kits[0].charges += data.quantity * 36
  if (data.action === 'TRAIL_EQUIP') {
    trail.active = data.target === 'NONE' ? '' : data.target
    trail.bossOnly = data.quantity === 2
  }
  if (data.action === 'TRAIL_STUDY') trail.kits[0].rank++
  if (data.action === 'TRAIL_BUILD') {
    trail.facilities.find((site) => site.code === data.target).built = true
    if (data.target === 'TRADE') trail.kits.forEach((kit) => kit.recipes.forEach((recipe) => (recipe.output += 2)))
  }
  return {
    trail: copy(),
    trailReceipt: data.action === 'TRAIL_CLAIM' ? trail.lines[0].stages[0] : { message: '操作成功', messageEn: 'Done', reward: {} },
  }
}
function record(kind) {
  return (value) => state.events.push([kind, value])
}
const app = createApp({
  render: () =>
    h(TrailPane, {
      inventory: state.inventory,
      visitTrail: visit,
      trailRevision: state.view.version,
      textMode: state.textMode,
      ...state.focus,
      onRemember: (focus) => {
        state.remembered = focus
      },
      itemName: (code) => localized(items, code),
      skillName: (code) => localized({ ...trades, ...workNames }, code),
      gearName: (code) => localized(names, code),
      statName: (code) => localized(stats, code),
      monsterName: () => (i18n.global.locale.value === 'en' ? 'Wild Rabbit' : '草窠野兔'),
      onWork: record('work'),
      onHunt: record('hunt'),
      onChain: record('chain'),
      onInspect: record('inspect'),
      onBlueprint: record('blueprint'),
      onGear: record('gear'),
    }),
})
app.use(i18n)
app.mount('#app')
