<template>
  <aside class="hs-dock">
    <!-- 常驻五段:背包 / 随身 / 任务装备 / 装备 / 属性。窄屏收成抽屉,内容不变。 -->
    <section class="hs-dock-sec">
      <button type="button" class="hs-dock-head" :aria-expanded="openSec.bag" @click="openSec.bag = !openSec.bag">
        <span>{{ $t('games.homestead.bag') }}</span>
        <em>{{ $t('games.homestead.kinds', { n: itemKinds }) }}</em>
      </button>
      <div v-if="openSec.bag" class="hs-dock-body">
        <p v-if="!bagGroups.length" class="hs-dock-empty">{{ $t('games.homestead.dock.empty') }}</p>
        <template v-for="group in bagGroups" :key="group.category">
          <h3 class="hs-dock-sub">{{ $t('games.homestead.category.' + group.category) }}</h3>
          <div v-for="item in group.rows" :key="item.code" class="hs-dock-row">
            <span class="hs-dock-name">{{ item.name }}</span>
            <b class="hs-dock-qty">×{{ compact(item.qty) }}</b>
            <span class="hs-dock-acts">
              <button type="button" class="hs-dock-act" @click="$emit('open-qty', item, 'SELL')">
                {{ $t('games.homestead.sell') }}
              </button>
              <button v-if="item.consumable" type="button" class="hs-dock-act" @click="$emit('open-qty', item, 'USE')">
                {{ $t('games.homestead.use') }}
              </button>
              <button
                v-if="carryBagOf(item.code)"
                type="button"
                class="hs-dock-act is-pack"
                :disabled="busy"
                @click="packCarry(carryBagOf(item.code), item.code, 1)"
              >
                {{ $t('games.homestead.carry.add') }}
              </button>
            </span>
          </div>
        </template>
      </div>
    </section>

    <section class="hs-dock-sec">
      <button type="button" class="hs-dock-head" :aria-expanded="openSec.carry" @click="openSec.carry = !openSec.carry">
        <span>{{ $t('games.homestead.carry.title') }}</span>
        <em>{{ carrySlotsText }}</em>
      </button>
      <div v-if="openSec.carry" class="hs-dock-body">
        <CarryDock
          v-if="carryBags.length"
          class="hs-dock-carry"
          :bags="carryBags"
          :carryables="carryables"
          :auto-used-text="carryAutoText"
          :busy="busy"
          @pack="packCarry"
          @unpack="unpackCarry"
          @use="useCarry"
        />
      </div>
    </section>

    <section class="hs-dock-sec">
      <button type="button" class="hs-dock-head" :aria-expanded="openSec.task" @click="openSec.task = !openSec.task">
        <span>{{ $t('games.homestead.quest.taskGear') }}</span>
        <em>{{ taskWornText }}</em>
      </button>
      <div v-if="openSec.task" class="hs-dock-body">
        <TaskGearStrip v-bind="{ taskGearRows, busy, wearTaskGear, unwearTaskGear }" />
      </div>
    </section>

    <section class="hs-dock-sec">
      <button type="button" class="hs-dock-head" :aria-expanded="openSec.gear" @click="openSec.gear = !openSec.gear">
        <span>{{ $t('games.homestead.gear.title') }}</span>
        <em>{{ wornText }}</em>
      </button>
      <div v-if="openSec.gear" class="hs-dock-body">
        <button v-for="slot in slotRows" :key="slot.code" type="button" class="hs-dock-row is-slot" @click="$emit('open-pane', 'GEAR')">
          <span class="hs-dock-name">{{ slot.name }}</span>
          <template v-if="slot.gear">
            <b class="hs-dock-gear" :class="'is-' + slot.gear.quality.toLowerCase()">{{ slot.gear.name }}</b>
            <em class="hs-dock-power">{{ slot.gear.power }}</em>
          </template>
          <span v-else class="hs-dock-none">{{ $t('games.homestead.slotEmpty') }}</span>
        </button>
        <button type="button" class="hs-dock-jump" @click="$emit('open-pane', 'GEAR')">
          {{ $t('games.homestead.dock.jumpGear') }}
        </button>
      </div>
    </section>

    <section class="hs-dock-sec">
      <button type="button" class="hs-dock-head" :aria-expanded="openSec.attr" @click="openSec.attr = !openSec.attr">
        <span>{{ $t('games.homestead.dock.attrs') }}</span>
        <em>{{ power }}</em>
      </button>
      <div v-if="openSec.attr" class="hs-dock-body">
        <p class="hs-dock-stat">
          <span>{{ $t('games.homestead.power') }}</span>
          <b>{{ compact(power) }}</b>
        </p>
        <p class="hs-dock-stat">
          <span>{{ $t('games.homestead.gear.attrsShort', { atk: attrsNow.atk || 0, def: attrsNow.def || 0, hp: attrsNow.hp || 0 }) }}</span>
        </p>
        <p v-if="questInfo" class="hs-dock-stat">
          <span>{{ $t('games.homestead.dock.taskSpeed') }}</span>
          <b>{{ bpToPercent(questInfo.taskSpeedBp) }}%</b>
        </p>
        <p v-if="questInfo" class="hs-dock-stat">
          <span>{{ $t('games.homestead.dock.taskDamage') }}</span>
          <b>{{ bpToPercent(questInfo.taskDamageBp) }}%</b>
        </p>
      </div>
    </section>
  </aside>
</template>

<script setup>
// 右栏常驻五段(计划 §12.1):桌面容器够宽时常驻第三列,窄屏由页面收成抽屉。
// 只做展示与快速操作:卖/用跳到「物品」页并打开数量选择器,装备段跳「装备」页,穿脱与打包直接调页面回调。
import { computed, ref } from 'vue'
import CarryDock from '@/components/games/CarryDock.vue'
import TaskGearStrip from './TaskGearStrip.vue'

const props = defineProps({
  attrsNow: null,
  bagGroups: null,
  bpToPercent: null,
  busy: null,
  carryAutoText: null,
  carryBags: null,
  carryables: null,
  compact: null,
  itemKinds: null,
  packCarry: null,
  power: null,
  questInfo: null,
  slotRows: null,
  taskGearRows: null,
  unpackCarry: null,
  unwearTaskGear: null,
  useCarry: null,
  wearTaskGear: null,
})
defineEmits(['open-qty', 'open-pane'])

const openSec = ref({ bag: true, carry: true, task: true, gear: true, attr: true })
const carryBagOf = (code) => {
  const row = props.carryables.find((one) => one.code === code)
  if (!row) return ''
  return row.category === 'DRINK' ? 'DRINK' : 'FOOD'
}
/** 袋口写「食 3/4 · 饮 1/2」:和顶栏口径一致 */
const carrySlotsText = computed(() => props.carryBags.map((bag) => `${bag.label} ${bag.slots.length}/${bag.cap}`).join(' · '))
const taskWornText = computed(() => `${props.taskGearRows.filter((row) => row.worn).length}/3`)
const wornText = computed(() => `${props.slotRows.filter((slot) => slot.gear).length}/${props.slotRows.length}`)
</script>
