<template>
  <button class="tt-btn" @click="show">
    <el-icon><Promotion /></el-icon>{{ t('send') }}
  </button>
  <el-dialog v-model="visible" class="dialog-sm tt-send" append-to-body :title="t('pickDevice')">
    <div class="tt-stack">
      <p>{{ t('sendHelp') }}</p>
      <p v-if="loading" role="status">{{ t('loading') }}</p>
      <template v-else>
        <button v-for="device in devices" :key="device.id" class="tt-btn tt-station" :disabled="sending" @click="send(device)">
          <el-icon><Monitor /></el-icon>{{ device.name }} · {{ device.id.slice(-4) }}<span class="tt-grow" />{{ t('sendNow') }}
        </button>
        <p v-if="!devices.length" role="status">{{ t('noDevice') }}</p>
      </template>
      <button class="tt-btn" :disabled="loading || sending" @click="show">{{ t('refresh') }}</button>
    </div>
  </el-dialog>
</template>
<script setup>
import { ref, onMounted, onBeforeUnmount } from 'vue'
import { Monitor, Promotion } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { touchApi } from '@/api'
import { useUserStore } from '@/stores/user'
import { useTouchText } from './messages'
const { t } = useTouchText()
const props = defineProps({ card: { type: Object, required: true }, auto: Boolean })
const visible = ref(false),
  devices = ref([]),
  loading = ref(false),
  sending = ref(false)
const family = useUserStore().userInfo.familyId
let active = true
async function show() {
  if (loading.value) return
  visible.value = true
  loading.value = true
  devices.value = []
  try {
    devices.value = await touchApi.stations(family)
  } catch {
    /* request reports errors */
  } finally {
    loading.value = false
  }
}
async function send(device) {
  if (sending.value) return
  sending.value = true
  try {
    await touchApi.send({ familyId: family, id: device.id, code: props.card.code, revision: props.card.revision })
    if (active) {
      ElMessage.success(t('sent'))
      visible.value = false
    }
  } catch {
    if (active) await show()
  } finally {
    sending.value = false
  }
}
onMounted(() => {
  if (props.auto) show()
})
onBeforeUnmount(() => (active = false))
</script>
