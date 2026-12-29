<template>
  <AiOffice v-if="route.query.office === '1' && isHostedPage" :key="identity" host />
  <template v-else-if="route.hash">
    <router-link :to="route.path">← {{ t('tools.aiPlayground.title') }}</router-link>
    <AiPlayground />
  </template>
  <AiThread v-else :key="identity" />
</template>
<script setup>
import { computed, defineAsyncComponent } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { useUserStore } from '@/stores/user'
import AiThread from './AiThread.vue'
import { isHostedPage } from '@/native/hostSession'
const AiOffice = defineAsyncComponent(() => import('./AiOffice.vue'))
const AiPlayground = defineAsyncComponent(() => import('./AiPlayground.vue'))
const route = useRoute()
const { t } = useI18n()
const user = useUserStore()
const identity = computed(() => [user.userInfo?.id, user.userInfo?.familyId].join('/'))
</script>
