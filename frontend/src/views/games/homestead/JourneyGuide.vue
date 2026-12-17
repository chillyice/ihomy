<template>
  <div v-if="compact && active" class="journey-return">
    <button type="button" @click="$emit('back')">← {{ label('journey') }}</button>
    <button v-if="continuingMeal && !running" type="button" @click="$emit('go', goal)">
      {{ label('prepare', { name: actionName, n: goal.runs }) }} →
    </button>
    <span v-else role="status">{{
      running ? label('working', { name: actionName }) : label(active.done ? 'cleared' : 'next') + ' · ' + label(goal.name)
    }}</span>
  </div>
  <section v-else-if="active" class="journal" :aria-label="label('journey')">
    <nav>
      <button
        v-for="stage in stages"
        :key="stage.index"
        type="button"
        class="chapter"
        :aria-pressed="active === stage"
        @click="choice = stage.index"
      >
        <b>{{ stage.done ? '✓' : stage.index + 1 }}</b
        ><span>{{ label('stage' + stage.index) }}</span>
      </button>
    </nav>
    <div class="next">
      <GearIcon
        v-if="goal.name === 'craft' || goal.name === 'equip'"
        class="task-art"
        code="T_WOOD"
        :tier="Math.max(1, toolRows.find((row) => row.code === 'T_WOOD')?.tier || 0)"
      />
      <img v-else-if="illustration" :src="illustration" class="task-art" alt="" />
      <div>
        <span>{{ label(active.done ? 'cleared' : active === current ? 'next' : 'plan') }}</span>
        <strong>{{ label(goal.name) }}</strong>
        <p>
          {{
            label(goal.name + 'Hint', {
              gap: goal.gap || 0,
              fee: goal.fee || 0,
              qty: goal.sale?.qty || 0,
              foe: locale === 'en' ? goal.enemy?.nameEn : goal.enemy?.name,
              strength: goal.enemy?.power,
              power: goal.power,
            })
          }}
        </p>
        <p v-if="goal.pending" role="status">{{ goal.pending }}</p>
        <p v-if="goal.subject">{{ goal.subject }} · {{ label('rank', { n: goal.rank }) }}</p>
        <p v-if="goal.need" class="stock">{{ label('stock', { item: itemName(goal.need.item), n: goal.have, target: goal.need.qty }) }}</p>
      </div>
      <button type="button" class="go" @click="$emit('go', goal)">
        {{
          running
            ? label('working', { name: actionName })
            : goal.action
              ? label('prepare', { name: actionName, n: goal.runs })
              : label(goal.name + 'Go')
        }}
        <span aria-hidden="true">→</span>
      </button>
    </div>
    <div class="steps">
      <button type="button" v-for="step in active.goals" :key="step.name" @click="$emit('go', step.direct || step)">
        {{ step.done ? '✓ ' : '' }}{{ label(step.name + 'Go') }}{{ step.optional ? label('optional') : '' }}
      </button>
      <button v-if="active !== current" type="button" @click="choice = null">{{ label('reset') }}</button>
      <button v-if="!active.goals.some((step) => step.pane === 'YARD')" type="button" @click="$emit('go', { pane: 'YARD' })">
        {{ label('yardGo') }}
      </button>
    </div>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { journeyStages } from './journeyStages'
import GearIcon from './GearIcon.vue'
import { skillArt } from './skillArt'
import { yardPageArt } from './yardPageArt'
const props = defineProps({
  content: Object,
  inventory: Object,
  coins: Number,
  toolRows: Array,
  buildingRows: Array,
  ferryStarted: Boolean,
  trailDelivered: Boolean,
  trailWood: Boolean,
  combatSkills: Object,
  gearInstRows: Array,
  craftRows: Array,
  power: Number,
  carryBags: Array,
  bagGroups: Array,
  marketOrders: Array,
  currentAction: Object,
  compact: Boolean,
  mealRoute: Boolean,
  victories: Number,
  campaign: Object,
  itemName: Function,
})
defineEmits(['go', 'back'])
const { t: label, locale } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      journey: '小院历程',
      working: '{name} · 进行中',
      stage0: '落脚',
      stage1: '初探',
      stage2: '远行',
      stage3: '精通',
      next: '下一步',
      plan: '阶段目标',
      cleared: '已达成',
      reset: '回到当前',
      stock: '还在备料 · {item} {n} / {target}',
      prepare: '{name} × {n}',
      optional: '（可选）',
      rank: '当前 {n} 阶',
      wood: '为第一把斧备料',
      woodHint: '在桑树坡分别采集。小径原木和松枝留给拾柴斧，桑枝用来换铜板。次数已按最低产量填好。',
      timber: '备齐木料场的松枝',
      timberHint: '装上拾柴斧，在桑树坡单采松枝。备齐后回来开工，建造期间也可以出门。',
      raise: '采些桑枝换铜板',
      raiseHint: '还差 {gap} 铜板。只补采桑枝，原木和松枝留给工坊。',
      waiting: '等拾柴斧完工',
      waitingHint: '完工后回来把斧子装进工作主手。',
      waitingGo: '查看木作',
      craft: '做第一把拾柴斧',
      craftHint: '材料和铜板都够了。打开木作，确认制作拾柴斧，完工后装到工作主手。',
      craftGo: '木作制斧',
      equip: '安顿好第一件工具',
      equipHint: '制斧完工后，到装备页把它装在工作主手，再回桑树坡拾柴。',
      equipGo: '装备工具',
      yard: '给木料场立起第一根柱',
      yardHint: '备好松枝和铜板，点长卷里的木料场开工。建成后能提高工作速度和经验收益。',
      yardGo: '场地长卷',
      trade: '换点铜板备工',
      tradeHint: '还差 {gap} 铜板。已选好 {qty} 根桑枝，核对金额后点直接出售。原木和松枝留作材料。',
      tradeGo: '去交易',
      meal: '带上第一份干粮',
      mealHint: '田作收豆子和豌豆，到灶台把豆子磨成豆粉，再加豌豆做豆面饼。',
      mealGo: '灶台备饭',
      fight: '拿下第一场胜利',
      fightHint: '先选普通难度，单挑一只草窠野兔，免门票。备饭可以稍后再做，食物要装进已装备的食盒才会生效。',
      fightGo: '出门迎战',
      learn: '读首胜秘籍，装进技能栏',
      learnHint: '到招式页阅读入门秘籍，再把已学的招式装入空位。只有装入技能栏才会在战斗中施放。',
      learnGo: '研习招式',
      cuffSupply: '备料做踏风腕箍',
      cuffSupplyHint: '留好巡山交付给的出行用品，再补采腕箍所缺的原料。它能让拾柴和战斗都更快。',
      cuff: '用第一张图样做踏风腕箍',
      cuffHint: '去木作用巡山图样制作腕箍，完工后装在手腕。它同时加快拾柴和出手。',
      cuffGo: '木作制腕箍',
      cuffWaiting: '等待腕箍制成',
      cuffWaitingHint: '完工后到装备页装好手腕。',
      cuffWaitingGo: '查看木作',
      wearCuff: '戴上踏风腕箍',
      wearCuffHint: '选择手腕位置的踏风腕箍，穿戴后再去挑战。',
      wearCuffGo: '穿戴腕箍',
      practice: '单挑试手，先省下门票',
      practiceHint:
        '当前装备战力 {power}，下一位对手是{foe}（{strength}）。先做护具、佩戴装备、装好食盒。免费单挑能赢再向前，整轮首波就可能遇到灰鬃狼。',
      practiceGo: '准备免费单挑',
      outfitGo: '穿戴装备',
      sewGo: '缝纫护具',
      river: '在百工渡修一间铺子',
      riverHint: '先修好任意一家铺子的第一期。船坞会回赠原木，能用来交付巡山手札。随后可邀街坊同行，夜航赚潮签。',
      riverGo: '百工渡',
      trail: '交付第一章，领巡山图样',
      trailHint: '从拾柴手札开始，核对劳作次数、战功和交付材料。交付后领图样，战后研习另有采集提速。',
      trailGo: '巡山营地',
      ticket: '凑齐第一张门票',
      ticketHint: '整轮需要 {fee} 铜板，还差 {gap}。可直接卖出 {qty} 根桑枝。单挑仍然免费。',
      ticketGo: '去交易',
      ticketWood: '采些桑枝换门票',
      ticketWoodHint: '整轮还差 {gap} 铜板。补采桑枝后去交易，也可以继续免费单挑。',
      boss: '挑战青篱猎径的首领',
      bossHint: '先把首胜秘籍学会并装入技能栏，备好装备和补给。整轮 {fee} 铜板，首领在第十波。断崖虎涧的首领另有战斗蓝图。',
      bossGo: '挑战首领',
      master: '建成第一座满级场地',
      masterHint: '在长卷里挑一座常用工坊，点缺少的材料查工序，逐级扩建。',
      masterGo: '扩建场地',
      artisan: '把一件工作工具做到顶阶',
      artisanHint: '从装备查看工具所属工艺，逐阶提升，和同门场地搭配使用。',
      artisanGo: '查看工具',
    },
    en: {
      journey: 'Homestead journey',
      working: '{name} · In progress',
      stage0: 'Settle',
      stage1: 'Explore',
      stage2: 'Travel',
      stage3: 'Master',
      next: 'Up next',
      plan: 'Goal',
      cleared: 'Complete',
      reset: 'Current step',
      stock: 'Stock · {item} {n} / {target}',
      prepare: '{name} × {n}',
      optional: ' (optional)',
      rank: 'Current tier {n}',
      wood: 'Gather supplies for your axe',
      woodHint:
        'Gather each material at Mulberry Slope. Keep timber and pine twigs, and sell mulberry branches. Runs use the minimum yield.',
      timber: 'Collect pine twigs for the lumber yard',
      timberHint: 'Gather pine twigs with the axe equipped. You can explore during construction.',
      raise: 'Gather surplus branches',
      raiseHint: 'You need {gap} more coins. Collect mulberry branches to sell.',
      waiting: 'Finish the axe',
      waitingHint: 'Once finished, equip the axe in your work hand.',
      waitingGo: 'Woodwork',
      craft: 'Make your first axe',
      craftHint: 'Gather timber and pine twigs. Craft the axe in Woodwork and equip it in your work hand.',
      craftGo: 'Craft an axe',
      equip: 'Put your axe to work',
      equipHint: 'Once crafted, equip your axe in your work hand before cutting more wood.',
      equipGo: 'Equip tools',
      yard: 'Raise the lumber yard',
      yardHint: 'Bring twigs and coins to the yard on the scroll. A finished yard improves work speed and XP.',
      yardGo: 'Yard scroll',
      trade: 'Fund the work',
      tradeHint: 'You need {gap} more coins. Check the offer and sell {qty} mulberry branches directly. Keep timber and pine twigs.',
      tradeGo: 'Trade',
      meal: 'Pack a meal',
      mealHint: 'Harvest beans and peas. Grind the beans at the stove and add peas to make flatbread.',
      mealGo: 'Cook',
      fight: 'Win your first fight',
      fightHint: 'Try a free single fight against a rabbit on Normal. Food is optional. Put meals in an equipped lunchbox to use them.',
      fightGo: 'Battle',
      learn: 'Read and equip your first skill',
      learnHint: 'Read the book from your first victory, then add the learned skill to an empty slot to use it in battle.',
      learnGo: 'Skills',
      cuffSupply: 'Gather for a Windstep Cuff',
      cuffSupplyHint: 'Keep the field item from your chapter. Gather the remaining materials to boost woodcutting and attack speed.',
      cuff: 'Make your Windstep Cuff',
      cuffHint: 'Use the new pattern in Woodwork. Wear it on the wrist to boost woodcutting and attack speed.',
      cuffGo: 'Woodwork',
      cuffWaiting: 'Finish the cuff',
      cuffWaitingHint: 'When done, equip it on your wrist.',
      cuffWaitingGo: 'View work',
      wearCuff: 'Wear the Windstep Cuff',
      wearCuffHint: 'Select it in the wrist slot and equip it before fighting.',
      wearCuffGo: 'Equip cuff',
      practice: 'Practice before paying for a run',
      practiceHint:
        'Gear power {power}. Next up is {foe} ({strength}). Craft armor, equip gear and pack food. Try free duels first. A wolf can appear in the opening wave.',
      practiceGo: 'Prepare a free duel',
      outfitGo: 'Equip gear',
      sewGo: 'Sew armor',
      river: 'Rebuild a shop at the ferry',
      riverHint: 'Repair the first stage of any shop. The boatyard gives logs for your trail chapter. Then take a neighbor on a voyage.',
      riverGo: 'Ferry',
      trail: 'Follow a gathering trail',
      trailHint: 'Check woodcutting jobs, battle progress and materials. Turn in chapter one for a blueprint.',
      trailGo: 'Trail',
      ticket: 'Fund your first full run',
      ticketHint: 'A run costs {fee} coins. Sell {qty} mulberry branches for the missing {gap}. Duels are free.',
      ticketGo: 'Trade',
      ticketWood: 'Gather branches for the entry fee',
      ticketWoodHint: 'You need {gap} more coins. Gather branches to sell or keep dueling for free.',
      boss: 'Challenge the Hedgerow boss',
      bossHint:
        'Read and slot your first skill. Check gear and supplies. A run costs {fee} coins and ends with a boss on wave ten. The fourth hunting map awards combat blueprints.',
      bossGo: 'Boss fights',
      master: 'Fully upgrade a site',
      masterHint: 'Pick your favorite workshop and select missing items to follow their production chains.',
      masterGo: 'Expand',
      artisan: 'Master one work tool',
      artisanHint: 'Check your gear for its craft. Upgrade one tool all the way and pair it with the matching site.',
      artisanGo: 'Tools',
    },
  },
})
const choice = ref(null)
const stages = computed(() => (props.content?.actions ? journeyStages(props) : []))
const current = computed(() => stages.value.find((step) => !step.done) || stages.value.at(-1))
const active = computed(() => stages.value[choice.value] || current.value)
const continuingMeal = computed(() => props.mealRoute && stages.value[1]?.goals.find((step) => step.optional && !step.done))
const goal = computed(() => {
  const step = continuingMeal.value || active.value.goals.find((step) => !step.done && !step.optional) || active.value.goals[0]
  return step.next || step
})
const illustration = computed(() => {
  const key = {
    meal: 'COOKING',
    fight: 'WILD',
    practice: 'WILD',
    learn: 'WILD',
    cuffSupply: 'FORAGE',
    cuff: 'CRAFT',
    cuffWaiting: 'CRAFT',
    wearCuff: 'GEAR',
    river: 'RIVER',
    trail: 'TRAIL',
    boss: 'WILD',
    yard: 'YARD',
    master: 'YARD',
    artisan: 'GEAR',
    trade: 'TRADE',
    ticket: 'TRADE',
    ticketWood: 'WOOD',
    raise: 'TRADE',
    wood: 'WOOD',
    timber: 'WOOD',
    waiting: 'CRAFT',
  }[goal.value.name]
  return skillArt[key] || yardPageArt[key]
})
const running = computed(() => goal.value.action && props.currentAction?.code === goal.value.code)
const actionName = computed(() => {
  const row = props.content.actions.find((row) => row.code === goal.value.code)
  return locale.value === 'en' ? row?.nameEn : row?.name
})
</script>
<style scoped>
.journey-return {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 4px 12px;
  padding: 4px 0 8px;
  margin-bottom: 8px;
  border-bottom: 1px solid var(--color-border);
  font-size: 13px;
}
.journey-return button {
  color: var(--gs-accent);
  background: none;
  padding: 6px 0;
  border: 0;
  font: inherit;
  font-weight: 600;
  cursor: pointer;
}
.journal {
  margin-bottom: 20px;
  border-block: 1px solid var(--color-border);
  padding: 10px 0;
}
nav,
.steps,
.next,
.chapter {
  display: flex;
  align-items: center;
}
nav {
  gap: 4px;
}
.journal button {
  cursor: pointer;
  color: var(--gs-accent);
  background: none;
  border: 0;
  padding: 4px 6px;
  font-size: 13px;
}
.journal button:focus-visible {
  outline: 2px solid var(--gs-accent);
}
.chapter {
  gap: 7px;
  flex: 1;
  justify-content: center;
  position: relative;
}
.chapter b {
  font-weight: 500;
  line-height: 20px;
  width: 20px;
  border: 1px solid currentColor;
  border-radius: 50%;
}
.chapter:not(:last-child)::after {
  content: '';
  position: absolute;
  left: calc(50% + 45px);
  width: calc(100% - 86px);
  height: 1px;
  background: var(--color-border);
}
.chapter[aria-pressed='true'] b,
.journal .go {
  color: white;
  background: var(--gs-accent);
}
.chapter[aria-pressed='true'] span {
  font-weight: bold;
}
.next {
  margin: 9px 0 5px;
  gap: 14px;
  justify-content: space-between;
  background: rgba(var(--color-brand-rgb), 0.07);
  padding: 15px 18px;
  border-left: 3px solid var(--gs-accent);
}
.next div {
  flex: 1;
}
.task-art {
  flex: none;
  font-size: 58px;
  width: 68px;
  height: 68px;
  object-fit: contain;
}
.next div > span {
  font-size: 12px;
  color: var(--gs-accent);
  margin-right: 10px;
}
.next strong {
  font-size: 16px;
}
.next p {
  margin: 5px 0 0;
  font-size: 13px;
  line-height: 1.55;
  color: var(--color-text-secondary);
}
.next .stock {
  color: var(--gs-accent);
  font-weight: 600;
}
.journal .go {
  flex: none;
  padding: 10px 16px;
  max-width: 45%;
  border-radius: 5px;
  font-weight: 600;
}
.journal .go:hover {
  filter: brightness(0.93);
}
.steps {
  gap: 5px;
  flex-wrap: wrap;
}
.steps button:hover {
  text-decoration: underline;
}
@container (max-width:540px) {
  .chapter {
    gap: 3px;
  }
  .chapter::after {
    display: none;
  }
  .journal button.chapter {
    font-size: 12px;
    padding: 4px 0;
  }
  .task-art {
    float: right;
    width: 43px;
    height: 43px;
    font-size: 36px;
    margin-left: 6px;
  }
  .next {
    display: block;
    padding: 10px 12px;
  }
  .journal .go {
    margin-top: 8px;
    max-width: 100%;
    padding: 8px 12px;
  }
}
</style>
