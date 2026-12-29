<template>
  <section class="tt-cover" :class="{ 'tt-with-image': image }" :data-palette="card.theme">
    <img v-if="image" class="tt-picture" :src="image" alt="" @error="failed = image" />
    <div class="tt-cover-body">
      <span class="tt-glyph" aria-hidden="true">{{ card.glyph || symbols[card.targets?.[0]?.ref?.kind] || '🏷️' }}</span>
      <div>
        <component :is="printed ? 'h1' : 'h2'">{{ card.title || t('new') }}</component>
        <p v-if="!printed && subtitle">{{ subtitle }}</p>
      </div>
    </div>
    <div v-if="printed" class="tt-print-code">
      <img v-if="qr" :src="qr" :alt="t('qr')" />
      <span
        ><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true">
          <path d="M5 10q2 2 0 4M9 7q4 5 0 10M13 5q5 7 0 14M17 3q7 9 0 18" /></svg
        >{{ t('tap') }}</span
      >
    </div>
  </section>
</template>
<script setup>
import { computed, ref } from 'vue'
import { assetUrl } from '@/utils/assetUrl'
import { symbols } from './model'
import { useTouchText } from './messages'
const { t } = useTouchText()
const props = defineProps({ card: { type: Object, required: true }, qr: String, printed: Boolean })
const subtitle = computed(() => {
  const { targets, title } = props.card
  if (!targets?.length) return ''
  const label = targets.length > 1 ? t('count', { n: targets.length }) : t(targets[0].ref.kind)
  return label === title?.trim() ? '' : label
})
const failed = ref('')
const image = computed(() => {
  const path = props.card.targets?.[props.card.coverIndex]?.content?.cover
  if (!path) return ''
  // External thumbnails must not receive the card URL or a request from a family reader.
  try {
    const url = new URL(assetUrl(path), location.origin)
    return url.origin === location.origin &&
      !url.username &&
      !url.password &&
      /^\/(?:files\/|api\/media\/image-signed\b|demo\/)/.test(url.pathname) &&
      url.href !== failed.value
      ? url.href
      : ''
  } catch {
    return ''
  }
})
</script>
