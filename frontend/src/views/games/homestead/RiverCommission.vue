<template>
  <section class="commission" v-if="task">
    <header>
      <strong>{{ t(route.code + '.name') }}</strong>
      <span v-if="sailing">{{ task.progress }}/{{ task.goal }}</span>
      <span v-else-if="task.completed">✓ {{ t('clears', { n: task.completed }) }}</span>
      <span v-else>{{ t('optional') }}</span>
    </header>
    <p v-if="sailing && task.progress >= task.goal">{{ t('ready') }}</p>
    <p v-else>{{ t(route.code + '.hint') }}</p>
    <progress v-if="sailing" :value="task.progress" :max="task.goal" :aria-label="t(route.code + '.name')" />
    <template v-else>
      <button type="button" class="material" @click="$emit('inspect', task.material)">
        <MaterialIcon :code="task.material" />
        {{ t('reward', { item: itemName(task.material), n: stock }) }} ↗
      </button>
      <div class="prizes">
        <div>
          <strong><GearIcon :code="task.gear" /> {{ local('gearName') }}</strong>
          <span>{{ skillName(task.gather) }} · {{ $t('games.homestead.river.' + task.effect) }} +{{ task.bp / 100 }}%</span>
          <button v-if="task.completed" type="button" class="hs-mini" :disabled="busy" @click="$emit('blueprint', task.blueprint)">
            {{ t('craft') }} ↗
          </button>
          <small v-else>{{ t('gear') }}</small>
        </div>
        <div>
          <strong>{{ local('art') }}</strong>
          <span>{{ skillName(task.process) }} · {{ $t('games.homestead.river.' + task.bonus) }} +{{ task.bonusBp / 100 }}%</span>
          <small v-if="task.studied">✓ {{ t('learned') }}</small>
          <button v-else-if="task.completed && stock" type="button" class="hs-mini" :disabled="busy" @click="$emit('study', route.code)">
            {{ t('study', { item: itemName(task.material) }) }}
          </button>
          <small v-else>{{ t(task.completed ? 'again' : 'art') }}</small>
        </div>
      </div>
    </template>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import MaterialIcon from './MaterialIcon.vue'
import GearIcon from './GearIcon.vue'
const props = defineProps({ route: Object, inventory: Object, itemName: Function, skillName: Function, sailing: Boolean, busy: Boolean })
defineEmits(['inspect', 'blueprint', 'study'])
const task = computed(() => props.route.commission)
const stock = computed(() => props.inventory[task.value.material] || 0)
const local = (key) => task.value[key + (locale.value.startsWith('en') ? 'En' : '')]
const { t, locale } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      optional: '可选委托',
      clears: '完成 {n} 次',
      ready: '目标已达成，走到终点即可交付。提前靠岸不计。',
      reward: '达标到岸得 {item} ×2 · 已有 {n}',
      craft: '查看制作图样',
      gear: '首次交付解锁装备图样',
      art: '首次交付解锁技法蓝图',
      learned: '已研习 · 永久生效',
      study: '用 1 份{item}研习',
      again: '再次完成委托可补足素材',
      REEDS: { name: '掌灯人的试航', hint: '第二段先在驿站歇脚，再选一次涉险。船夫会护送你通过急弯。' },
      LOOM: { name: '织娘的三色结', hint: '同一趟船分别选一次稳行、涉险、相助。相助前记得备好所需物资。' },
      KILN: { name: '窑工托运', hint: '途中让船货达到 6 件。稳行收 1 件，相助收得更多，之后损失不影响记录。' },
      HERON: { name: '鹭洲义诊', hint: '途中选两次相助，把物资送给两岸求助的人。邀禾娘同行可以节省物资。' },
      STARS: { name: '校准双星', hint: '第二段打开引灯过闸，一次点亮至少两盏灯并提交。今日已领潮签也能交。' },
      BELL: { name: '两响归港', hint: '途中成功涉险两次。第二段歇脚能保一次成功，擅长识水势的同行者也能帮忙。' },
    },
    en: {
      optional: 'Optional errand',
      clears: 'Completed {n} times',
      ready: 'Goal met. Reach the destination to deliver it. Early landing does not count.',
      reward: 'Earn 2 × {item} on delivery · Owned {n}',
      craft: 'View crafting pattern',
      gear: 'First delivery unlocks the gear pattern',
      art: 'First delivery unlocks the technique',
      learned: 'Mastered · Permanent',
      study: 'Study with 1 × {item}',
      again: 'Repeat this errand for more material',
      REEDS: { name: 'The lamplighter’s trial', hint: 'Rest at the inn on leg two, then take a risk. The pilot guarantees a safe turn.' },
      LOOM: { name: 'Three-colour knot', hint: 'Take each path once on this trip. Go steady, risk it and help with supplies.' },
      KILN: {
        name: 'Kiln freight',
        hint: 'Hold six cargo at once. Helping earns more than steady travel. Later losses do not count against you.',
      },
      HERON: { name: 'Island clinic', hint: 'Help twice on this trip. Bring Madam He to save supplies.' },
      STARS: {
        name: 'Twin stars',
        hint: 'On leg two, submit a lantern crossing with at least two lights. Prior ticket rewards do not matter.',
      },
      BELL: {
        name: 'Two bells home',
        hint: 'Succeed on two risky moves. Rest on leg two to guarantee one. Bring a companion who can read the current.',
      },
    },
  },
})
</script>

<style scoped>
.commission {
  border: 1px solid var(--hs-line);
  border-radius: var(--hs-radius);
  padding: 12px;
  display: grid;
  gap: 8px;
  background: var(--hs-paper);
}
.commission header,
.prizes strong,
.material {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.commission header {
  justify-content: space-between;
}
.commission p {
  margin: 0;
  line-height: 1.55;
}
.commission progress {
  width: 100%;
  height: 7px;
  accent-color: var(--gs-accent);
}
.material {
  background: none;
  border: none;
  padding: 0;
  cursor: pointer;
  color: inherit;
  text-align: start;
}
.prizes {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 190px), 1fr));
  gap: 10px;
}
.prizes > div {
  display: grid;
  justify-items: start;
  gap: 5px;
  border-top: 1px solid var(--hs-line);
  padding-top: 8px;
}
.prizes span,
.commission header span,
.prizes small {
  font-size: 13px;
}
</style>
