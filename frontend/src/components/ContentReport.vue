<template>
  <el-button
    v-if="user.isLoggedIn && id && authorId && user.userInfo?.id !== authorId"
    text
    circle
    :aria-label="t('store.reportContent')"
    :title="t('store.reportContent')"
    @click.stop="open"
  >
    <el-icon><Flag /></el-icon>
  </el-button>
  <el-dialog v-if="target" :model-value="true" append-to-body class="dialog-sm" :title="t('store.reportContent')" @close="target = null">
    <p>{{ t('store.contentDisclosure') }}</p>
    <el-space wrap>
      <el-button v-for="reason in ['ABUSE', 'SPAM', 'PRIVACY', 'HARM']" :key="reason" :disabled="busy" @click="submit(reason)">{{
        t('store.' + reason)
      }}</el-button>
    </el-space>
  </el-dialog>
</template>
<script setup>
import { ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Flag } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { storeApi } from '@/api'
import { contentReportNote } from './chat/messageReport'
const props = defineProps({ kind: String, id: [String, Number], authorId: Number })
const user = useUserStore()
const { t } = useI18n({ useScope: 'global' })
const target = ref(null)
const busy = ref(false)
watch(
  () => [props.id, user.userInfo?.id, user.userInfo?.familyId],
  () => {
    target.value = null
  },
)
function open() {
  target.value = { actor: user.userInfo.id, family: user.userInfo.familyId, kind: props.kind, id: Number(props.id) }
}
async function submit(reason) {
  const current = target.value
  const note = contentReportNote(current, user.userInfo, reason)
  if (!note || busy.value) return
  busy.value = true
  try {
    await storeApi.act('REPORT_CONTENT', current.id, note)
    if (current === target.value) ElMessage.success(t('store.reportSent'))
  } catch {
    if (current === target.value) ElMessage.warning(t('store.reportCheck'))
  } finally {
    if (current === target.value) target.value = null
    busy.value = false
  }
}
</script>
