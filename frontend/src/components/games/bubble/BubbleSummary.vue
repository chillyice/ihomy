<template>
  <div ref="summary" class="bb-summary">
    <div v-if="stars" class="bb-medals" role="img" :aria-label="text('stars', { n: stars })">
      <span v-for="i in 3" :key="i">
        <svg viewBox="0 0 100 104" aria-hidden="true">
          <path :d="star" fill="#072954" stroke="#52a4bc" stroke-width="3" />
          <g v-if="i <= stars" class="bb-medal">
            <path :d="star" fill="#d55a18" transform="translate(0 6)" />
            <path :d="star" fill="#ffb31e" stroke="#fff6ae" stroke-width="3" />
            <path d="M50 10 64 36 90 40 63 50 50 75 37 50 10 40 36 36Z" fill="#ffe750" />
            <path d="M50 11 50 50 36 36ZM50 50 90 40 69 60ZM50 50 30 60 23 84Z" fill="#fff69d" />
            <path d="M50 50 77 84 54 74 23 84Z" fill="#ffd234" />
            <path d="M34 22 37 34 49 37 37 40 34 53 31 40 19 37 31 34Z" fill="white" />
          </g>
        </svg>
      </span>
    </div>
    <div class="bb-total">
      <span>{{ text(coop ? 'team' : 'score') }}</span>
      <b>{{ state.score }}</b>
      <strong v-if="record">{{ text('record', { n: state.score - previousBest }) }}</strong>
      <span v-else-if="!coop && best > state.score">{{ text('best') }} {{ best }}</span>
    </div>
    <dl v-if="state.bestClear" class="bb-stats">
      <div>
        <dt>{{ text('highest') }}</dt>
        <dd>{{ state.bestCombo }}</dd>
      </div>
      <div>
        <dt>{{ text('biggest') }}</dt>
        <dd>{{ state.bestClear }}</dd>
      </div>
      <div v-if="state.tidePoints">
        <dt>{{ text('tideTotal') }}</dt>
        <dd>+{{ state.tidePoints }}</dd>
      </div>
    </dl>
  </div>
</template>
<script setup>
import { computed, onMounted, onBeforeUnmount, ref } from 'vue'
import { gsap } from 'gsap'

const props = defineProps({
  state: { type: Object, required: true },
  stars: Number,
  sound: { type: Object, required: true },
  text: { type: Function, required: true },
  coop: Boolean,
  previousBest: Number,
  best: Number,
})
const star = 'M44 9Q50 -2 56 9L68 32 92 36Q103 38 95 47L77 65 81 89Q83 99 73 94L50 83 27 94Q17 99 19 89L23 65 5 47Q-3 38 8 36L32 32Z'
const record = computed(() => !props.coop && props.previousBest > 0 && props.best === props.state.score && props.best > props.previousBest)
const summary = ref(null)
let entrance
onMounted(() => {
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  entrance = gsap.context(() => {
    const timeline = gsap.timeline()
    if (!reduced) timeline.from('.bb-total, .bb-stats', { scale: 0.88, opacity: 0, duration: 0.36, ease: 'back.out(1.8)', stagger: 0.08 })
    summary.value.querySelectorAll('.bb-medal').forEach((el, i) => {
      const start = 0.08 + i * 0.21
      if (!reduced) {
        timeline.from(el, { transformOrigin: '50% 50%', scale: 2, rotation: -22, opacity: 0, duration: 0.29, ease: 'back.out(1.9)' }, start)
      }
      timeline.call(() => props.sound.star(i + 1), [], start + 0.13)
    })
  }, summary.value)
})
onBeforeUnmount(() => entrance?.revert())
</script>
<style scoped>
.bb-medals {
  display: flex;
  justify-content: center;
  align-items: flex-end;
  gap: 0.32em;
  position: relative;
  margin: 0.9em auto 0.35em;
}
.bb-medals::before {
  content: '';
  position: absolute;
  inset: -35% 0 -45%;
  background: repeating-conic-gradient(#fff7ac52 0deg 5deg, transparent 6deg 17deg);
  mask-image: radial-gradient(ellipse, black, transparent 68%);
}
.bb-medals span {
  width: 3.5em;
  transform: rotate(-12deg);
  filter: drop-shadow(0 0.2em 0.18em #0026447a);
}
.bb-medals span:nth-child(2) {
  width: 4.35em;
  transform: translateY(-0.3em);
}
.bb-medals span:last-child {
  transform: rotate(12deg);
}
.bb-medals svg {
  display: block;
  overflow: visible;
}
.bb-total {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 0 0.6em;
  margin-top: 0.5em;
  font-size: 1.05em;
  font-weight: 700;
}
.bb-total b {
  color: #ffe978;
  text-shadow: 0 0.08em #ae5018;
  font-size: 2.1em;
  font-weight: 1000;
  line-height: 1.3;
}
.bb-total strong {
  background: linear-gradient(165deg, #ff6370, #d31d57);
  color: #fff7c0;
  padding: 0.15em 0.7em;
  font-size: 0.82em;
  border-radius: 2em;
  transform: rotate(-6deg);
  box-shadow: 0 0.18em #942354;
}
.bb-stats {
  display: flex;
  align-items: center;
  justify-content: space-evenly;
  margin: 0.9em 0 0;
  padding: 0.6em 0;
  background: #012c585e;
  border-radius: 1em;
  line-height: 1.22;
}
.bb-stats div {
  flex: 1;
  padding: 0 0.2em;
}
.bb-stats div + div {
  border-left: 1px solid #65c6ea61;
}
.bb-stats dt {
  color: #b8eaff;
  font-weight: 650;
  font-size: 0.86em;
}
.bb-stats dd {
  margin: 0.12em 0 0;
  font-weight: 900;
  font-size: 1.35em;
}
@container (height < 470px) {
  .bb-medals {
    font-size: 0.65em;
  }
  .bb-stats {
    margin-top: 0.4em;
    padding: 0.35em 0;
  }
}
</style>
