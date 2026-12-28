<template>
  <div class="workspace-choice">
    <span v-if="isDemoSite" role="status">{{ t('demo') }} · {{ t('sample') }}</span>
    <template v-else>
      <span>{{ t('family') }}</span>
      <el-button link type="primary" :disabled="busy" @click="visible = true">{{ t('open') }}</el-button>
      <el-dialog v-model="visible" class="dialog-sm" :title="t('demo')" append-to-body>
        <p>{{ demoOrigin ? t('notice') : t('unavailable') }}</p>
        <p v-if="demoOrigin">{{ demoOrigin }}</p>
        <template #footer>
          <el-button @click="visible = false">{{ t('cancel') }}</el-button>
          <a
            v-if="demoOrigin"
            :href="demoOrigin + '/login#ihomy-demo'"
            target="_blank"
            rel="noopener noreferrer"
            class="el-button el-button--primary"
            @click="visible = false"
            >{{ t('enter') }}</a
          >
        </template>
      </el-dialog>
    </template>
  </div>
</template>
<script setup>
import { useI18n } from 'vue-i18n'
import { ref } from 'vue'
import { demoOrigin, isDemoSite } from './site'

defineProps({ busy: Boolean })
const visible = ref(false)
const { t } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      family: '日常家庭',
      demo: '演示工作区',
      open: '打开演示工作区',
      notice: '将用新标签页打开独立站点。只使用演示账号和虚构内容。完成后请退出账号并关闭演示页。',
      unavailable: '演示环境尚未配置，请稍后再试。',
      sample: '仅使用演示账号',
      enter: '进入演示',
      cancel: '取消',
    },
    en: {
      family: 'Family',
      demo: 'Demo workspace',
      open: 'Open demo workspace',
      notice: 'An independent site opens in a new tab. Use demo accounts and fictional content only. Sign out and close the tab when done.',
      unavailable: 'The demo workspace is not configured yet.',
      sample: 'Demo accounts only',
      enter: 'Open demo',
      cancel: 'Cancel',
    },
  },
})
</script>
<style scoped>
.workspace-choice {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  margin-bottom: 16px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
</style>
