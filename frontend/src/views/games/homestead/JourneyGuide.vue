<template>
  <section v-if="active" class="journal" :aria-label="label('journey')">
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
        <p>{{ label(goal.name + 'Hint') }}</p>
        <p v-if="goal.need" class="stock">{{ label('stock', { item: itemName(goal.need.item), n: goal.have, target: goal.need.qty }) }}</p>
      </div>
      <button type="button" class="go" @click="$emit('go', goal)">
        {{ goal.action ? label('prepare', { name: actionName }) : label(goal.name + 'Go') }} <span aria-hidden="true">→</span>
      </button>
    </div>
    <div class="steps">
      <button type="button" v-for="step in active.goals" :key="step.name" @click="$emit('go', step.direct || step)">
        {{ step.done ? '✓ ' : '' }}{{ label(step.name + 'Go') }}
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
  riverRevision: Number,
  trailRevision: Number,
  victories: Number,
  campaign: Object,
  itemName: Function,
})
defineEmits(['go'])
const { t: label, locale } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      journey: '小院历程',
      stage0: '落脚',
      stage1: '初探',
      stage2: '远行',
      stage3: '精通',
      next: '下一步',
      plan: '阶段目标',
      cleared: '已达成',
      reset: '回到当前',
      stock: '还在备料 · {item} {n} / {target}',
      prepare: '去做「{name}」',
      craft: '做第一把拾柴斧',
      craftHint: '先在桑树坡收集小径原木和松枝。备齐后去木作做斧，装到工作主手，拾柴就能受益。',
      craftGo: '木作制斧',
      equip: '安顿好第一件工具',
      equipHint: '制斧完工后，到装备页把它装在工作主手，再回桑树坡拾柴。',
      equipGo: '装备工具',
      yard: '给木料场立起第一根柱',
      yardHint: '备好松枝和铜板，点长卷里的木料场开工。建成后能提高工作速度和经验收益。',
      yardGo: '场地长卷',
      trade: '换点铜板备工',
      tradeHint: '材料已经备齐，把多余的收获拿去交易，留足建造和制作要用的那份。',
      tradeGo: '去交易',
      meal: '带上第一份干粮',
      mealHint: '田作收豆子和豌豆，到灶台把豆子磨成豆粉，再加豌豆做豆面饼。',
      mealGo: '灶台备饭',
      fight: '拿下第一场胜利',
      fightHint: '从低阶对手开始，检查战斗装备和补给。先赢一场，再去挑战更强的对手。',
      fightGo: '出门迎战',
      river: '在百工渡修一间铺子',
      riverHint: '从船坞起步，顺着渡口指引试一次夜航。攒到潮签后，点亮能帮你采集的渡印。',
      riverGo: '百工渡',
      trail: '沿采集路线走一趟',
      trailHint: '挑一门常用的采集技能，从沿途发现入手，让下一趟采集更快。',
      trailGo: '巡山营地',
      boss: '击败首领，寻访蓝图',
      bossHint: '按首领招式更换装备和食物，查看掉落，选一张想带回工坊的蓝图。',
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
      stage0: 'Settle',
      stage1: 'Explore',
      stage2: 'Travel',
      stage3: 'Master',
      next: 'Up next',
      plan: 'Goal',
      cleared: 'Complete',
      reset: 'Current step',
      stock: 'Stock · {item} {n} / {target}',
      prepare: 'Open {name}',
      craft: 'Make your first axe',
      craftHint: 'Gather timber and pine twigs together. Craft the axe in Woodwork and equip it in your work hand.',
      craftGo: 'Craft an axe',
      equip: 'Put your axe to work',
      equipHint: 'Once crafted, equip your axe in your work hand before cutting more wood.',
      equipGo: 'Equip tools',
      yard: 'Raise the lumber yard',
      yardHint: 'Bring twigs and coins to the yard on the scroll. A finished yard improves work speed and XP.',
      yardGo: 'Yard scroll',
      trade: 'Fund the work',
      tradeHint: 'Trade surplus goods for coins. Keep enough supplies for crafting and construction.',
      tradeGo: 'Trade',
      meal: 'Pack a meal',
      mealHint: 'Harvest beans and peas. Grind the beans at the stove and add peas to make flatbread.',
      mealGo: 'Cook',
      fight: 'Win your first fight',
      fightHint: 'Check combat gear and supplies, then start with a low-level opponent.',
      fightGo: 'Battle',
      river: 'Rebuild a shop at the ferry',
      riverHint: 'Begin with the dock, follow the guide on your first voyage and earn a stamp to boost gathering.',
      riverGo: 'Ferry',
      trail: 'Follow a gathering trail',
      trailHint: 'Choose a favorite gathering skill and explore the trail for lasting speed bonuses.',
      trailGo: 'Trail',
      boss: 'Defeat a boss for blueprints',
      bossHint: 'Check the drops and match your gear and food to the boss moves.',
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
const goal = computed(() => {
  const step = active.value.goals.find((step) => !step.done) || active.value.goals[0]
  return step.next || step
})
const illustration = computed(() => {
  const key = {
    meal: 'COOKING',
    fight: 'WILD',
    river: 'RIVER',
    trail: 'TRAIL',
    boss: 'WILD',
    yard: 'YARD',
    master: 'YARD',
    artisan: 'GEAR',
    trade: 'TRADE',
  }[goal.value.name]
  return skillArt[key] || yardPageArt[key]
})
const actionName = computed(() => {
  const row = props.content.actions.find((row) => row.code === goal.value.code)
  return locale.value === 'en' ? row?.nameEn : row?.name
})
</script>
<style scoped>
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
