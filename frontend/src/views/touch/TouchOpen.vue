<template>
  <div class="page touch-page">
    <div v-if="error" class="card tt-notice">
      <h1>{{ t(error) }}</h1>
      <p v-if="error !== 'hidden'">{{ t('unavailableHelp') }}</p>
      <div class="tt-row">
        <button class="tt-btn" @click="load">{{ t('retry') }}</button>
        <router-link class="tt-btn" to="/touch">{{ t('returnTags') }}</router-link>
        <router-link class="tt-link" to="/home">{{ t('homeLink') }}</router-link>
      </div>
    </div>
    <div v-else-if="!card" class="card tt-notice" role="status">{{ t('loading') }}</div>
    <article v-else class="tt-split tt-open">
      <TouchCover :card="card" />
      <section class="card tt-panel">
        <h2 class="section-label">{{ t(card.targets.length > 1 ? 'collection' : 'title') }}</h2>
        <p v-if="card.note" class="tt-note">{{ card.note }}</p>
        <template v-for="(entry, n) in card.targets" :key="n">
          <button v-if="entry.ref.kind !== 'MESSAGE'" class="tt-target" @click="go(entry)">
            <span class="tt-icon" aria-hidden="true">{{ symbols[entry.ref.kind] }}</span>
            <span class="tt-grow"
              ><strong>{{ entry.content?.title || t(entry.ref.kind) }}</strong>
              <span class="tt-muted">{{ t(entry.ref.action) }}</span>
            </span>
            <el-icon><ArrowRight /></el-icon>
          </button>
        </template>
        <div class="tt-row">
          <TouchSend :card="card" :auto="route.query.send === '1'" />
          <router-link class="tt-link" to="/touch">{{ t('home') }}</router-link>
        </div>
      </section>
    </article>
  </div>
</template>
<script setup>
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight } from '@element-plus/icons-vue'
import { touchApi } from '@/api'
import { isPathHiddenNow } from '@/composables/useFeatureGates'
import { useUserStore } from '@/stores/user'
import { useTouchText } from './messages'
import { validCode, targetLocation, symbols } from './model'
import { openNativeGuide } from './nfc'
import TouchCover from './TouchCover.vue'
import TouchSend from './TouchSend.vue'
import './touch.css'
const { t } = useTouchText(),
  route = useRoute(),
  router = useRouter(),
  user = useUserStore()
const card = ref(null),
  error = ref('')
const scope = computed(() => [user.userInfo?.id, user.userInfo?.familyId, user.userInfo?.role, route.fullPath].join('/'))
let epoch = 0
async function go(entry, auto = false) {
  const to = targetLocation(entry)
  if (!to) {
    error.value = 'unavailable'
    return
  }
  if (isPathHiddenNow(to.path)) {
    error.value = 'hidden'
    return
  }
  if (entry.ref.kind === 'RECIPE' && entry.ref.action === 'COOK') {
    const n = epoch
    const status = await openNativeGuide(route.params.code, entry.ref.id)
    if (n !== epoch || status === 'ok') return
    if (status === 'hidden') {
      error.value = 'hidden'
      return
    }
  }
  to.state = { touchEntry: to.path }
  if (auto) await router.replace(to)
  else await router.push(to)
}
async function load() {
  const n = ++epoch,
    code = route.params.code,
    rev = route.query.v
  card.value = null
  error.value = ''
  if (!validCode(code) || (rev != null && !/^[1-9]\d{0,14}$/.test(rev))) {
    error.value = 'invalid'
    return
  }
  try {
    const result = await touchApi.open(code, rev == null ? undefined : Number(rev))
    if (n !== epoch) return
    if (
      result.targets.some((entry) => {
        const to = targetLocation(entry)
        return to && isPathHiddenNow(to.path)
      })
    ) {
      error.value = 'hidden'
      return
    }
    const single = result.targets.length === 1 && result.targets[0].ref.kind !== 'MESSAGE'
    if (single && !result.note && route.query.send !== '1') await go(result.targets[0], true)
    else card.value = result
  } catch (e) {
    if (n === epoch) error.value = e.code === 409 ? 'conflicts' : e.code === 404 ? 'unavailable' : 'failed'
  }
}
watch(scope, load, { immediate: true })
onBeforeUnmount(() => epoch++)
</script>
