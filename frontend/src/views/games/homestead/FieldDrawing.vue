<template>
  <div class="paint" aria-hidden="true">
    <template v-if="state.skill === 'FORAGE'">
      <img class="ground" :src="tray" alt="" />
      <FieldSprig
        v-for="(kind, id) in state.kinds"
        :key="id"
        class="piece sprig"
        :kind="kind + (state.tier >= 7 ? 3 : 0)"
        :style="place(herbPoint(id))"
        :class="{ lifted: state.picked.includes(id), wrong: hit?.id === id && hit.feedback === 'mismatch' }"
      />
    </template>

    <template v-else-if="state.skill === 'STONE'">
      <img class="ground" :class="{ mirror: state.mirror }" :src="lode" :style="{ filter: ores[state.tier - 1] }" alt="" />
      <template v-for="(point, id) of state.vein" :key="id">
        <div v-if="id === state.step" class="piece target" :style="place(point)">
          <img v-if="hit?.feedback !== 'cracked'" class="pick" :class="{ raised: holding }" :src="pick" alt="" />
        </div>
        <div v-else-if="id < state.step" class="piece chipped" :style="place(point)">
          <img v-for="n in 3" :key="n" :src="rock" alt="" />
        </div>
      </template>
      <div v-if="hit?.feedback === 'cracked'" class="piece debris" :key="hit.turn" :style="place(state.vein[hit.id])">
        <img v-for="n in 8" :key="n" :src="rock" alt="" :style="{ rotate: n * 45 + 'deg' }" />
      </div>
    </template>

    <template v-else-if="state.skill === 'RANCH'">
      <img class="ground" :src="pasture" alt="" />
      <span v-for="id of state.trail.slice(0, -1)" :key="id" class="piece tracks" :style="place(penPoint(id))" />
      <img v-for="id of state.blocks" :key="'rock' + id" class="piece boulder" :src="rock" :style="place(penPoint(id))" alt="" />
      <img v-for="spot of targets" :key="'feed' + spot.id" class="piece feed" :src="carrots" :style="place(spot.at)" alt="" />
      <div class="piece pet" :style="place(state.done ? [459, 97] : penPoint(state.position))">
        <FieldCreature :key="state.step" :class="{ hop: state.step }" :tier="state.tier" :right="state.right" />
      </div>
    </template>

    <template v-else>
      <img class="ground" :src="paddy" alt="" />
      <div v-for="id in [0, 1, 2]" :key="id" class="piece plot" :style="place(plotPoint(id))">
        <img class="soil" :src="state.tilled.includes(id) ? tilled : dry" alt="" />
        <img v-if="state.watered > id" class="soil grow" :src="sprouts" alt="" />
        <div v-else-if="state.sown.includes(id)" class="seeds">
          <i
            v-for="n in 9"
            :key="n"
            :style="{ left: 16 + (n % 3) * 26 + ((n * 11) % 8) + '%', top: 16 + Math.floor((n - 1) / 3) * 28 + '%' }"
          />
        </div>
        <img v-else-if="targets.some((spot) => spot.id === id)" class="tool" :src="state.tilled.includes(id) ? grain : hoe" alt="" />
        <img
          v-if="hit?.id === id && ['turned', 'seeded'].includes(hit.feedback)"
          :key="hit.turn"
          class="tool swing"
          :src="hit.feedback === 'turned' ? hoe : grain"
          alt=""
        />
      </div>
      <div class="piece gate" :class="{ open: holding, ready: state.sown.length === 3 && !state.done }" :style="place([68, 205])">
        <img :src="gate" alt="" />
      </div>
    </template>
  </div>
</template>

<script setup>
import { herbPoint, penPoint, plotPoint } from './fieldHands'
import FieldCreature from './FieldCreature.vue'
import FieldSprig from './FieldSprig.vue'
import tray from '@/assets/games/homestead/hands/field/tray.webp'
import lode from '@/assets/games/homestead/hands/field/lode.webp'
import pasture from '@/assets/games/homestead/hands/field/pasture.webp'
import paddy from '@/assets/games/homestead/hands/field/paddy.webp'
import rock from '@/assets/games/homestead/hands/field/rock.webp'
import carrots from '@/assets/games/homestead/hands/field/carrots.webp'
import pick from '@/assets/games/homestead/hands/field/pick.webp'
import dry from '@/assets/games/homestead/hands/field/dry.webp'
import tilled from '@/assets/games/homestead/hands/field/tilled.webp'
import sprouts from '@/assets/games/homestead/hands/field/sprouts.webp'
import gate from '@/assets/games/homestead/hands/field/gate.webp'
import hoe from '@/assets/games/homestead/hands/field/hoe.webp'
import grain from '@/assets/games/homestead/hands/field/grain.webp'

defineProps({ state: Object, targets: Array, holding: Boolean, hit: Object })
const place = ([x, y]) => ({ left: x / 5.4 + '%', top: y / 3.2 + '%' })
const ores = [
  'hue-rotate(-19deg)',
  'saturate(.25)',
  'none',
  'hue-rotate(135deg)',
  'hue-rotate(68deg)',
  'hue-rotate(-49deg)',
  'hue-rotate(-125deg)',
  'hue-rotate(154deg)',
  'saturate(1.3)',
]
</script>

<style scoped>
.paint {
  position: relative;
  width: 100%;
  height: 100%;
  pointer-events: none;
  filter: drop-shadow(1px 5px 5px #29160299);
}
.ground {
  position: absolute;
  inset: 1% 0;
  width: 100%;
  height: 98%;
}
.piece {
  position: absolute;
  translate: -50% -50%;
  object-fit: contain;
}
.sprig {
  width: 20%;
  height: 31%;
  filter: drop-shadow(2px 6px 3px #44241499);
}
.sprig:nth-child(odd),
.boulder:nth-child(even) {
  rotate: 9deg;
}
.lifted {
  opacity: 0;
}
.mirror {
  scale: -1 1;
}
.target {
  width: 13%;
  aspect-ratio: 1;
  box-sizing: border-box;
  border-radius: 50%;
  border: 3px solid #fff4bc;
  box-shadow:
    0 0 0 2px #8e451b,
    0 0 15px 4px #ffcd56,
    inset 0 0 12px 3px #ffbc23;
  background: #eca02447;
}
.pick {
  position: absolute;
  left: 36%;
  bottom: 21%;
  width: 162%;
  max-width: none;
  transform-origin: 83% 95%;
  filter: drop-shadow(0 3px 4px #251807);
}
.pick.raised {
  transform: rotate(38deg);
}
.chipped {
  width: 12%;
  height: 12%;
  border-radius: 50%;
  background: radial-gradient(ellipse, #110f0b 21%, #2c201dcc 46%, transparent 72%);
}
.chipped img {
  width: 36%;
  position: absolute;
  bottom: 2%;
  left: 0;
  filter: brightness(0.7);
}
.chipped img:nth-child(2) {
  left: 30%;
  bottom: 30%;
  width: 24%;
  rotate: 11deg;
}
.chipped img:last-child {
  left: 60%;
  width: 39%;
  rotate: -27deg;
}
.debris {
  width: 4%;
  aspect-ratio: 1;
}
.debris img {
  position: absolute;
  width: 100%;
  opacity: 0;
}
.boulder {
  width: 15%;
  height: 20%;
  filter: drop-shadow(0 4px 2px #2c2608ab);
}
.tracks {
  width: 3%;
  height: 5%;
  border-radius: 56%;
  background: #4f441883;
  box-shadow: 6px -9px 0 #4f441883;
}
.feed {
  width: 12%;
  height: 19%;
}
.pet {
  width: 17%;
  height: 25%;
  filter: drop-shadow(0 0 2px #fff3a7) drop-shadow(0 4px 3px #332511b3);
}
.pet img,
.gate img {
  width: 100%;
  height: 100%;
  object-fit: contain;
}
.plot {
  width: 32%;
  height: 26%;
  filter: drop-shadow(1px 4px 2px #421f0fcc);
}
.soil,
.seeds {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
}
.tool {
  position: absolute;
  left: 30%;
  top: 10%;
  width: 40%;
  height: 80%;
  object-fit: contain;
}
.tool,
.feed,
.gate.ready {
  filter: drop-shadow(0 0 2px white) drop-shadow(0 0 5px #ffdc61);
}
.gate {
  width: 20%;
  height: 25%;
}
.gate.open img {
  transform: translateY(-13%);
}
.gate.open::after {
  content: '';
  position: absolute;
  left: 33%;
  width: 37%;
  height: 41%;
  bottom: -1%;
  border-radius: 40%;
  background: repeating-linear-gradient(#fcffff1a 0%, #a7effed4 20%, #2b8aabb8 45%, #fcffff1a 50%);
  background-size: 100% 160%;
}
.seeds i {
  position: absolute;
  width: 7%;
  height: 11%;
  border-radius: 50% 12%;
  background: linear-gradient(145deg, #fff1ad 30%, #e09a25 75%);
  box-shadow: 1px 2px 2px #4e2913;
}
@media (prefers-reduced-motion: no-preference) {
  .lifted {
    animation: pluck 0.34s ease-out both;
  }
  .wrong {
    animation: rustle 0.28s ease-out;
  }
  .pick {
    transition: transform 0.23s ease-out;
  }
  .target,
  .feed,
  .gate.ready,
  .tool:not(.swing) {
    animation: shimmer 1.65s ease-in-out infinite;
  }
  .debris img {
    animation: scatter 0.35s ease-out both;
  }
  .pet {
    transition:
      left 0.2s linear,
      top 0.2s linear;
  }
  .hop {
    animation: bound 0.22s ease-out;
  }
  .grow,
  .seeds {
    animation: sprout 0.44s both;
  }
  .swing {
    animation: dig 0.36s ease-out both;
  }
  .gate.open::after {
    animation: pour 0.5s linear infinite;
  }
}
@keyframes pluck {
  from {
    opacity: 1;
  }
  to {
    opacity: 0;
    transform: translateY(-50%) rotate(25deg) scale(0.74);
  }
}
@keyframes rustle {
  25% {
    transform: translateX(-11%);
  }
  75% {
    transform: translateX(7%);
  }
}
@keyframes shimmer {
  50% {
    scale: 1.085;
  }
}
@keyframes scatter {
  from {
    transform: translateY(-30%);
    opacity: 1;
    filter: brightness(2);
  }
  to {
    transform: translateY(-380%) scale(0.6);
    opacity: 0;
  }
}
@keyframes bound {
  50% {
    transform: translateY(-19%);
  }
}
@keyframes sprout {
  from {
    transform: scale(0.6);
    opacity: 0;
  }
}
@keyframes dig {
  from {
    transform: rotate(14deg) translateY(-30%);
  }
  46% {
    transform: rotate(-25deg) translateY(3%);
  }
  to {
    opacity: 0;
  }
}
@keyframes pour {
  to {
    background-position-y: 133.33%;
  }
}
</style>
