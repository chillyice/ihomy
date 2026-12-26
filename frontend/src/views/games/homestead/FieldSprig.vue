<template>
  <g stroke-linecap="round" stroke-linejoin="round" stroke="#42321e" stroke-width="1.5">
    <g v-if="kind === 3">
      <path d="M-45 38Q-61 8-42-44M42 37Q64 2 44-48M-51-13l-6-21m101 51 9-21" fill="none" stroke="#71432e" stroke-width="5" />
      <path d="M-40 20Q-63-1-57-30Q-30-13-40 20M43 32Q32 0 56-15Q60 8 43 32" fill="#489760" />
      <path d="M0-51L44-32L49 10L32 46L-20 45L-45 19L-46-27Z" fill="#31556a9e" stroke="#fff5d5" />
      <g fill="none" stroke="#e1fff9" stroke-width="1.6">
        <path d="M0 0L0-51M0 0L44-32M0 0L49 10M0 0L32 46M0 0L-20 45M0 0L-45 19M0 0L-46-27" />
        <path
          v-for="k in [0.26, 0.52, 0.78, 1]"
          :key="k"
          :transform="'scale(' + k + ')'"
          d="M0-51Q13-30 44-32Q36-10 49 10Q30 20 32 46Q10 30-20 45Q-20 25-45 19Q-32-3-46-27Q-20-20 0-51Z"
        />
      </g>
      <g fill="#e7fffb" stroke="#658ba0"><circle cx="-24" cy="-14" r="4" /><circle cx="37" cy="8" r="3" /><circle cy="-38" r="3" /></g>
    </g>
    <template v-else>
      <path d="M-5 49Q0 27-9 5Q-16-16-2-44M-5 31Q15 23 23-19M-7 12Q-22 8-34-18" fill="none" stroke-width="5" />
      <path d="M-5 49Q0 27-9 5Q-16-16-2-44M-5 31Q15 23 23-19M-7 12Q-22 8-34-18" fill="none" stroke="#88ac56" stroke-width="2.6" />
      <g
        v-for="([x, y, a, s], i) of [
          [-4, 38, -62, 0.95],
          [-4, 39, 57, 1.12],
          [-9, 9, -65, 1.07],
          [-5, 24, 17, 1.06],
          [15, 11, 53, 0.88],
          [-10, -16, -40, 0.76],
        ]"
        :key="i"
        :transform="'translate(' + x + ' ' + y + ') rotate(' + a + ') scale(' + s + ')'"
      >
        <path d="M0 0Q-16-10-12-24Q-7-35-5-45Q11-40 12-24Q14-8 0 0" :fill="i % 2 ? '#43845a' : '#538741'" />
        <path d="M0 0Q-1-15-5-45Q10-40 10-24Q12-8 0 0" :fill="i % 2 ? '#90b851' : '#b7d75e'" stroke="none" />
        <path d="M0 0L-4-38M-1-12L-9-24M-2-20L6-29" fill="none" stroke="#305d39" stroke-width="1.2" />
      </g>
      <g v-if="kind === 0">
        <path d="M-33-10L-30-26L-8-41L20-26L33-6" fill="none" stroke="#5d702f" stroke-width="3" />
        <g
          v-for="([x, y], i) in [
            [-27, -22],
            [-10, -37],
            [10, -28],
            [25, -18],
            [-16, -12],
            [4, -9],
            [20, 1],
          ]"
          :key="i"
          :transform="'translate(' + x + ' ' + y + ')'"
        >
          <circle r="11" fill="#a1392a" /><circle cx="-1" cy="-2" r="9" fill="#ed4930" stroke="none" /><ellipse
            cx="-4"
            cy="-5"
            rx="3"
            ry="2"
            fill="#ffce88"
            stroke="none"
          /><path d="M-4-11L-3-15L1-12L6-15L4-10L0-8Z" fill="#6c8c42" />
        </g>
      </g>
      <g v-else-if="kind === 1">
        <g
          v-for="([x, y, s], i) in [
            [-26, -11, 0.87],
            [18, -9, 0.98],
            [-4, -33, 1],
          ]"
          :key="i"
          :transform="'translate(' + x + ' ' + y + ') scale(' + s + ')'"
        >
          <ellipse
            v-for="n in 8"
            :key="n"
            :transform="'rotate(' + 45 * n + ')'"
            cy="-13"
            rx="6.8"
            ry="11"
            fill="#ffdf4a"
            stroke="#ae641d"
          />
          <circle r="10" fill="#e68726" stroke="#9c4918" /><circle r="6" fill="#b54f21" stroke="none" /><path
            d="M-4-5L0-7L5-4"
            fill="none"
            stroke="#ffee88"
          />
        </g>
      </g>
      <g v-else-if="kind === 2">
        <g
          v-for="([x, y, a], i) in [
            [-28, 1, -17],
            [-6, -11, -6],
            [13, -7, 8],
            [28, 0, 20],
          ]"
          :key="i"
          :transform="'translate(' + x + ' ' + y + ')rotate(' + a + ')'"
        >
          <path d="M0 13V-40" fill="none" stroke="#547850" stroke-width="3" />
          <path
            v-for="j in 5"
            :key="j"
            :transform="'translate(0 ' + -j * 7 + ')scale(' + (1.15 - j * 0.07) + ')'"
            d="M0 6Q-15 2-9-9Q-3-7 0-3Q4-8 10-9Q12 2 0 6Z"
            :fill="j % 2 ? '#6099d6' : '#4457a8'"
            stroke="#223d73"
          />
          <path d="M0-31Q-10-38 0-47Q9-35 0-31" fill="#b2ecff" stroke="#3766af" />
        </g>
      </g>
      <g v-else-if="kind === 4">
        <path d="M-15-40Q-31-24-14 3M5-39Q37-25 23-2" stroke="#fff6c4" fill="none" stroke-width="2" />
        <g
          v-for="([x, y, a], i) in [
            [-16, -11, 15],
            [15, -4, -22],
          ]"
          :key="i"
          :transform="'translate(' + x + ' ' + y + ')rotate(' + a + ')'"
        >
          <ellipse rx="16" ry="27" fill="#c6d6d3" /><ellipse cx="-3" cy="-3" rx="13" ry="23" fill="#fffdf0" stroke="none" />
          <path
            v-for="n in 6"
            :key="n"
            :transform="'translate(0 ' + (n * 6 - 22) + ')'"
            d="M-13 0Q-4 8 12-2M-11 0Q6-4 12 3"
            fill="none"
            stroke="#bfa972"
            stroke-width="1"
          />
        </g>
      </g>
      <g v-else>
        <path d="M-37-23Q12-65 33-27T37 11Q26 20 24 11T32 1" stroke-width="4" fill="none" stroke="#547339" />
        <g v-for="i in 6" :key="i" :transform="'translate(0 ' + (i * 10 - 49) + ')scale(' + (1.22 - i * 0.13) + ')'">
          <path d="M0-8Q-28-16-23 2Q-22 14 0 7Q18 19 23 4Q29-15 0-8" fill="#9273bf" stroke="#452550" />
          <ellipse rx="9" ry="7" cy="4" fill="#dabafd" stroke="#593689" />
        </g>
      </g>
    </template>
  </g>
</template>
<script setup>
defineProps({ kind: { type: Number, required: true } })
</script>
