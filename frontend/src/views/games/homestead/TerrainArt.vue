<template>
  <svg class="terrain" :viewBox="world ? '0 0 660 371' : '0 0 400 225'" preserveAspectRatio="none" aria-hidden="true">
    <defs>
      <image
        :id="uid + '-paint'"
        :href="art"
        :x="crop.left || '0%'"
        :y="crop.top || '0%'"
        :width="crop.width || '100%'"
        :height="crop.height || '100%'"
        preserveAspectRatio="none"
      />
      <!-- 只羽化选区的透明度，保留瓦片、树木等原画细节和底图亮度。 -->
      <template v-if="edge">
        <filter :id="uid + '-soft'" x="-30%" y="-30%" width="160%" height="160%">
          <feGaussianBlur :stdDeviation="world ? 2.4 : 1.6" />
        </filter>
        <mask :id="uid + '-place'" maskUnits="userSpaceOnUse" x="0" y="0" width="100%" height="100%">
          <path :d="edge" fill="white" :filter="'url(#' + uid + '-soft)'" />
        </mask>
      </template>
    </defs>
    <use :href="'#' + uid + '-paint'" />
    <g v-if="edge" :key="edge" class="island">
      <use :href="'#' + uid + '-paint'" :mask="'url(#' + uid + '-place)'" />
    </g>
  </svg>
</template>

<script setup>
import { useId } from 'vue'
defineProps({ art: String, crop: Object, edge: String, world: Boolean })
const uid = useId()
</script>

<style scoped>
.terrain {
  display: block;
  width: 100%;
  height: 100%;
  pointer-events: none;
  background: #36433b;
}
.island {
  filter: brightness(1.13) saturate(1.08) drop-shadow(0 1.6px 2.4px #18170754);
  transform: translateY(-0.48%);
}
@media (prefers-reduced-motion: no-preference) {
  .island {
    animation: lift 0.24s cubic-bezier(0.18, 0.76, 0.26, 1) both;
  }
  @keyframes lift {
    from {
      transform: translateY(0);
    }
  }
}
@media (prefers-reduced-motion: reduce) {
  .island {
    transform: none;
  }
}
</style>
