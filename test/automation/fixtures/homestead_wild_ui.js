import { createApp, h, reactive } from 'vue'
import { createI18n } from 'vue-i18n'
import '@/styles/main.css'
import '@/styles/homestead-game.css'
import WildPane from '@/views/games/homestead/WildPane.vue'

const foes = [
  '盗铃貂',
  '背笋獾',
  '听风鹤',
  '千叶鹿君',
  '炭团狸',
  '釉壳蟹',
  '驮炉龟',
  '百相窑主',
  '沫灯鲤',
  '藏珠蚌',
  '摇橹獭',
  '照潮龙女',
  '噬刻蛾',
  '衔星鸦',
  '漏沙偶',
  '逆辰司天仪',
]
// Simulate the server's first two stops. Only the server response advances the route.
function trek(id, open = false, stage = 0, risks = 0) {
  const tier = [1, 4, 7, 9][id]
  const fee = [2, 80, 245, 405][id]
  return {
    open,
    stage,
    risks,
    completed: 0,
    care: 'P2_WOOD_T' + tier + '_CARE_ITEM',
    safe: {
      foe: id * 4 + (stage ? 1 : 0),
      strength: stage ? 120 : 110,
      fee,
      cost: { [stage ? 'P2_WOOD_T' + tier + '_FIELD_ITEM' : 'P2_FOOD_T' + tier + '_1']: 1 },
    },
    bold: {
      foe: id * 4 + (stage ? 0 : 1),
      strength: stage ? 155 : 145,
      fee,
      cost: { [stage ? 'P2_STONE_T' + tier + '_FIELD_ITEM' : 'P2_DRINK_T' + tier + '_1']: 1 },
    },
  }
}
const maps = ['风铃竹海', '瓷火窑', '沉月水市', '失时星台'].map((name, id) => ({
  id,
  name,
  nameEn: ['Chimewood', 'Kiln of Many Faces', 'Drowned Moon Market', 'The Lost Hour'][id],
  story: '村里的风铃一夜失声。跟着竹梢上逆风摇动的红绳，去找给山谷报晓的鹿。',
  storyEn: 'Every wind bell fell silent overnight. Follow the red cords that flutter against the wind to the stag that wakes the valley.',
  intro: '循铃借风',
  introEn: 'Follow the chimes',
  risk: '破笋闯林',
  riskEn: 'Cut through the grove',
  cleared: '孩子第一次听见自己的风铃。',
  clearedEn: 'A child below hears her bell for the first time.',
  trek: trek(id),
  clearsA: 0,
  clearsB: 0,
  scouts: id === 0 ? 2 : 0,
  fee: [5, 240, 735, 1215][id],
  regions: [{ code: 'HILL_PATH', name: '山间小径', nameEn: 'Hill path' }],
  foes: foes.slice(id * 4, id * 4 + 4).map((enemy, index) => ({
    id: id * 4 + index,
    name: enemy,
    nameEn: ['Bell Thief', 'Bamboo Badger', 'Listening Crane', 'Lord of the Falling Leaves'][index],
    hp: 60 + index * 20,
    power: 4 + index * 2,
    defeats: 0,
    mechanic: ['借着风声藏进竹林，留意它的闪避。', '携笋突进。', '鹤鸣过后，准备应对下一轮连击。', '半血时鹿角摇动，竹叶化作疾风。'][index],
    mechanicEn: 'Watch for its next move and adapt your style.',
    drop: 'WILD_DROP_' + (id * 4 + index),
    refine: { skill: 'CRAFT', cost: { SMALL_TIMBER: 3, ['WILD_DROP_' + (id * 4 + index)]: 1 }, reward: { P2_DRINK_T1_1: 1 } },
  })),
  blueprints: [0, 1, 2, 3].map((i) => ({ code: 'BP_WILD_GEAR_' + (id * 4 + i), gear: 'WILD_GEAR_' + (id * 4 + i), learned: false })),
}))
const styles = ['GALE', 'BULWARK', 'EMBER', 'TIDE'].map((code, index) => ({
  code,
  name: ['追风连击', '磐阵回锋', '叠火鸣印', '听潮回春'][index],
  nameEn: ['Gale Rush', 'Stone Reprisal', 'Ember Seals', 'Renewing Tide'][index],
  gear: '竹海装备或装备提供攻速、暴击',
  gearEn: 'Chimewood gear, attack speed or critical chance',
  gearReady: index === 0,
  art: '远程招式、疾风或狂怒',
  artEn: 'Ranged skill, Gale or Fury',
  artReady: true,
  supplySkills: index === 0 ? ['WOOD', 'FISHING'] : ['STONE', 'RANCH'],
  supplyReady: index === 0,
  bossOnly: false,
  food: '风行薄饼',
  foodEn: 'Windrunner Crisps',
  foodEffect: '攻速 +8%',
  foodEffectEn: 'Attack speed +8%',
  stock: 0,
  cost: { P2_DRINK_T1_1: 1, P2_FOOD_T1_1: 1 },
  yieldCount: 3,
  effects: Array.from({ length: 5 }, (_, i) => ({
    text: i < 2 ? '需要凑齐两项。' : '每第二次普攻命中额外造成 ' + i * 10 + '% 伤害。',
    textEn: i < 2 ? 'Match at least two conditions.' : 'Every second hit deals ' + i * 10 + '% extra damage.',
  })),
}))
const wild = { maps, styles, version: 3, recovery: true, supply: { skill: 'WOOD', bossOnly: false, carryWins: 4, charges: 1 } }
const demo = (window.demo = reactive({
  wild,
  inventory: { SMALL_TIMBER: 4, P2_DRINK_T1_1: 2, P2_FOOD_T1_1: 1, WILD_DROP_0: 2 },
  coins: 100,
  resting: false,
  events: [],
  seq: 7,
  focus: {},
}))
const copy = () => JSON.parse(JSON.stringify(wild))
async function visit(data) {
  if (!data) return copy()
  demo.events.push(data)
  if (demo.fail) return null
  if (data.version !== wild.version || data.sequence !== demo.seq) throw Error('Incorrect version')
  wild.version++
  if (demo.stale) return { wild: copy() }
  const style = wild.styles.find((row) => row.code === data.style)
  if (data.action === 'COOK') {
    demo.inventory.P2_FOOD_T1_1--
    style.stock += 3
  }
  if (data.action === 'REFINE') demo.inventory['WILD_DROP_' + data.target]--
  if (data.action === 'TREK') {
    const map = wild.maps[Number(data.target)]
    if (!map.trek.open || map.trek.stage !== 0 || !['A', 'B'].includes(data.branch)) throw Error('Invalid trek')
    const bold = data.branch === 'B'
    const leg = bold ? map.trek.bold : map.trek.safe
    const [[code, qty]] = Object.entries(leg.cost)
    if ((demo.inventory[code] || 0) < qty || demo.coins < leg.fee) throw Error('Missing supplies')
    demo.inventory[code] -= qty
    demo.coins -= leg.fee
    demo.seq++
    if (data.meal) style.stock--
    map.scouts = Math.max(0, map.scouts - 1)
    map.trek = trek(map.id, true, 1, Number(bold))
    return { wild: copy(), battleReport: { id: 6, region: 'WILD_' + map.id + '_' + data.branch + '_TREK' } }
  }
  if (data.action === 'FIGHT') {
    demo.seq++
    const map = wild.maps[Number(data.target)]
    map['clears' + data.branch]++
    map.trek.open = true
    map.blueprints[data.branch === 'A' ? 0 : 1].learned = true
    map.scouts = Math.max(0, map.scouts - 1)
    if (data.meal) style.stock--
    return { wild: copy(), wildReceipt: { message: '归途顺利', messageEn: 'Returned safely' }, battleReport: { id: 5 } }
  }
  return { wild: copy(), wildReceipt: { message: '已完成', messageEn: 'Done' } }
}
const i18n = createI18n({ legacy: false, locale: 'zh-CN' })
window.english = () => {
  i18n.global.locale.value = 'en'
}
const names = {
  WOOD: '拾柴',
  FISHING: '垂钓',
  STONE: '挖矿',
  RANCH: '牧养',
  CRAFT: '木作',
  SMALL_TIMBER: '小径原木',
  P2_DRINK_T1_1: '野莓饮',
  P2_FOOD_T1_1: '葱花饼',
  P2_WOOD_T1_FIELD_ITEM: '引火炊具包',
  P2_STONE_T1_FIELD_ITEM: '营地护石包',
  P2_WOOD_T1_CARE_ITEM: '护木楔包',
  WILD_GEAR_0: '铃纹护腕',
  WILD_GEAR_1: '翠竹手环',
  WILD_GEAR_2: '鹿角坠',
  WILD_GEAR_3: '归风双环',
  WILD_DROP_0: '银铃',
  WILD_DROP_1: '笋壳',
  WILD_DROP_2: '白羽',
  WILD_DROP_3: '鹿角',
  BOOK_COMMON_HEAL: '疗伤秘籍',
}
const lookup = (code) => (i18n.global.locale.value === 'en' ? 'Trail provision' : names[code] || code)
const events = Object.fromEntries(
  ['Gear', 'Skills', 'Trail', 'Chain', 'Supply', 'Blueprint', 'Work', 'Explore', 'Report'].map((name) => [
    'on' + name,
    (value) => demo.events.push([name, value]),
  ]),
)
createApp({
  render: () =>
    h(WildPane, {
      ...events,
      ...demo.focus,
      busy: false,
      textMode: demo.textMode,
      coins: demo.coins,
      inventory: demo.inventory,
      index: [{ id: 0, foes: [{ id: 3, books: ['BOOK_COMMON_HEAL'], bookPpm: 20000 }] }],
      resting: demo.resting,
      itemName: lookup,
      skillName: lookup,
      gearName: lookup,
      campaign: { hp: 300, maxHp: 300, seq: demo.seq },
      visitWild: visit,
      revision: demo.wild.version,
    }),
})
  .use(i18n)
  .mount('#app')
