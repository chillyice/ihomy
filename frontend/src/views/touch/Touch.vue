<template>
  <div class="page touch-page">
    <div v-if="!allowed" class="card tt-notice">{{ t('account') }}</div>
    <template v-else>
      <TouchReceiver v-if="route.query.receive === '1'" :key="scope" />
      <TouchEditor v-else-if="editor" :key="scope + route.fullPath" />
      <TouchDetails v-else-if="validCode(route.query.tag)" :key="scope + route.fullPath" :code="route.query.tag" />
      <TouchHome v-else :key="scope" :manage="manage" />
    </template>
  </div>
</template>
<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { useTouchText } from './messages'
import { validCode } from './model'
import TouchReceiver from './TouchReceiver.vue'
import TouchEditor from './TouchEditor.vue'
import TouchDetails from './TouchDetails.vue'
import TouchHome from './TouchHome.vue'
import './touch.css'

const { t } = useTouchText()
const route = useRoute(),
  user = useUserStore()
const editor = computed(() => route.query.new === '1' || route.query.kind || validCode(route.query.edit))
const scope = computed(() => [user.userInfo?.familyId, user.userInfo?.id, user.userInfo?.role].join('/'))
const manage = computed(() => ['OWNER', 'MEMBER'].includes(user.userInfo?.role))
const allowed = computed(
  () =>
    user.userInfo?.familyId && (manage.value || user.userInfo?.role === 'CHILD') && (manage.value || !(editor.value || route.query.tag)),
)
</script>
