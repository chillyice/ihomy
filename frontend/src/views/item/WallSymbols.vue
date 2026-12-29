<template>
  <g pointer-events="none" aria-hidden="true">
    <g
      v-for="o in marks"
      :key="o.index"
      :transform="'translate(' + o.p + ') rotate(' + o.angle + ') scale(' + o.width * scale + ',' + o.width * scale * o.swing + ')'"
    >
      <path d="M0 0H1" stroke="var(--wall-cut,#fcfaf5)" :stroke-width="0.175 / o.width" />
      <path
        v-if="o.type === 'window'"
        d="M0 -.046H1V.046H0ZM0 0H1M.5 -.046V.046"
        fill="#badfdc"
        stroke="#326c70"
        :stroke-width="0.022 / o.width"
      />
      <g v-if="o.type === 'door'" fill="none" :stroke="active === o.index ? '#007965' : 'var(--fp-door,#8c6747)'">
        <path d="M0 0V1" :stroke-width="0.055 / o.width" />
        <path d="M1 0A1 1 0 0 1 0 1" :stroke-width="0.012 / o.width" />
      </g>
      <path v-if="o.type === 'open'" d="M0 -.07V.07M1 -.07V.07" stroke="var(--fp-door,#806c59)" :stroke-width="0.035 / o.width" />
    </g>
  </g>
</template>
<script setup>
defineProps({ marks: Array, scale: Number, active: Number })
</script>
