<template>
  <el-button v-if="canBind" :size="size" :title="$t('touch.bind')" :aria-label="$t('touch.bind')" :text="compact" @click.stop="bind">
    <el-icon><PriceTag /></el-icon><span v-if="!compact">{{ $t('touch.bind') }}</span>
  </el-button>
</template>
<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { PriceTag } from '@element-plus/icons-vue'
import { isPathHiddenNow } from '@/composables/useFeatureGates'
import { useUserStore } from '@/stores/user'
const props = defineProps({
  kind: { type: String, required: true },
  id: { type: [Number, String], required: true },
  size: { type: String, default: 'default' },
  compact: Boolean,
})
const user = useUserStore(),
  router = useRouter()
const canBind = computed(
  () => props.id && user.isLoggedIn && ['OWNER', 'MEMBER'].includes(user.userInfo?.role) && !isPathHiddenNow('/touch'),
)
function bind() {
  router.push({ path: '/touch', query: { kind: props.kind, id: String(props.id) } })
}
</script>
