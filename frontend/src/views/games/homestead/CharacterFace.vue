<template>
  <g>
    <g v-if="appearance.hair === 'braid'" fill="#544137" stroke="#41352e" stroke-width="3">
      <path d="M142 160 Q114 198 127 218 Q125 231 137 238 Q148 227 144 217 Q151 205 146 196 Q152 182 151 161Z" />
      <path d="M129 213 l14 7 M130 201 l15 8 M133 190 l14 7" fill="none" stroke="#806655" />
      <path d="M130 232 l12 -2 -1 6 -10 1Z" fill="#aa7562" />
    </g>
    <CharacterPart v-if="!hat && appearance.hair !== 'bob'" name="head" />
    <svg v-else x="110" y="95" width="160" height="141" viewBox="110 95 160 141" overflow="hidden">
      <CharacterPart name="head" />
    </svg>
    <ellipse v-if="appearance.ears === 'round'" cx="137" cy="183" rx="12" ry="13" fill="#efbe98" stroke="#483a31" stroke-width="3" />
    <g v-if="appearance.brows === 'straight'" stroke-linecap="round">
      <path d="M176 155 Q186 148 200 156 M234 155 Q244 148 252 156" stroke="#f4cba7" stroke-width="10" fill="none" />
      <path d="M177 154 L200 154 M235 154 L250 154" stroke="#4b392f" stroke-width="4" />
    </g>
    <g v-if="appearance.eyes === 'almond' || appearance.eyeSpacing">
      <ellipse cx="188" cy="172" rx="16" ry="11" fill="#f3c9a6" />
      <ellipse cx="242" cy="172" rx="13" ry="11" fill="#f3c9a6" />
      <g v-for="eye in eyes" :key="eye.x" :transform="'translate(' + eye.side * (appearance.eyeSpacing || 0) + ' 0)'">
        <template v-if="appearance.eyes === 'almond'">
          <path :d="eye.lid" fill="#fff1d8" stroke="#533e33" stroke-width="2.5" />
          <ellipse :cx="eye.x" cy="170" :rx="eye.radius" ry="4.8" fill="#4a382e" />
        </template>
        <svg
          v-else
          :x="eye.crop"
          y="162"
          :width="eye.width"
          height="20"
          :viewBox="eye.crop + ' 162 ' + eye.width + ' 20'"
          overflow="hidden"
        >
          <CharacterPart name="head" />
        </svg>
      </g>
    </g>
    <g class="eyelids">
      <g v-for="eye in eyes" :key="eye.x" :transform="'translate(' + eye.side * (appearance.eyeSpacing || 0) + ' 0)'">
        <ellipse :cx="eye.x" cy="172" :rx="eye.width / 2 + 1" ry="10" fill="#f3c9a6" />
        <path
          :d="eye.side < 0 ? 'M178 171 Q190 178 201 171' : 'M235 171 Q244 178 252 171'"
          fill="none"
          stroke="#573c31"
          stroke-width="3"
          stroke-linecap="round"
        />
      </g>
    </g>
    <g v-if="appearance.nose === 'angular'">
      <path d="M216 171h15v22h-15z" fill="#f2c7a2" />
      <path d="M221 173 l7 15 -8 2" fill="none" stroke="#c18d70" stroke-linecap="round" stroke-width="3" />
    </g>
    <g v-if="appearance.mouth === 'neutral' || appearance.mouthWidth">
      <ellipse cx="215" cy="205" rx="18" ry="9" fill="#f2c7a2" />
      <path :d="mouth" fill="none" stroke="#af775f" stroke-linecap="round" stroke-width="3.4" />
    </g>
    <g v-if="appearance.hair === 'bob'">
      <path
        d="M113 209 Q108 179 116 138 Q119 91 169 82 Q230 66 256 110 Q268 130 264 174 L255 162 Q245 142 230 130 Q209 148 174 154 Q151 158 151 180 Q148 204 155 216 L138 211 L140 216 Q123 213 113 209Z"
        fill="#463832"
        stroke="#41342f"
        stroke-width="4"
      />
      <path d="M131 144 Q142 106 192 94 M220 94 Q245 103 252 126" fill="none" stroke="#705d50" stroke-width="4.3" stroke-linecap="round" />
      <path
        d="M122 197 Q117 165 130 145 M140 203 Q133 183 142 167"
        fill="none"
        stroke="#5d4c43"
        stroke-width="2.7"
        stroke-linecap="round"
      />
    </g>
    <g v-if="hat">
      <path d="M113 141 Q118 88 168 79 Q214 67 246 100 L262 136Z" fill="#b9955d" stroke="#514333" stroke-width="4" />
      <path d="M96 143 Q163 106 273 132 Q281 137 264 144 Q184 127 120 153Z" fill="#dcc18a" stroke="#514333" stroke-width="4" />
    </g>
  </g>
</template>

<script setup>
import CharacterPart from './CharacterPart.vue'
import { computed } from 'vue'
const props = defineProps({ appearance: { type: Object, required: true }, hat: Boolean })
const eyes = [
  { side: -1, x: 190, radius: 4, crop: 173, width: 29, lid: 'M175 172 Q188 159 200 171 Q190 182 175 172Z' },
  { side: 1, x: 244, radius: 3.5, crop: 231, width: 23, lid: 'M232 171 Q243 160 251 170 Q243 178 232 171Z' },
]
const mouth = computed(() => {
  const half = 12 + (props.appearance.mouthWidth || 0) * 1.5
  return `M${215 - half} 203 Q215 ${props.appearance.mouth === 'neutral' ? 206 : 215} ${215 + half} 203`
})
</script>

<style scoped>
.eyelids {
  opacity: 0;
}
@media (prefers-reduced-motion: no-preference) {
  .eyelids {
    transform-origin: 0 172px;
    animation: blink 10.7s ease-in-out infinite;
  }
}
@keyframes blink {
  0%,
  23%,
  25%,
  68%,
  70%,
  72%,
  74%,
  100% {
    opacity: 0;
    transform: scaleY(0.08);
  }
  23.7%,
  24.3%,
  68.7%,
  69.3%,
  72.7%,
  73.3% {
    opacity: 1;
    transform: scaleY(1);
  }
}
</style>
