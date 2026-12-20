<template>
  <g stroke="#483331" stroke-width="2.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <!-- 同一套肩点和腰线。手臂、腰带、护符仍在各自原来的关节层。 -->
    <g v-if="branch === 'PLATE'">
      <path d="M167 234 198 253 226 237l16 27-9 68-32 11-43-13-5-67Z" :fill="trim" />
      <path d="M161 275 200 292 236 272l-5 41-31 16-37-15Z" fill="#404960" />
      <path d="m166 287 34 15 31-16m-65 14 34 14 29-14" fill="none" stroke="#cabda8" stroke-width="4" />
      <path d="M145 266q1-27 21-34l16 20-9 14-7 12Zm75-13 8-17q18 5 19 29l-16 7Z" :fill="trim" />
      <path d="m151 254 18 7m58-4 14-5" stroke="#ffe0a6" stroke-width="4" />
    </g>
    <g v-else-if="branch === 'RAIDER'">
      <path d="M174 237 211 251 227 238l15 25-8 65-48 12-29-20-4-55Z" fill="#783d31" />
      <path d="M167 238Q197 252 223 239l-8 19-28 15-37-17Z" fill="#bc4b39" />
      <path d="m163 256 73 59-7 12-74-58Zm67-5-77 61 7 13 77-62Z" :fill="trim" />
      <path d="m164 265 63 52m-62-4 62-52" stroke="#eed5a3" stroke-width="2.4" />
      <path d="M237 335l20 30-16-2 2 21-23-44Z" fill="#b63f3c" />
    </g>
    <g v-else-if="branch === 'LIGHT'">
      <path d="M164 238 204 257 229 242l10 23-8 64-34 13-38-13-6-61Z" fill="#4a7663" />
      <path d="m162 239 34 26-11 13-30-10-10 5 2-23Zm63 3-17 28 17 10 15-13 7 4-5-20Z" :fill="trim" />
      <path d="M179 275q12 18 51 35l-6 10-56-26Zm48-11-60 51 4 9 61-48Z" fill="#96613e" />
      <path d="M162 249l17 13m-10 52 49-41M227 257l9 5" stroke="#ffe5ab" />
    </g>
    <g v-else>
      <path d="M164 237 202 257 226 239l16 18-11 69 15 61-45 12-57-10 18-66-12-66Z" :fill="branch === 'ROBE' ? '#923e47' : '#473864'" />
      <path d="m174 236 25 36 21-34 13 9-27 43-9 107-20-5 13-106-30-39Z" :fill="trim" />
      <path d="m166 243 28 41m31-42-25 43-11 108" stroke="#ffe1a0" fill="none" />
      <path v-if="branch === 'ROBE'" d="m213 298 15-20-8 30 4 8-9 7Zm-5 76 8-25 20 34Z" fill="#d3975f" />
      <path v-else d="m219 275 4 15 8 6-10 6-5 16-2-16-9-6 10-7Zm-.5 74 9 21-9 13-8-13Z" fill="#8bd8e9" />
      <path d="M153 382q37 17 83-1" stroke="#f4d786" fill="none" />
    </g>
    <path d="m199 267 12 14-12 15-12-15Z" fill="#f3ca74" />
    <path d="m199 273 6 8-6 9-6-9Z" :fill="trim" stroke-width="1.8" />
  </g>
</template>

<script setup>
import { computed } from 'vue'
import { arsenalTrim } from './characterActions'

const props = defineProps({ code: { type: String, required: true } })
const branch = computed(() => props.code.split('_')[1])
const trim = computed(() => arsenalTrim(props.code))
</script>
