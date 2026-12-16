// 战斗页和技能页共用的引导文案。各步骤只打开准备页，消耗仍由玩家确认。
import { useI18n } from 'vue-i18n'

// 与 HomesteadDungeon.Region.entryFee 保持一致，旧版目录可能没有派生的金额。
export const feeOf = (map) => (map ? Number(map.entryFee) || 15 * map.tier ** 2 * (map.deep ? 3 : 1) : 0)

const messages = {
  'zh-CN': {
    debut: '先单挑一只',
    first: '从战力 {power} 的{name}开始。普通难度免门票，先试一场，获胜后去技能页读秘籍。',
    tryOnce: '试一场 · {name}',
    power: '战力 {n}',
    full: '整轮 · {boss}',
    fee: '十波 · {fee} 铜板',
    region: '前九波每波 2–5 只，第十波遇到{boss}。每轮需 {fee} 铜板。',
    strongest: '首波就可能遇到{name}（战力 {power}）。可先单挑试手，免门票。',
    single: '单挑免门票，胜利可积累修为。',
    times: '清空次数会连续挑战，直到手动停止或无法继续。',
    queueLimit: '排队最多 999 轮。直接挑战可填 1–9999 轮。',
    invalid: '次数填 1–9999，留空为不限。',
    feeShort: '还差 {n} 铜板，可先单挑或去交易出售多余材料。',
    attack: '当前为{style}，对方弱点是{weak}。',
    pack: '背包里的食物不会自动使用。{hint}',
    empty: '食盒还空着。到装备页打开食盒，装入食物后战斗才会自动使用。',
    packed: '食盒已装入{name}。',
    presets: '开战时切换配装，请核对所选配装的食盒。',
    plans: '击败本轮首领可学会对应蓝图。困难、噩梦或深处另有挑战图样。',
    progress: '击败本轮首领可累计四阶及以上首领战绩，满五次学会合并图。',
    next: '先练单挑，整轮击败首领可得碎片。前往{map}挑战首领可学战斗蓝图。',
    check: '查看{map}',
    readyBook: '拿到{name}，去技能页读秘籍，再编入技能栏。',
    blueprint: '查看新蓝图',
    choose: '换对手',
    loss: '上轮落败。先检查配装、食盒和招式，或改选战力较低的对手。',
    read: '读秘籍 · {name}',
    add: '编入技能栏 · {name}',
    unsaved: '编排已变动，保存后下场战斗才生效。',
  },
  en: {
    debut: 'Your first duel',
    first: 'Try {name} (power {power}) on Normal. Duels are free. After a win, read your book in Skills.',
    tryOnce: 'Try once · {name}',
    power: 'Power {n}',
    full: 'Run · {boss}',
    fee: '10 waves · {fee} coins',
    region: 'Face 2–5 foes in each of nine waves, then {boss} in the tenth. Each run costs {fee} coins.',
    strongest: '{name} (power {power}) could appear in the opening wave. Try a free duel first.',
    single: 'Duels are free. Win to train your attributes.',
    times: 'Clear the number for continuous battles until you stop or cannot continue.',
    queueLimit: 'Queue up to 999 runs, or start 1–9999 runs directly.',
    invalid: 'Enter 1–9999 runs or leave blank for unlimited runs.',
    feeShort: 'You need {n} more coins. Duel for free or trade surplus materials.',
    attack: 'Current attack is {style}. The foe is weak to {weak}.',
    pack: 'Food in inventory is not consumed automatically. {hint}',
    empty: 'Your lunchbox is empty. Fill it in Gear to use food automatically in battle.',
    packed: 'Packed in your lunchbox · {name}.',
    presets: 'The loadout will change at the start. Check the lunchbox in the selected loadout.',
    plans: 'Defeat this boss to learn battle blueprints. Hard, Nightmare or Depths also grant challenge patterns.',
    progress: 'This boss counts toward a merge pattern for defeating five tier 4+ bosses.',
    next: 'Practice duels first. A full clear awards shards. Defeat the boss at {map} to learn battle blueprints.',
    check: 'View {map}',
    readyBook: 'You found {name}. Read it in Skills, then add it to your skill bar.',
    blueprint: 'View new blueprint',
    choose: 'Change foe',
    loss: 'You lost the last battle. Check gear, food and skills or try a lower-power foe.',
    read: 'Read book · {name}',
    add: 'Add to skill bar · {name}',
    unsaved: 'Save your edits to use this order in your next battle.',
  },
}
export function useBattleGuide() {
  const { t } = useI18n({ useScope: 'local', messages })
  return t
}
