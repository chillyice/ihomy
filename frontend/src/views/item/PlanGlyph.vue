<template>
  <svg
    class="plan-glyph"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="1.7"
    stroke-linecap="round"
    stroke-linejoin="round"
    focusable="false"
    aria-hidden="true"
  >
    <path :d="paths[name] || paths.switch" />
  </svg>
</template>
<script setup>
defineProps({ name: String })
const paths = {
  cube: 'M12 2 3 7v10l9 5 9-5V7L12 2ZM3 7l9 5 9-5m-9 5v10M7.5 4.5l9 5',
  plan: 'M3 3h18v18H3z M9 3v8H3m6 0h3m4 0h5m-7 4v6',
  layers: 'M12 2 2 7l10 5 10-5-10-5ZM2 12l10 5 10-5M2 17l10 5 10-5',
  light: 'M9 17c0-4-4-4-4-9a7 7 0 0 1 14 0c0 5-4 5-4 9H9Zm0 3h6m-4 2h2',
  media_player: 'M3 4h18v13H3zM12 17v3m-5 0h10',
  cover: 'M2 4h20M4 5v16h4l-1-8 3-8m10 0v16h-4l1-8-3-8M7 13H4m13 0h3',
  climate: 'M3 4h18v10H3zM6 10h12m-5-3h.1M7 17l-2 3m7-3v4m5-4 2 3',
  fan: 'M12 11c-8-12 8-12 2 0 13-7 11 9 0 2 4 14-10 10-3 0-13 4-10-10 0-2Z',
  switch: 'M12 2v10m-5-7a9 9 0 1 0 10 0',
  day: 'M17 12a5 5 0 1 1-10 0 5 5 0 0 1 10 0ZM12 1v2m0 18v2M1 12h2m18 0h2M4 4l2 2m12 12 2 2M4 20l2-2M18 6l2-2',
  night: 'M20 15A9 9 0 0 1 9 4a9 9 0 1 0 11 11Z',
  left: 'M4 10V4m0 6h6M4 10a8 8 0 1 1 1 7',
  right: 'M20 10V4m0 6h-6m6 0a8 8 0 1 0-1 7',
  in: 'M4 12h16M12 4v16',
  out: 'M4 12h16',
  reset: 'M3 9V3h6m6 0h6v6m0 6v6h-6m-6 0H3v-6M15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z',
  flat: 'M3 6l9 2 9-2v12l-9-2-9 2ZM12 3v18',
  lock: 'M5 10h14v11H5ZM8 10V7a4 4 0 0 1 8 0v3M12 14v3',
  unlock: 'M5 10h14v11H5ZM8 10V7a4 4 0 0 1 8 0M12 14v3',
  fullscreen: 'M3 9V3h6m6 0h6v6m0 6v6h-6m-6 0H3v-6',
  exit: 'M9 3v6H3m12-6v6h6m-6 12v-6h6m-12 6v-6H3',
  more: 'M5 11a1 1 0 1 0 0 2 1 1 0 0 0 0-2Zm7 0a1 1 0 1 0 0 2 1 1 0 0 0 0-2Zm7 0a1 1 0 1 0 0 2 1 1 0 0 0 0-2Z',
  find: 'M18 10a8 8 0 1 1-16 0 8 8 0 0 1 16 0Zm-2 6 6 6',
  bind: 'M19 10c0 5-7 12-7 12S5 15 5 10a7 7 0 0 1 14 0Zm-4 0a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z',
  tools:
    'M3 6h3m4 0h11M3 18h11m4 0h3M3 12h8m4 0h6M10 6a2 2 0 1 1-4 0 2 2 0 0 1 4 0Zm8 12a2 2 0 1 1-4 0 2 2 0 0 1 4 0Zm-3-6a2 2 0 1 1-4 0 2 2 0 0 1 4 0Z',
}
</script>
<style scoped>
.plan-glyph {
  display: inline-block;
  width: 19px;
  height: 19px;
  flex-shrink: 0;
  vertical-align: middle;
}
</style>
