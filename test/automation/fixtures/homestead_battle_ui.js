import { createApp, h, reactive } from 'vue'
import { createI18n } from 'vue-i18n'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import '@/styles/main.css'
import '@/styles/homestead-game.css'
import zh from '@/i18n/zh-CN'
import en from '@/i18n/en'
import DungeonPane from '@/views/games/homestead/DungeonPane.vue'

const texts = createI18n({ legacy: false, locale: 'zh-CN', messages: { 'zh-CN': zh, en } })
const foe = (name, nameEn, power) => ({ battle: { name, nameEn, power, weak: ['BASH'] }, yields: [] })
const calls = []
const state = reactive({
  tab: 'FIELD',
  victories: 0,
  focusProfession: 'MAGIC',
  professions: {
    combatLevel: 0, rows: [{ code: 'VITALITY', level: 1 }, { code: 'MAGIC', level: 1 }],
    combatStats: { lifeStealBp: 125, blockBp: 0, critBp: 500 },
  },
  inventory:{},
  difficulties:[{code:'NORMAL',rare_bp:10000,loot_bp:10000,hp_bp:10000,atk_bp:10000,xp_bp:10000,coin_bp:10000}],
  findRates:{battle:{NORMAL:{normal:5000,boss:20000}}},
  campaign: { hp: 128, maxHp: 128, bossKills: 0, stats: {}, reports: [] },
  carryBags: [{ bag: 'FOOD', cap: 0, slots: [], hint: '在木作中制作食盒。' }],
  attackStyle: 'UNARMED',
  coins: 0,
  dungeons: [
    { code: 'HUNT_1', label: '青篱猎径', tier: 1, monsters: ['FIGHT_WOLF', 'HUNT_RABBIT'], boss: 'HUNT_BOSS_1' },
    { code: 'HUNT_4', label: '断崖虎涧', tier: 4, monsters: ['FIGHT_WOLF'], boss: 'HUNT_BOSS_4' },
  ],
  actionMap: {
    HUNT_RABBIT: { battle: {name: '野兔', nameEn:'Rabbit',power:4,weak:['BASH'],books:['BOOK_COMMON_STRIKE']},yields:[{item:'RABBIT_FUR',qty:1}],rares:[{item:'BEAST_KING_TOOTH',qty:1,chancePpm:83,pity:1}] },
    FIGHT_WOLF: foe('狼', 'Wolf', 92),
    HUNT_BOSS_1: foe('豪猪', 'Boar', 122), HUNT_BOSS_4: foe('山虎', 'Tiger', 300),
  },
  gearMap: { TEST: { name: '试作图', nameEn: 'Draft' } },
  loadouts: [], busy: false, arenaClock: 1000,
})
Object.assign(window, { calls, state, english: () => { texts.global.locale.value = 'en' } })
const App = {
  render() {
    return h(DungeonPane, {
      ...state,
      itemName: (item) => item,
      runDungeon: async (region, monster, difficulty) => {
        calls.push([region, monster, difficulty])
        state.victories += 1
        return {battleReport: { won: true, waves:[{}], loot: monster ? {BOOK_COMMON_STRIKE:1} : {}, blueprints: monster? [] : ['BP_TEST'] }}
      },
      queueDungeon: async (...args) => {calls.push(args);return {}},
      onGo: (pane) => calls.push(pane),
      onBlueprint: (code) => calls.push(code),
      'onUpdate:tab': (tab) => {state.tab = tab},
    })
  },
}
createApp(App).use(texts).use(ElementPlus).mount('#app')
