<template>
  <div class="hearth-art" aria-hidden="true">
    <div class="still" :class="{ working: pressed, flipping, done: phase === 'done', ruined: phase === 'burn' }">
      <div class="ground"></div>
      <template v-if="!brew">
        <img class="stove" src="@/assets/games/homestead/hands/hearth/stove.webp" alt="" />
        <div class="coals" :style="{ opacity: strength }">
          <img class="fire" src="@/assets/games/homestead/hands/hearth/flame.webp" alt="" />
        </div>
        <div class="blaze" :style="{ transform: 'scaleY(' + strength + ')' }">
          <img v-for="i in 3" :key="i" src="@/assets/games/homestead/hands/hearth/flame.webp" alt="" />
        </div>
        <div class="wok">
          <img class="iron" src="@/assets/games/homestead/hands/hearth/wok.webp" alt="" />
          <img v-if="stage" class="dish" src="@/assets/games/homestead/hands/hearth/food.webp" alt="" />
          <img class="spatula" src="@/assets/games/homestead/hands/hearth/spatula.webp" alt="" />
        </div>
        <div v-if="value > 25" class="steam"><i v-for="i in 5" :key="i"></i></div>
      </template>
      <template v-else>
        <img class="jar" src="@/assets/games/homestead/hands/hearth/jar.webp" alt="" />
        <div class="mouth" :class="{ water: !stage }" :style="{ height: (stage === 2 ? 9 : value * 0.11) + '%' }">
          <img v-if="stage" src="@/assets/games/homestead/hands/hearth/foam.webp" alt="" />
        </div>
        <template v-if="stage < 2">
          <div v-if="pressed" class="pour" :class="{ starter: stage }"></div>
          <img class="spout" src="@/assets/games/homestead/hands/hearth/pipe.webp" alt="" />
          <div class="measure">
            <i class="level" :class="{ starter: stage }" :style="{ transform: 'scaleY(' + value / 100 + ')' }"></i>
            <i class="mark" :style="{ bottom: low + '%', height: high - low + '%' }"></i>
          </div>
        </template>
        <template v-else>
          <div v-if="phase !== 'done'" class="froth" :style="{ opacity: pressed ? 0.38 : 1, transform: 'scaleY(' + value / 72 + ')' }">
            <i v-for="i in 8" :key="i" :style="{ left: 11 * i + '%', bottom: ((i * 17) % 43) + '%' }"></i>
          </div>
          <img
            class="lid"
            :style="{ transform: 'translateY(' + (phase === 'done' ? 0 : pressed ? -48 : -value * 0.19) + '%)' }"
            src="@/assets/games/homestead/hands/hearth/lid.webp"
            alt=""
          />
        </template>
      </template>
    </div>
  </div>
</template>
<script setup>
import { computed } from 'vue'
const props = defineProps({
  brew: Boolean,
  stage: Number,
  phase: String,
  pressed: Boolean,
  value: Number,
  low: Number,
  high: Number,
  flipping: Boolean,
})
const strength = computed(() => (props.phase === 'done' ? 0.05 : Math.min(1, 0.2 + props.value / 113)))
</script>
<style scoped>
.hearth-art {
  position: absolute;
  inset: 0;
  container-type: size;
  display: grid;
  place-items: center;
  pointer-events: none;
}
.still {
  width: min(100cqw, 114cqh);
  aspect-ratio: 1.14;
  position: relative;
  filter: drop-shadow(0 6px 6px #24170448);
}
.still :is(img, div, i) {
  display: block;
  position: absolute;
  user-select: none;
  max-width: none;
  pointer-events: none;
}
.ground {
  width: 85%;
  height: 17%;
  left: 7.5%;
  bottom: -3%;
  background: radial-gradient(ellipse, #251508db 6%, #2b1d0dad 36%, transparent 72%);
}
.stove {
  width: 51%;
  height: 59%;
  left: 24.5%;
  bottom: 0;
}
.coals {
  left: 36%;
  bottom: 10%;
  width: 29%;
  height: 22%;
  background: radial-gradient(ellipse, #ffb12b 7%, #ff4a00a1 48%, transparent 71%);
}
.fire {
  width: 81%;
  height: 100%;
  left: 9%;
  bottom: 5%;
  transform-origin: 50% 88%;
}
.blaze {
  left: 25%;
  width: 50%;
  height: 30%;
  top: 24%;
  transform-origin: center bottom;
}
.blaze img {
  width: 43%;
  height: 97%;
  bottom: 0;
  transform-origin: center bottom;
}
.blaze img:nth-child(2) {
  left: 30%;
  height: 91%;
  animation-delay: -0.24s;
}
.blaze img:nth-child(3) {
  right: 0;
  animation-delay: -0.37s;
}
.wok {
  left: 11%;
  width: 78%;
  top: 5%;
  height: 46%;
  transform-origin: center bottom;
}
.iron {
  width: 100%;
  height: 100%;
  inset: 0;
}
.dish {
  width: 62%;
  height: 55%;
  left: 19%;
  top: 20%;
  transform-origin: center bottom;
  filter: drop-shadow(0 3px 4px #2415078c);
}
.ruined .dish {
  filter: brightness(0.38) saturate(0.35);
}
.spatula {
  width: 51%;
  height: 83%;
  left: 44%;
  top: -19%;
  transform-origin: 15% 85%;
  transform: rotate(12deg);
  filter: drop-shadow(0 4px 3px #2b1b1544);
}
.steam {
  width: 50%;
  height: 30%;
  left: 25%;
  top: 3%;
  opacity: 0.66;
}
.steam i {
  width: 16%;
  height: 100%;
  border-radius: 50%;
  background: radial-gradient(ellipse, #ffffffa6, transparent 70%);
  opacity: 0.7;
  transform: rotate(-9deg);
}
.steam i:nth-child(2) {
  left: 22%;
  animation-delay: -0.7s;
}
.steam i:nth-child(3) {
  left: 48%;
  animation-delay: -1.1s;
}
.steam i:nth-child(4) {
  left: 62%;
  animation-delay: -0.3s;
}
.steam i:nth-child(5) {
  left: 85%;
  animation-delay: -1.4s;
}
.jar {
  width: 57%;
  height: 70%;
  left: 21.5%;
  bottom: 0;
}
.mouth {
  width: 30.3%;
  bottom: 60.5%;
  left: 34.85%;
  border-radius: 50%;
  overflow: hidden;
  max-height: 8.5%;
}
.mouth img {
  width: 100%;
  height: 100%;
  inset: 0;
}
.water {
  background: radial-gradient(ellipse, #457a73, #71cec1 66%, #e0f6da 82%);
}
.spout {
  left: 6%;
  top: 0;
  width: 38%;
  height: 24%;
}
.pour {
  left: 38%;
  top: 17%;
  width: 5.5%;
  height: 20%;
  border-radius: 50% 60% 8% 8%;
  transform: skewX(14deg);
  transform-origin: top;
  box-shadow: 0 2px 6px #fff4bb94;
}
.measure {
  width: 6.5%;
  height: 55%;
  left: 83%;
  top: 27%;
  border: 2px solid #e8c783;
  background: #173631ed;
  border-radius: 20px;
  box-shadow:
    0 2px 5px #2719089c,
    inset 0 0 3px 1px #232b1d;
}
.measure .level,
.pour {
  background: linear-gradient(to right, #468681, #eaffee 26%, #81d6cd 48%, #59b2b1 88%);
}
.measure .level {
  inset: 3px;
  transform-origin: center bottom;
  border-radius: 20px;
}
.measure .starter,
.pour.starter {
  background: linear-gradient(to right, #984721, #ffeb91 26%, #efb644 52%, #cd7220 91%);
}
.mark {
  left: -36%;
  width: 172%;
  box-sizing: border-box;
  border-block: 3px solid #fff4a8;
  background: #ffb32a5c;
  box-shadow: 0 2px 4px #5842148f;
}
.lid {
  left: 29%;
  top: 19%;
  width: 42%;
  height: 28%;
}
.froth {
  left: 32%;
  width: 36%;
  height: 14%;
  top: 25%;
  transform-origin: center bottom;
}
.froth i {
  width: 13%;
  aspect-ratio: 1;
  border-radius: 50%;
  background: radial-gradient(ellipse at 30% 20%, #fffef1, #ffca71aa 44%, #ffecb8);
  border: 1px solid #fffad4;
}
@media (prefers-reduced-motion: no-preference) {
  .fire,
  .blaze img {
    animation: flicker 0.33s ease-in-out infinite alternate;
  }
  .steam i {
    animation: rise 1.65s ease-in-out infinite;
  }
  .flipping .dish {
    animation: flip 0.5s ease;
  }
  .flipping .wok {
    animation: tilt 0.5s ease;
  }
  .working .spatula {
    animation: stir 0.63s ease-in-out infinite alternate;
  }
  .lid {
    transition: transform 0.14s ease-out;
  }
  .pour {
    animation: pour 0.19s linear infinite alternate;
  }
  .froth i {
    animation: foam 0.9s ease infinite alternate;
  }
  .froth i:nth-child(even) {
    animation-delay: -0.52s;
  }
}
@keyframes rise {
  from {
    opacity: 0;
    transform: translateY(25%);
  }
  40% {
    opacity: 0.95;
  }
  to {
    opacity: 0;
    transform: translateY(-46%) rotate(9deg);
  }
}
@keyframes flicker {
  to {
    transform: scale(0.92, 0.8) skew(5deg);
  }
}
@keyframes tilt {
  40% {
    transform: rotate(-8deg) translateY(-5%);
  }
}
@keyframes flip {
  45% {
    transform: translate(6%, -53%) rotate(9deg);
  }
}
@keyframes stir {
  to {
    transform: translate(-41%, -9%) rotate(3deg);
  }
}
@keyframes pour {
  to {
    transform: skewX(17deg) scaleX(0.78);
  }
}
@keyframes foam {
  to {
    transform: translateY(-42%) scale(0.6);
  }
}
</style>
