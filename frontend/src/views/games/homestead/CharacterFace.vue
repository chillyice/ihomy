<template>
  <g>
    <CharacterPart v-if="!hat && appearance.hair !== 'bob'" name="head" />
    <svg v-else x="110" y="95" width="160" height="141" viewBox="110 95 160 141" overflow="hidden">
      <CharacterPart name="head" />
    </svg>
    <ellipse v-if="appearance.ears === 'round'" cx="137" cy="183" rx="12" ry="13" fill="#efbe98" stroke="#483a31" stroke-width="3" />
    <g v-if="appearance.brows === 'straight'" stroke-linecap="round">
      <path d="M176 155 Q186 148 200 156 M234 155 Q244 148 252 156" stroke="#f4cba7" stroke-width="10" fill="none" />
      <path d="M177 154 L200 154 M235 154 L250 154" stroke="#4b392f" stroke-width="4" />
    </g>
    <g v-if="appearance.eyes === 'almond'">
      <path d="M174 162h29v21h-29z M230 162h24v21h-24z" fill="#f3c9a6" />
      <path
        d="M175 172 Q188 159 200 171 Q190 182 175 172Z M232 171 Q243 160 251 170 Q243 178 232 171Z"
        fill="#fff1d8"
        stroke="#533e33"
        stroke-width="2.5"
      />
      <g fill="#4a382e"><ellipse cx="190" cy="170" rx="4" ry="5" /><ellipse cx="244" cy="169" rx="3.5" ry="4.5" /></g>
    </g>
    <g v-if="appearance.nose === 'angular'">
      <path d="M216 171h15v22h-15z" fill="#f2c7a2" />
      <path d="M221 173 l7 15 -8 2" fill="none" stroke="#c18d70" stroke-linecap="round" stroke-width="3" />
    </g>
    <g v-if="appearance.mouth === 'neutral'">
      <path d="M199 198h32v15h-32z" fill="#f2c7a2" />
      <path d="M202 205 Q216 206 227 203" fill="none" stroke="#af775f" stroke-linecap="round" stroke-width="3" />
    </g>
    <path
      v-if="appearance.hair === 'bob'"
      d="M113 211 Q108 179 116 138 Q119 91 169 82 Q230 66 256 110 Q268 130 264 174 L255 162 Q245 142 230 130 Q209 148 174 154 Q151 158 151 180 L149 216 L130 211Z"
      fill="#463832"
      stroke="#41342f"
      stroke-width="4"
    />
    <g v-if="hat">
      <path d="M113 141 Q118 88 168 79 Q214 67 246 100 L262 136Z" fill="#b9955d" stroke="#514333" stroke-width="4" />
      <path d="M96 143 Q163 106 273 132 Q281 137 264 144 Q184 127 120 153Z" fill="#dcc18a" stroke="#514333" stroke-width="4" />
    </g>
  </g>
</template>

<script setup>
import CharacterPart from './CharacterPart.vue'
defineProps({ appearance: { type: Object, required: true }, hat: Boolean })
</script>
