<template>
  <!-- 家庭 AI 配置:模型池 + 功能绑定(家长可编辑) -->
  <div class="card settings-card" v-loading="aiLoading">
    <div class="section-label">{{ $t('settings.ai.title') }}</div>

    <div class="ai-feature-row assistant-setting">
      <label id="assistant-enabled-label" for="assistant-enabled">{{ $t('settings.ai.assistantSwitch') }}</label>
      <el-switch
        id="assistant-enabled"
        aria-labelledby="assistant-enabled-label"
        :model-value="assistantEnabled === true"
        :disabled="assistantEnabled === null || assistantSaving"
        :loading="assistantSaving"
        @change="setAssistantEnabled"
      />
    </div>

    <!-- 照片 AI 标题描述:默认关闭;开启后新上传的照片自动生成,单张仍可在相册里手动生成 -->
    <div class="ai-feature-row assistant-setting">
      <label id="photo-caption-enabled-label" for="photo-caption-enabled">{{ $t('settings.ai.photoCaptionSwitch') }}</label>
      <el-switch
        id="photo-caption-enabled"
        aria-labelledby="photo-caption-enabled-label"
        :model-value="photoCaptionEnabled === true"
        :disabled="photoCaptionEnabled === null || photoCaptionSaving"
        :loading="photoCaptionSaving"
        @change="setPhotoCaptionEnabled"
      />
    </div>

    <!-- 博客 AI 封面:默认关闭;开启后编辑页封面上传框右侧出现 AI 生图入口 -->
    <div class="ai-feature-row assistant-setting">
      <label id="blog-ai-cover-label" for="blog-ai-cover">{{ $t('settings.ai.blogCoverSwitch') }}</label>
      <el-switch
        id="blog-ai-cover"
        aria-labelledby="blog-ai-cover-label"
        :model-value="blogAiCoverEnabled === true"
        :disabled="blogAiCoverEnabled === null || blogAiCoverSaving"
        :loading="blogAiCoverSaving"
        @change="setBlogAiCover"
      />
    </div>

    <div class="ai-sub-label">{{ $t('settings.ai.models') }}</div>
    <div class="ai-toolbar">
      <el-button type="primary" plain @click="openAiModel()">{{ $t('settings.ai.addModel') }}</el-button>
    </div>
    <el-table :data="aiModels" stripe>
      <el-table-column prop="name" :label="$t('settings.ai.modelName')" min-width="140" show-overflow-tooltip />
      <el-table-column :label="$t('settings.ai.modelType')" width="170">
        <template #default="{ row }">
          <el-tag size="small">{{ $t('settings.ai.type.' + row.type) }}</el-tag>
          <el-tag v-if="row.provider === 'BAIDU'" size="small" class="ai-builtin">{{ $t('settings.ai.provider.BAIDU') }}</el-tag>
          <el-tag v-else-if="row.builtin" size="small" type="info" class="ai-builtin">{{ $t('settings.ai.builtin') }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="model" :label="$t('settings.ai.model')" min-width="170" show-overflow-tooltip />
      <el-table-column prop="baseUrl" :label="$t('settings.ai.probeUrl')" min-width="190" show-overflow-tooltip />
      <el-table-column :label="$t('common.actions')" width="184">
        <template #default="{ row }">
          <template v-if="row.builtin">—</template>
          <template v-else>
            <el-tooltip :content="$t('common.edit')" placement="top" :show-after="300">
              <el-button size="small" text @click="openAiModel(row)"
                ><el-icon><Edit /></el-icon
              ></el-button>
            </el-tooltip>
            <el-button
              v-if="row.type === 'LLM'"
              size="small"
              link
              type="primary"
              :disabled="probing !== null"
              :loading="probing === row.id"
              @click="probeModel(row)"
              >{{ $t('settings.ai.probe') }}</el-button
            >
            <el-tooltip :content="$t('common.delete')" placement="top" :show-after="300">
              <el-button size="small" text type="danger" @click="removeAiModel(row)"
                ><el-icon><Delete /></el-icon
              ></el-button>
            </el-tooltip>
          </template>
        </template>
      </el-table-column>
    </el-table>

    <div class="ai-sub-label">{{ $t('settings.ai.features') }}</div>
    <div v-for="f in aiFeatures" :key="f.featureCode" class="ai-feature-row">
      <span class="ai-feature-name">{{ $t('settings.ai.feature.' + f.featureCode) }}</span>
      <el-select
        v-model="f.modelId"
        clearable
        filterable
        :placeholder="$t('settings.ai.noModel')"
        class="ai-feature-select"
        @change="bindAiFeature(f)"
      >
        <el-option v-for="m in modelsByTypes(f.modelTypes)" :key="m.id" :label="m.name + ' (' + m.model + ')'" :value="m.id" />
      </el-select>
      <el-select
        v-model="f.fallbackModelId"
        clearable
        filterable
        :placeholder="$t('settings.ai.noFallback')"
        class="ai-feature-select"
        @change="bindAiFeature(f)"
      >
        <el-option
          v-for="m in modelsByTypesExcluding(f.modelTypes, f.modelId)"
          :key="m.id"
          :label="m.name + ' (' + m.model + ')'"
          :value="m.id"
        />
      </el-select>
      <span
        class="ai-feature-state"
        :class="{ ok: f.available }"
        :title="f.available ? $t('settings.ai.available') : $t('settings.ai.unconfigured')"
      >
        <el-icon><CircleCheck v-if="f.available" /><CircleClose v-else /></el-icon>
      </span>
    </div>
  </div>

  <!-- 模型编辑对话框 -->
  <el-dialog
    v-model="aiModelDialog"
    append-to-body
    :title="aiModelForm.id ? $t('common.edit') : $t('settings.ai.addModel')"
    width="min(480px, 94vw)"
  >
    <el-form :model="aiModelForm" label-position="top" class="model-editor">
      <el-form-item :label="$t('settings.ai.modelName')" required>
        <el-input v-model="aiModelForm.name" :placeholder="$t('settings.ai.modelNamePh')" />
      </el-form-item>
      <el-form-item :label="$t('settings.ai.modelType')" required>
        <el-select v-model="aiModelForm.type" style="width: 100%">
          <el-option :label="$t('settings.ai.type.LLM')" value="LLM" />
          <el-option :label="$t('settings.ai.type.IMAGE')" value="IMAGE" />
          <el-option :label="$t('settings.ai.type.ASR')" value="ASR" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="aiModelForm.type === 'ASR'" :label="$t('settings.ai.providerLabel')">
        <el-select v-model="aiModelForm.provider" style="width: 100%">
          <el-option :label="$t('settings.ai.provider.OPENAI')" value="OPENAI" />
          <el-option :label="$t('settings.ai.provider.BAIDU')" value="BAIDU" />
        </el-select>
      </el-form-item>
      <el-form-item :label="aiModelForm.provider === 'BAIDU' ? $t('settings.ai.baseUrlBaidu') : $t('settings.ai.probeUrl')">
        <el-input
          v-model="aiModelForm.baseUrl"
          :placeholder="aiModelForm.provider === 'BAIDU' ? $t('settings.ai.baseUrlBaiduPh') : $t('settings.ai.baseUrlPh')"
        />
      </el-form-item>
      <el-form-item :label="$t('settings.ai.apiKey')">
        <el-input
          v-model="aiModelForm.apiKey"
          type="password"
          show-password
          :placeholder="aiModelForm.apiKeySet ? $t('settings.ai.keyKeep') : $t('settings.ai.keyRequired')"
        />
      </el-form-item>
      <el-form-item v-if="aiModelForm.provider === 'BAIDU'" :label="$t('settings.ai.secretKey')">
        <el-input
          v-model="aiModelForm.secretKey"
          type="password"
          show-password
          :placeholder="aiModelForm.secretKeySet ? $t('settings.ai.keyKeep') : $t('settings.ai.secretKeyPh')"
        />
      </el-form-item>
      <el-form-item :label="$t('settings.ai.model')" required>
        <el-input
          v-model="aiModelForm.model"
          :placeholder="aiModelForm.provider === 'BAIDU' ? $t('settings.ai.modelBaiduPh') : $t('settings.ai.modelPh')"
        />
      </el-form-item>
      <template v-if="aiModelForm.type === 'LLM'">
        <div class="share-tip">{{ $t('settings.ai.probeHint') }}</div>
        <el-form-item :label="$t('settings.ai.chatProtocol')">
          <el-select v-model="aiModelForm.chatProtocol">
            <el-option value="CHAT" label="OpenAI Chat Completions" />
            <el-option value="RESPONSES" label="OpenAI Responses" />
            <el-option value="ANTHROPIC" label="Anthropic Messages" />
            <el-option value="QWEN" label="Qwen / vLLM" />
            <el-option value="DEEPSEEK" label="DeepSeek" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('settings.ai.chatThinking')">
          <el-select v-model="aiModelForm.chatThinking">
            <el-option value="DEFAULT" :label="$t('settings.ai.DEFAULT')" />
            <el-option value="OFF" :label="$t('settings.ai.OFF')" />
            <el-option value="ON" :label="$t('settings.ai.ON')" />
          </el-select>
        </el-form-item>
        <el-form-item
          v-if="aiModelForm.chatThinking === 'ON' && !['QWEN', 'DEEPSEEK'].includes(aiModelForm.chatProtocol)"
          :label="$t('settings.ai.chatEffort')"
        >
          <el-select v-model="aiModelForm.chatEffort">
            <el-option value="LOW" :label="$t('settings.ai.LOW')" />
            <el-option value="MEDIUM" :label="$t('settings.ai.MEDIUM')" />
            <el-option value="HIGH" :label="$t('settings.ai.HIGH')" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('settings.ai.chatRounds')">
          <el-input-number
            v-model="aiModelForm.chatRounds"
            :min="0"
            :max="12"
            :step="1"
            :precision="0"
            :placeholder="$t('settings.ai.chatDefault')"
          />
        </el-form-item>
        <el-form-item :label="$t('settings.ai.chatMaxTokens')">
          <el-input-number
            v-model="aiModelForm.chatMaxTokens"
            :min="1"
            :max="32768"
            :step="1"
            :precision="0"
            :placeholder="$t('settings.ai.chatDefault')"
          />
        </el-form-item>
        <el-form-item :label="$t('settings.ai.chatTemperature')">
          <el-input-number
            v-model="aiModelForm.chatTemperature"
            :disabled="aiModelForm.chatThinking === 'ON'"
            :min="0"
            :max="2"
            :step="0.1"
            :placeholder="$t('settings.ai.chatDefault')"
          />
        </el-form-item>
      </template>
      <el-form-item :label="$t('settings.ai.timeout')">
        <el-input-number
          v-model="aiModelForm.timeoutMs"
          :min="1000"
          :max="600000"
          :step="1000"
          :placeholder="$t('settings.ai.timeoutPh')"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="aiModelDialog = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :loading="aiSaving" @click="saveAiModel">{{ $t('common.confirm') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { aiApi, assistantApi, blogApi, photoApi } from '@/api'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CircleCheck, CircleClose, Edit, Delete } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'

const { t } = useI18n()
const userStore = useUserStore()

// 家庭 AI 配置:模型池 + 功能绑定(家长可编辑;密钥留空保留原值)
const canManageAi = computed(() => userStore.hasPerm('family:manage'))
const aiModels = ref([])
const aiFeatures = ref([])
const aiModelDialog = ref(false)
const aiModelForm = reactive({
  id: null,
  name: '',
  type: 'LLM',
  provider: 'OPENAI',
  baseUrl: '',
  apiKey: '',
  secretKey: '',
  model: '',
  timeoutMs: null,
  chatRounds: null,
  chatMaxTokens: null,
  chatTemperature: null,
  chatProtocol: 'CHAT',
  chatThinking: 'DEFAULT',
  chatEffort: 'MEDIUM',
  apiKeySet: false,
  secretKeySet: false,
})
const probing = ref(null)
async function probeModel(row) {
  if (probing.value !== null) return
  const agreed = await ElMessageBox.confirm(t('settings.ai.probeConfirm'), row.name, {
    confirmButtonText: t('settings.ai.probe'),
    cancelButtonText: t('common.cancel'),
  }).then(
    () => true,
    () => false,
  )
  if (!agreed || probing.value !== null) return
  probing.value = row.id
  try {
    const result = await aiApi.probeModel(row.id)
    ElMessage.success(t('settings.ai.probeOk', { ms: result.elapsedMs }))
  } catch {
    // The shared request interceptor displays the server error.
  } finally {
    probing.value = null
  }
}
const aiSaving = ref(false)
const aiLoading = ref(false)
const assistantEnabled = ref(null)
const assistantSaving = ref(false)
const photoCaptionEnabled = ref(null)
const photoCaptionSaving = ref(false)
const blogAiCoverEnabled = ref(null)
const blogAiCoverSaving = ref(false)

async function setBlogAiCover(enabled) {
  if (blogAiCoverSaving.value) return
  blogAiCoverSaving.value = true
  try {
    await blogApi.setAiCover(enabled)
    blogAiCoverEnabled.value = enabled
  } catch {
    // The request interceptor displays the server error.
  } finally {
    blogAiCoverSaving.value = false
  }
}

async function setPhotoCaptionEnabled(enabled) {
  if (photoCaptionSaving.value) return
  photoCaptionSaving.value = true
  try {
    await photoApi.setAiCaption(enabled)
    photoCaptionEnabled.value = enabled
  } catch {
    // The request interceptor displays the server error.
  } finally {
    photoCaptionSaving.value = false
  }
}

async function setAssistantEnabled(enabled) {
  if (assistantSaving.value) return
  assistantSaving.value = true
  try {
    await assistantApi.setEnabled(enabled)
    assistantEnabled.value = enabled
    window.dispatchEvent(new Event('ihomy:assistant-settings'))
  } catch {
    // The request interceptor displays the server error.
  } finally {
    assistantSaving.value = false
  }
}

// 切换模型类型:非语音模型强制回 OpenAI 协议(后端同口径),隐藏百度专属字段
watch(
  () => aiModelForm.type,
  (t) => {
    if (t !== 'ASR') aiModelForm.provider = 'OPENAI'
  },
)

const modelsByTypes = (types) => aiModels.value.filter((m) => (types || []).includes(m.type))
const modelsByTypesExcluding = (types, excludeId) => aiModels.value.filter((m) => (types || []).includes(m.type) && m.id !== excludeId)

const loadAiConfig = async () => {
  if (!userStore.isLoggedIn || !canManageAi.value) return
  aiLoading.value = true
  try {
    const [models, features, status, photoCaption, blogCover] = await Promise.all([
      aiApi.models(),
      aiApi.features(),
      assistantApi.status(),
      photoApi.aiCaptionStatus(),
      blogApi.aiCoverStatus(),
    ])
    assistantEnabled.value = status.enabled
    photoCaptionEnabled.value = !!photoCaption?.enabled
    blogAiCoverEnabled.value = !!blogCover?.enabled
    aiModels.value = models || []
    aiFeatures.value = (features || []).map((f) => ({ ...f, modelId: f.modelId ?? null, fallbackModelId: f.fallbackModelId ?? null }))
  } catch (e) {
    // 拦截器已提示(非家长 403 时静默)
  } finally {
    aiLoading.value = false
  }
}

const openAiModel = (row) => {
  Object.assign(
    aiModelForm,
    row
      ? {
          id: row.id,
          name: row.name,
          type: row.type,
          provider: row.provider || 'OPENAI',
          baseUrl: row.baseUrl || '',
          model: row.model || '',
          timeoutMs: row.timeoutMs ?? null,
          chatRounds: row.chatRounds ?? null,
          chatMaxTokens: row.chatMaxTokens ?? null,
          chatTemperature: row.chatTemperature ?? null,
          chatProtocol: row.chatProtocol || 'CHAT',
          chatThinking: row.chatThinking || 'DEFAULT',
          chatEffort: row.chatEffort || 'MEDIUM',
          apiKey: '',
          secretKey: '',
          apiKeySet: row.apiKeySet,
          secretKeySet: row.secretKeySet,
        }
      : {
          id: null,
          name: '',
          type: 'LLM',
          provider: 'OPENAI',
          baseUrl: '',
          model: '',
          timeoutMs: null,
          chatRounds: null,
          chatMaxTokens: null,
          chatTemperature: null,
          chatProtocol: 'CHAT',
          chatThinking: 'DEFAULT',
          chatEffort: 'MEDIUM',
          apiKey: '',
          secretKey: '',
          apiKeySet: false,
          secretKeySet: false,
        },
  )
  aiModelDialog.value = true
}

const saveAiModel = async () => {
  if (!aiModelForm.name || !aiModelForm.type || !aiModelForm.model) {
    ElMessage.warning(t('settings.ai.requiredTip'))
    return
  }
  aiSaving.value = true
  try {
    const data = {
      name: aiModelForm.name,
      type: aiModelForm.type,
      provider: aiModelForm.provider || 'OPENAI',
      baseUrl: aiModelForm.baseUrl || '',
      model: aiModelForm.model || '',
      timeoutMs: aiModelForm.timeoutMs == null ? '' : String(aiModelForm.timeoutMs),
      chatRounds: aiModelForm.chatRounds == null ? '' : String(aiModelForm.chatRounds),
      chatMaxTokens: aiModelForm.chatMaxTokens == null ? '' : String(aiModelForm.chatMaxTokens),
      chatTemperature: aiModelForm.chatTemperature == null ? '' : String(aiModelForm.chatTemperature),
      chatProtocol: aiModelForm.chatProtocol,
      chatThinking: aiModelForm.chatThinking,
      chatEffort: aiModelForm.chatEffort,
    }
    // 百度短语音:服务地址留空给默认识别接口
    if (data.provider === 'BAIDU' && !data.baseUrl) data.baseUrl = 'https://vop.baidu.com/server_api'
    // 密钥仅在输入时提交(留空=保留原值)
    if (aiModelForm.apiKey) data.apiKey = aiModelForm.apiKey
    if (aiModelForm.secretKey) data.secretKey = aiModelForm.secretKey
    if (aiModelForm.id) {
      await aiApi.updateModel(aiModelForm.id, data)
    } else {
      await aiApi.addModel(data)
    }
    ElMessage.success(t('settings.ai.saved'))
    aiModelDialog.value = false
    await loadAiConfig()
  } catch (e) {
    // 拦截器已提示
  } finally {
    aiSaving.value = false
  }
}

const removeAiModel = (row) => {
  ElMessageBox.confirm(t('settings.ai.deleteModelConfirm'), t('common.delete'), {
    confirmButtonText: t('common.confirm'),
    cancelButtonText: t('common.cancel'),
    type: 'warning',
    closeOnClickModal: true,
  })
    .then(async () => {
      try {
        await aiApi.deleteModel(row.id)
        ElMessage.success(t('settings.ai.deleteModelDone'))
        await loadAiConfig()
      } catch (e) {
        // 拦截器已提示
      }
    })
    .catch(() => {})
}

// 功能绑定:下拉选择后立即保存;失败回滚刷新
const bindAiFeature = async (f) => {
  const mid = f.modelId == null || f.modelId === '' ? null : f.modelId
  const fid = f.fallbackModelId == null || f.fallbackModelId === '' ? null : f.fallbackModelId
  try {
    await aiApi.bindFeature(f.featureCode, mid, fid)
    if (['ASSISTANT', 'ASR'].includes(f.featureCode)) window.dispatchEvent(new Event('ihomy:assistant-settings'))
    ElMessage.success(t('settings.ai.saved'))
    await loadAiConfig()
  } catch (e) {
    // 拦截器已提示
    await loadAiConfig()
  }
}

onMounted(() => {
  loadAiConfig()
})
</script>

<style scoped>
.model-editor :deep(.el-input-number) {
  width: 100%;
}
.settings-card {
  margin-bottom: 16px;
  background: var(--color-card);
}
.share-tip {
  color: #776e62;
  font-size: 12px;
  margin-top: 8px;
  line-height: 1.4;
  width: 100%;
}
html.dark .share-tip {
  color: #9a9088;
}

/* 家庭 AI 配置:模型池 + 功能绑定 */
.ai-sub-label {
  font-size: 13px;
  font-weight: 500;
  color: var(--color-text);
  margin: 14px 0 8px;
}
.ai-toolbar {
  display: flex;
  justify-content: flex-end;
  margin-bottom: 8px;
}
.ai-builtin {
  margin-left: 6px;
}
.ai-feature-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 0;
}
.ai-feature-name {
  width: 96px;
  flex-shrink: 0;
  font-size: 13px;
  color: var(--color-text);
}
.assistant-setting {
  justify-content: space-between;
}
.ai-feature-select {
  flex: 1;
  min-width: 0;
}
.ai-feature-state {
  display: inline-flex;
  align-items: center;
  color: var(--color-text-secondary);
  white-space: nowrap;
}
.ai-feature-state .el-icon {
  font-size: 16px;
}
.ai-feature-state.ok {
  color: var(--color-primary);
}

/* 表格内编辑/删除图标按钮:与 fp-side-icons 紧凑间距一致(排除「设为默认」等主/次文本按钮) */
:deep(.el-table .el-button.is-text:not(.el-button--primary)) {
  padding: 5px 6px;
}
:deep(.el-table .el-button.is-text:not(.el-button--primary) + .el-button.is-text:not(.el-button--primary)) {
  margin-left: 4px;
}

@media (max-width: 768px) {
  .settings-card .el-input,
  .settings-card .el-select {
    width: 100%;
  }
}
</style>
