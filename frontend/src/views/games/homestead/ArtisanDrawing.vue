<template>
  <div class="tools" aria-hidden="true">
    <template v-if="game.skill === 'CRAFT'">
      <img class="plank" src="@/assets/games/homestead/hands/artisan/beam.webp" alt="" />
      <img class="rack" src="@/assets/games/homestead/hands/artisan/beam.webp" alt="" />
      <i v-for="(x, shape) in jointX" :key="'hole' + shape" class="cut slot" :data-shape="shape" :style="at(x, 128)" />
      <i
        v-for="(shape, i) in game.pieces"
        :key="shape"
        class="cut piece"
        :class="{ lifted: game.picked === i, dragging: drag?.n === i, joined: game.joints.includes(shape) }"
        :data-shape="shape"
        :style="jointPosition(shape, i)"
      />
    </template>
    <template v-else-if="game.skill === 'SEWING'">
      <img class="hoop" src="@/assets/games/homestead/hands/artisan/hoop.webp" alt="" />
      <img class="bobbin" src="@/assets/games/homestead/hands/artisan/bobbin.webp" alt="" />
      <div class="blossom">
        <i
          v-for="(_, i) in needlePoints"
          :key="i"
          class="petal"
          :class="{ stitched: game.holes.indexOf(i) < game.step }"
          :style="{ transform: 'rotate(' + 45 * i + 'deg)' }"
        />
      </div>
      <i v-for="([x, y], i) of needlePoints" :key="i" class="eye" :class="{ lit: game.holes[game.step] === i }" :style="at(x, y)" />
      <template v-if="!game.done">
        <i class="thread" :style="thread" />
        <i class="needle" :style="at(...needle)" />
      </template>
    </template>
    <template v-else-if="game.skill === 'SMITH'">
      <img class="rack" src="@/assets/games/homestead/hands/artisan/beam.webp" alt="" />
      <img class="anvil" src="@/assets/games/homestead/hands/artisan/anvil.webp" alt="" />
      <img class="flames" src="@/assets/games/homestead/hands/artisan/embers.webp" :style="{ opacity: 0.78 + game.heat / 460 }" alt="" />
      <img
        :key="'bellows' + swing"
        class="bellows"
        :class="{ pump: swing && position === -1 }"
        src="@/assets/games/homestead/hands/artisan/bellows.webp"
        alt=""
      />
      <img class="pail" src="@/assets/games/homestead/hands/artisan/bucket.webp" alt="" />
      <img class="billet" :class="{ quenched: game.done }" :style="steel" src="@/assets/games/homestead/hands/artisan/blade.webp" alt="" />
      <template v-if="!game.done">
        <i v-if="game.step < game.strikes.length" class="lit mark" :style="at(hammerX, 212)" />
        <i v-else class="lit mark" :style="at(570, 224)" />
        <img
          v-if="hammerX !== undefined || impact !== null"
          :key="'hammer' + swing"
          class="hammer"
          :class="{ swing: swing && position >= 0 }"
          :style="at(impact ?? hammerX, 143)"
          src="@/assets/games/homestead/hands/artisan/hammer.webp"
          alt=""
        />
        <div v-if="impact !== null && !game.hint" :key="swing" class="sparks" :style="at(impact, 212)">
          <i v-for="n in 9" :key="n" :style="{ transform: 'rotate(' + (n * 21 - 107) + 'deg)' }" />
        </div>
      </template>
      <i v-else class="steam" :style="at(567, 180)" />
    </template>
    <template v-else>
      <img class="rack cabinet" src="@/assets/games/homestead/hands/artisan/beam.webp" alt="" />
      <div class="balance" :style="{ '--angle': -Math.atan(tilt / 140) + 'rad', '--rise': tilt / 2.54 + '%' }">
        <i class="stand" /><i class="beam" /><i class="pan-left" /><i class="pan-right" />
      </div>
      <img class="weight" :style="at(190, 120 + tilt)" src="@/assets/games/homestead/hands/artisan/weight.webp" alt="" />
      <img
        v-for="(i, n) in game.portions"
        :key="n"
        class="portion"
        :style="at(470 + ((n % 3) - 1) * 19, 166 - tilt - 8 * Math.floor(n / 3))"
        :src="bowls[i]"
        alt=""
      />
      <img class="furnace" src="@/assets/games/homestead/hands/artisan/furnace.webp" alt="" />
      <img v-for="(src, i) in bowls" :key="src" class="bowl" :style="at(jointX[i], 310)" :src="src" alt="" />
      <i v-if="game.done" class="steam" :style="at(330, 125)" />
    </template>
  </div>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { balanceTilt, jointX, needlePoints, strikeX } from './artisanBench'
import leaves from '@/assets/games/homestead/hands/artisan/leaves.webp'
import berries from '@/assets/games/homestead/hands/artisan/berries.webp'
import roots from '@/assets/games/homestead/hands/artisan/roots.webp'
const props = defineProps({ game: Object, drag: Object, swing: Number, position: Number })
const bowls = [leaves, berries, roots]
const tilt = computed(() => balanceTilt(props.game))
const at = (x, y) => ({ left: x / 6.6 + '%', top: y / 4.2 + '%' })
function jointPosition(shape, i) {
  if (props.game.joints.includes(shape)) return at(jointX[shape], 128)
  if (props.drag?.n === i) return at(props.drag.x, props.drag.y)
  return at(jointX[i], props.game.picked === i ? 282 : 301)
}

const needle = computed(() => (props.drag ? [props.drag.x, props.drag.y] : needlePoints[props.game.holes[props.game.step]]))
const thread = computed(() => {
  const [x, y] = needlePoints[props.game.holes[props.game.step - 1]] || [66, 260]
  const [xx, yy] = needle.value
  return { ...at(x, y), width: Math.hypot(xx - x, yy - y) / 6.6 + '%', transform: 'rotate(' + Math.atan2(yy - y, xx - x) + 'rad)' }
})

const hammerX = computed(() => strikeX[props.game.strikes[props.game.step]])
const impact = ref(null)
// 下一锤的落点先亮起，保留上一次锤击的位置直到火星散开。
watch(
  () => props.swing,
  (_, __, cleanup) => {
    impact.value = null
    if (props.game.skill !== 'SMITH' || props.position < 0) return
    impact.value = strikeX[props.position]
    const timer = setTimeout(() => {
      impact.value = null
    }, 300)
    cleanup(() => clearTimeout(timer))
  },
)
const steel = computed(() => {
  const { step, heat, done } = props.game
  if (done) return {}
  return {
    width: 44 + step * 1.6 + '%',
    filter:
      'sepia(' + heat + '%) saturate(' + (1 + heat / 8) + ') hue-rotate(-32deg) drop-shadow(0 1px 5px rgb(252 89 12 / ' + heat + '%))',
  }
})
</script>
<style scoped>
.tools {
  position: absolute;
  inset: 0;
  pointer-events: none;
  filter: drop-shadow(0 6px 5px #34190485);
}
.tools img,
.tools i,
.tools div {
  position: absolute;
  display: block;
  box-sizing: border-box;
  margin: 0;
  padding: 0;
}
.tools img {
  max-width: none;
  object-fit: fill;
}
/* 木案和榫头共用同一块木料的纹理，正反切面使用同一轮廓。 */
.plank {
  left: 1.5%;
  width: 97%;
  height: 46%;
  top: 7%;
}
.rack {
  left: 1%;
  width: 98%;
  height: 21%;
  bottom: 3%;
  filter: brightness(0.77);
}
.cut {
  width: 18%;
  height: 24%;
  transform: translate(-50%, -50%);
}
.cut::before,
.cut::after {
  content: '';
  position: absolute;
  inset: 0;
  background: url('@/assets/games/homestead/hands/artisan/grain.webp') center / 115% 115%;
  clip-path: var(--edge);
}
.cut[data-shape='0'] {
  --edge: polygon(5% 0, 95% 0, 76% 57%, 100% 57%, 100% 100%, 0 100%, 0 57%, 24% 57%);
}
.cut[data-shape='1'] {
  --edge: polygon(
    0 100%,
    0 57%,
    16% 57%,
    16% 36%,
    17% 27%,
    20% 19%,
    25% 12%,
    32% 6%,
    40% 2%,
    50% 0,
    60% 2%,
    68% 6%,
    75% 12%,
    80% 19%,
    83% 27%,
    84% 36%,
    84% 57%,
    100% 57%,
    100% 100%
  );
}
.cut[data-shape='2'] {
  --edge: polygon(32% 0, 68% 0, 68% 29%, 100% 29%, 100% 71%, 68% 71%, 68% 100%, 32% 100%, 32% 71%, 0 71%, 0 29%, 32% 29%);
}
.slot {
  filter: drop-shadow(0 2px 1px #ffda8b) drop-shadow(0 -2px 1px #3a1503);
}
.slot::before {
  filter: brightness(0.12);
}
.slot::after {
  transform: translateY(4%) scale(0.91);
  filter: brightness(0.24);
}
.piece {
  filter: drop-shadow(0 5px 3px #241103a1);
}
.piece::before {
  transform: translateY(12%);
  filter: brightness(0.52);
}
.piece::after {
  box-shadow:
    inset 0 2px 0 #fff8cc,
    inset 0 -3px 1px #df9642;
}
.piece.lifted {
  z-index: 2;
  filter: drop-shadow(0 0 8px #fff4a8) drop-shadow(0 7px 3px #361603);
}
.piece.joined::before {
  transform: none;
}
.piece.joined {
  transform: translate(-50%, -50%) scale(0.92);
  filter: brightness(0.91);
}
/* 绣绷的中心对准针位环圆心。每瓣的丝线随落针从虚线变为金绣。 */
.hoop {
  width: 58%;
  height: 100%;
  left: 21%;
  top: -4%;
}
.bobbin {
  width: 22%;
  height: 33%;
  left: 0;
  top: 50%;
  transform: rotate(-25deg);
}
.blossom {
  width: 44%;
  height: 69%;
  left: 28%;
  top: 15.5%;
}
.blossom::after {
  content: '';
  position: absolute;
  inset: 44%;
  border-radius: 50%;
  background: radial-gradient(circle at 35% 31%, #fff5b0, #ba5c18 42%, #662406 61%, #ffdb6f 67%, #9f5122);
  box-shadow: 0 0 9px #ffa72e9c;
}
.petal {
  width: 32%;
  height: 50%;
  left: 34%;
  transform-origin: 50% 100%;
}
.petal::before {
  content: '';
  position: absolute;
  width: 88%;
  height: 56%;
  left: 6%;
  top: 20%;
  transform: rotate(45deg);
  border-radius: 6% 88%;
  border: 1.5px dashed #d1dba79c;
}
.petal.stitched::before {
  border: 1px solid #fff4b1;
  box-shadow:
    inset 1px 1px 4px #ffc94a,
    0 1px 1px #74330b;
  background:
    repeating-linear-gradient(45deg, transparent 0 2px, #ffdb8d9c 2px 3px),
    linear-gradient(45deg, #8b240a, #ffb649 40%, #fff2a1 50%, #f28227 60%, #a93207);
}
.eye,
.mark {
  width: 2.55%;
  aspect-ratio: 1;
  border: 1.5px solid #ffd586;
  border-radius: 50%;
  transform: translate(-50%, -50%);
  background: #130e0a;
  box-shadow: 0 1px 3px #4e291c;
}
.eye.lit,
.mark {
  width: 8.5%;
  background: radial-gradient(#fff4a3 5%, #ffa72f73 22%, #ffd05918 42%, #ffed97a8);
  border: 2px solid #ffffb3;
  box-shadow:
    0 0 8px 3px #ffb13b8a,
    inset 0 0 3px #fff9b8;
}
.needle {
  width: 15%;
  height: 1.45%;
  transform-origin: left center;
  transform: rotate(-37deg);
  border-radius: 100% 24% 24% 100%;
  background: linear-gradient(#fbfff4, #ffe9a7 27%, #9f8052 65%, #4e3418);
  box-shadow: 0 1px 1px #291401;
}
.thread {
  height: 3%;
  transform-origin: left top;
  border-bottom: 2px solid #ffe18f;
  border-radius: 0 0 50% 50%;
  filter: drop-shadow(0 1px 1px #854510);
}

.anvil {
  width: 46%;
  height: 39%;
  left: 27%;
  top: 51%;
}
.flames {
  width: 24%;
  height: 37%;
  left: 2%;
  top: 33%;
  transform-origin: 50% 100%;
}
.bellows {
  width: 31%;
  height: 29%;
  left: 0;
  top: 51%;
  transform: rotate(-17deg);
  transform-origin: 90% 50%;
}
.pail {
  width: 24%;
  height: 43%;
  left: 75%;
  top: 39%;
}
.billet {
  left: 50%;
  top: 50.5%;
  height: 10%;
  transform: translate(-50%, -50%);
}
.billet.quenched {
  left: 86%;
  top: 50%;
  width: 30%;
  transform-origin: 0 50%;
  transform: rotate(-107deg);
}
.hammer {
  width: 29%;
  height: 24%;
  transform: translate(-13%, -50%);
  transform-origin: 90% 50%;
}
.sparks {
  width: 10%;
  aspect-ratio: 1;
  transform: translate(-50%, -50%);
}
.sparks i {
  height: 100%;
  width: 4%;
  left: 48%;
  top: -50%;
  transform-origin: 50% 100%;
  background: linear-gradient(transparent, #ffed9e 25%, #ff7b12 45%, transparent 56%);
  filter: drop-shadow(0 1px 3px #ffd51c);
}
/* 从一张秤上分出支座、横梁和两个秤盘，升降秤盘时底座保持水平。 */
.balance {
  --rise: 0%;
  --angle: 0rad;
  width: 67%;
  height: 60.5%;
  top: 1%;
  left: 16.5%;
}
.cabinet {
  height: 37%;
}
.balance i {
  inset: 0;
  background: url('@/assets/games/homestead/hands/artisan/balance.webp') center / 100% 100% no-repeat;
}
.stand {
  clip-path: polygon(43% 0, 57% 0, 57% 79%, 85% 79%, 85% 100%, 15% 100%, 15% 79%, 43% 79%);
}
.beam {
  clip-path: polygon(7% 9%, 93% 9%, 93% 26%, 60% 26%, 60% 31%, 40% 31%, 40% 26%, 7% 26%);
  transform-origin: 50% 24%;
  transform: rotate(var(--angle));
}
.pan-left {
  clip-path: inset(25% 60% 24% 0);
  transform: translateY(var(--rise));
}
.pan-right {
  clip-path: inset(25% 0 24% 60%);
  transform: translateY(calc(-1 * var(--rise)));
}
.weight,
.portion,
.bowl {
  transform: translate(-50%, -50%);
  filter: drop-shadow(0 2px 3px #241103aa);
}
.weight {
  width: 8%;
}
.portion {
  width: 9%;
  clip-path: inset(0 0 62% 0 round 50% 50% 0 0);
}
.furnace {
  width: 25%;
  left: 37.5%;
  top: 30%;
}
.bowl {
  width: 19%;
  height: 25%;
}
.steam {
  width: 12%;
  height: 26%;
  transform: translate(-50%, -55%);
  background: radial-gradient(ellipse at 30% 65%, #fffc, transparent 36%), radial-gradient(ellipse at 68% 30%, #fffe, transparent 40%);
  filter: blur(4px);
}
@media (prefers-reduced-motion: no-preference) {
  .lit {
    animation: glow 1s ease-in-out infinite alternate;
  }
  .flames {
    animation: dance 0.48s ease-in-out infinite alternate;
  }
  .swing {
    animation: hit 0.3s ease-out;
  }
  .pump {
    animation: compress 0.31s ease-out;
  }
  .sparks {
    animation: sparks 0.3s ease-out forwards;
  }
  .petal.stitched::before {
    animation: sew 0.3s ease-out;
  }
  .piece:not(.dragging),
  .balance i,
  .weight,
  .portion,
  .billet {
    transition:
      transform 0.23s ease,
      left 0.23s ease,
      top 0.23s ease,
      width 0.23s ease;
  }
  .steam {
    animation: rise 0.75s ease-out forwards;
  }
  @keyframes glow {
    from {
      opacity: 0.7;
    }
    to {
      opacity: 1;
    }
  }
  @keyframes dance {
    to {
      transform: scale(0.94, 0.8);
    }
  }
  @keyframes hit {
    0% {
      transform: translate(-13%, -50%) rotate(21deg);
    }
    45% {
      transform: translate(-13%, -50%) rotate(-9deg);
    }
  }
  @keyframes compress {
    50% {
      transform: rotate(-17deg) scaleY(0.63);
    }
  }
  @keyframes sparks {
    0% {
      opacity: 0;
    }
    40% {
      opacity: 1;
    }
    100% {
      opacity: 0;
      transform: translate(-50%, -50%) scale(2);
    }
  }
  @keyframes sew {
    from {
      opacity: 0.25;
      scale: 0.63;
    }
  }
  @keyframes rise {
    from {
      opacity: 0.8;
    }
    to {
      transform: translate(-50%, -110%);
      opacity: 0;
    }
  }
}
@media (prefers-reduced-motion: reduce) {
  .sparks {
    display: none;
  }
}
</style>
