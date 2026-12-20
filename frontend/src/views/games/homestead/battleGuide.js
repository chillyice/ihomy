// 战斗页和技能页共用的引导文案。各步骤只打开准备页，消耗仍由玩家确认。
import { useI18n } from 'vue-i18n'

// 与 HomesteadDungeon.Region.entryFee 保持一致，旧版目录可能没有派生的金额。
export const feeOf = (map) => (map ? Number(map.entryFee) || 15 * map.tier ** 2 * (map.deep ? 3 : 1) : 0)

const messages = {
  'zh-CN': {
    debut: '单挑',
    first: '{name} · 战力 {power} · 免费',
    tryOnce: '试一场 · {name}',
    power: '战力 {n}',
    full: '整轮 · {boss}',
    fee: '十波 · {fee} 铜板',
    region: '十波 · {boss} · 门票 {fee} 铜，通关退还',
    strongest: '首波最高战力 {power}',
    single: '免费单挑',
    ticket: '门票 {fee} 铜板 · 通关退还',
    bossWave: '第 10 波',
    lineup: '本轮对手',
    queueSlot: '加入队列 · 第 {n} 位',
    once: '只打一次',
    repeat: '不限次数',
    kit: '战斗补给',
    noMeal: '未带急救品',
    healCount: '回血 ×{n}',
    manaCount: '回蓝 ×{n}',
    times: '不限轮数',
    queueLimit: '排队最多 999 轮，直接挑战最多 9999 轮。',
    invalid: '填 1–9999，留空不限。',
    feeShort: '入场还缺 {n} 铜板',
    total: '全败扣 {n} 铜板',
    affordable: '可承受 {n} 次落败',
    attack: '{style} · 对手弱点 {weak}',
    pack: '未装备食盒',
    makeBox: '制作食盒',
    empty: '食盒未装食物',
    packed: '食盒 · {name}',
    presets: '随配装切换',
    plans: '首领可掉图样，困难或深处可得合并图。',
    progress: '四阶以上首领胜 5 次后有机会掉合并图。',
    next: '通关得碎片，{map}首领可掉图样。',
    check: '查看{map}',
    readyBook: '获得 {name}',
    blueprint: '查看新图样',
    choose: '换对手',
    loss: '上轮落败，试试调整装备或换个对手。',
    read: '读秘籍 · {name}',
    add: '编入技能栏 · {name}',
    unsaved: '编排尚未保存。',
  },
  en: {
    debut: 'Duel',
    first: '{name} · Power {power} · Free',
    tryOnce: 'Try once · {name}',
    power: 'Power {n}',
    full: 'Run · {boss}',
    fee: '10 waves · {fee} coins',
    region: '10 waves · {boss} · {fee} coins, refunded on clear',
    strongest: 'Peak opening power {power}',
    single: 'Free duel',
    ticket: '{fee} coins · Refunded on clear',
    bossWave: 'Wave 10',
    lineup: 'Opponents',
    queueSlot: 'Queue · #{n}',
    once: 'One run',
    repeat: 'Unlimited runs',
    kit: 'Battle supplies',
    noMeal: 'No instant supplies',
    healCount: 'HP ×{n}',
    manaCount: 'MP ×{n}',
    times: 'Unlimited runs',
    queueLimit: 'Queue up to 999 runs or start up to 9999.',
    invalid: 'Enter 1–9999. Leave blank for unlimited runs.',
    feeShort: 'Entry needs {n} more coins',
    total: 'Cost if all runs fail: {n} coins',
    affordable: 'Balance covers {n} defeats',
    attack: '{style} · Weak to {weak}',
    pack: 'No lunchbox equipped',
    makeBox: 'Craft lunchbox',
    empty: 'Lunchbox empty',
    packed: 'Lunchbox · {name}',
    presets: 'Switches with loadout',
    plans: 'The boss may drop blueprints. Hard or Depths can also give fusion plans.',
    progress: 'Fusion plans may drop after 5 tier 4+ boss wins.',
    next: 'Clear for shards. The boss at {map} may drop blueprints.',
    check: 'View {map}',
    readyBook: 'Found {name}',
    blueprint: 'View new blueprint',
    choose: 'Change foe',
    loss: 'Defeated. Check gear or try a weaker foe.',
    read: 'Read book · {name}',
    add: 'Add to skill bar · {name}',
    unsaved: 'Unsaved skill order.',
  },
}
export function useBattleGuide() {
  const { t } = useI18n({ useScope: 'local', messages })
  return t
}

// 战前只统计能在本轮自动触发的随身物品。加成饮品和背包库存不计入。
export function battleSupplies(bags = []) {
  const totals = { HEAL: 0, RESTORE_MP: 0 }
  for (const bag of bags || []) {
    if (!bag.cap || !['FOOD', 'DRINK'].includes(bag.bag)) continue
    for (const { kind, qty } of bag.slots || []) {
      if (Object.hasOwn(totals, kind) && qty > 0) totals[kind] += Number(qty)
    }
  }
  return totals
}

export function battleOpponents(mode, chosen, region) {
  const codes = mode === 'ONE' ? [chosen] : [...(region?.monsters || []), region?.boss]
  return [...new Set(codes.filter(Boolean))].map((code) => ({ code, boss: mode !== 'ONE' && code === region?.boss }))
}
