<template>
  <!-- 个人资料大类:昵称/头像/生日/性别/身份标签 + 语言/主题 -->
  <div class="card settings-card profile-form">
    <div class="section-label">{{ $t('settings.profile') }}</div>
    <p v-if="profileState === 'loading'" role="status">{{ $t('common.loading') }}</p>
    <div v-else-if="profileState === 'failed'" role="alert" class="profile-retry">
      <span>{{ $t('device.profileReadFailed') }}</span>
      <el-button @click="loadProfile">{{ $t('common.retry') }}</el-button>
    </div>
    <el-form v-else :model="profile" :disabled="busy" label-position="top" @submit.prevent="saveProfile">
      <el-form-item :label="$t('settings.nickname')">
        <el-input v-model="profile.nickname" maxlength="50" autocomplete="nickname" />
      </el-form-item>
      <el-form-item :label="$t('settings.avatar')">
        <div class="upload-row" v-loading="avatarBusy">
          <el-upload :show-file-list="false" :http-request="onAvatarFileSelected" accept="image/*">
            <img v-if="profile.avatar" :src="assetUrl(profile.avatar)" class="avatar-preview" :alt="$t('settings.avatar')" />
            <div v-else class="uploader-btn">{{ $t('settings.uploadAvatar') }}</div>
          </el-upload>
          <el-button v-if="profile.avatar" link type="danger" @click="profile.avatar = ''">{{ $t('common.remove') }}</el-button>
        </div>
      </el-form-item>
      <el-form-item :label="$t('settings.birthday')">
        <el-date-picker v-model="profile.birthday" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
      </el-form-item>
      <el-form-item :label="$t('settings.gender')">
        <el-radio-group v-model="profile.gender">
          <el-radio :value="0">{{ $t('settings.secret') }}</el-radio>
          <el-radio :value="1">{{ $t('settings.male') }}</el-radio>
          <el-radio :value="2">{{ $t('settings.female') }}</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item :label="$t('settings.myStatus')">
        <el-radio-group :model-value="presenceStatus" @change="onPresenceChange">
          <el-radio v-for="s in PRESENCE_CHOICES" :key="s" :value="s">{{ $t('dict.user_presence.' + s) }}</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item :label="$t('settings.label')">
        <div v-if="labelState === 'failed'" role="alert" class="profile-retry">
          <span>{{ $t('device.labelReadFailed') }}</span>
          <el-button @click="loadLabel">{{ $t('common.retry') }}</el-button>
        </div>
        <span v-else-if="labelState === 'loading'" role="status">{{ $t('common.loading') }}</span>
        <div v-else class="label-row">
          <el-select v-model="labelForm.label" filterable clearable style="width: 180px" :placeholder="$t('settings.labelPlaceholder')">
            <el-option v-for="p in presets" :key="p" :label="p" :value="p" />
          </el-select>
          <el-button @click="showLabelDialog = true">+ {{ $t('settings.newLabel') }}</el-button>
          <el-color-picker v-model="labelForm.color" />
          <el-button v-if="labelForm.label || savedLabel?.label" link type="danger" @click="clearLabel">{{
            $t('common.cancel')
          }}</el-button>
        </div>
      </el-form-item>
      <el-form-item :label="$t('settings.language')">
        <el-radio-group :model-value="locale" @change="onChangeLang">
          <el-radio value="zh-CN">中文</el-radio>
          <el-radio value="en">English</el-radio>
        </el-radio-group>
      </el-form-item>
      <div class="form-footer">
        <el-button type="primary" :loading="profileSaving" @click="saveProfile">{{ $t('settings.saveProfile') }}</el-button>
      </div>
    </el-form>
  </div>

  <router-link class="card settings-card privacy-entry paper-surface" to="/settings?tab=privacy">
    <el-icon class="privacy-lock"><Lock /></el-icon>
    <span
      ><strong>{{ $t('privacyNav.title') }}</strong
      ><small>{{ $t('agreement.manageHint') }}</small></span
    >
    <el-icon><ArrowRight /></el-icon>
  </router-link>

  <!-- 退出登录:个人设置最下方 -->
  <div class="card settings-card">
    <div class="section-label">{{ $t('nav.logout') }}</div>
    <el-button type="danger" plain @click="onLogout">{{ $t('nav.logout') }}</el-button>
  </div>

  <!-- 头像裁剪对话框 -->
  <AvatarCropper
    :key="generation"
    ref="avatarCropperRef"
    :title="$t('settings.avatarCropTitle')"
    :cancel-text="$t('common.cancel')"
    :confirm-text="$t('common.confirm')"
    @cropped="onAvatarCropped"
  />

  <!-- 新建身份标签对话框 -->
  <el-dialog v-model="showLabelDialog" :title="$t('settings.newLabel')" width="360px" append-to-body>
    <el-input v-model="newLabelName" maxlength="20" :placeholder="$t('settings.labelPlaceholder')" @keyup.enter="addCustomLabel" />
    <template #footer>
      <el-button @click="showLabelDialog = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :disabled="!newLabelName.trim()" @click="addCustomLabel">{{ $t('common.confirm') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { Lock, ArrowRight } from '@element-plus/icons-vue'
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { assetUrl } from '@/utils/assetUrl'
import { profilePatch, profileLabel } from '@/utils/profileForm'
import { useI18n } from 'vue-i18n'
import { profileApi, fileApi, memberApi } from '@/api'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { PRESENCE_CHOICES } from '@/utils/presence'
import AvatarCropper from '@/components/AvatarCropper.vue'
import { applyLocale } from '@/i18n'

const { locale, t } = useI18n()
const userStore = useUserStore()

const profile = reactive({ nickname: '', avatar: '', birthday: null, gender: 0 })
const labelForm = reactive(profileLabel(null))
const savedLabel = ref(null)
const customLabels = ref([])
const presets = computed(() => [
  ...new Set([t('settings.presetDad'), t('settings.presetMom'), savedLabel.value?.label, ...customLabels.value].filter(Boolean)),
])
const showLabelDialog = ref(false)
const newLabelName = ref('')
const profileSaving = ref(false)
const presenceSaving = ref(false)
const avatarBusy = ref(false)
const clearing = ref(false)
const profileState = ref('loading')
const labelState = ref('loading')
const generation = ref(0)
const busy = computed(
  () => profileState.value !== 'ready' || profileSaving.value || presenceSaving.value || avatarBusy.value || clearing.value,
)
const scope = computed(() =>
  userStore.isLoggedIn && userStore.userInfo?.id ? [userStore.userInfo.id, userStore.userInfo.familyId].join('/') : '',
)
const current = (epoch) => epoch === generation.value && !!scope.value

// 本人在线状态偏好:切换立即落库并广播给同家庭在线成员(离线由 WS 连接态决定,不在选项里)
const presenceStatus = ref(userStore.userInfo?.presenceStatus || 'ONLINE')

const onPresenceChange = async (v) => {
  if (busy.value || v === presenceStatus.value) return
  const epoch = generation.value
  const prev = presenceStatus.value
  presenceSaving.value = true
  presenceStatus.value = v
  try {
    await memberApi.setPresence(v)
    if (!current(epoch)) return
    userStore.setPresence(v)
    ElMessage.success(t('settings.myStatusSaved'))
  } catch {
    if (!current(epoch)) return
    presenceStatus.value = prev
    // 请求错误已由统一拦截器提示。
  } finally {
    if (current(epoch)) presenceSaving.value = false
  }
}

const onChangeLang = (v) => applyLocale(v)

// 新建自定义身份标签:加入预设列表并选中
const addCustomLabel = () => {
  const name = newLabelName.value.trim()
  if (!name) return ElMessage.warning(t('settings.labelPlaceholder'))
  if (name.length > 20) return ElMessage.warning(t('device.labelLength'))
  if (!presets.value.includes(name)) customLabels.value.push(name)
  labelForm.label = name
  newLabelName.value = ''
  showLabelDialog.value = false
}

// 保存个人资料(头像/封面通过上传后回填 URL 一并提交)
const saveProfile = async () => {
  if (busy.value) return
  const epoch = generation.value
  const patch = profilePatch(profile, labelForm, savedLabel.value)
  if (patch.error) return ElMessage.warning(t(patch.error))
  profileSaving.value = true
  let committed = false
  try {
    const updated = await profileApi.update(patch.fields)
    if (!current(epoch)) return
    committed = true
    if (updated) {
      const fields = {
        nickname: updated.nickname,
        avatar: updated.avatar || '',
        birthday: updated.birthday || null,
        gender: updated.gender ?? 0,
      }
      Object.assign(profile, fields)
      userStore.userInfo = { ...userStore.userInfo, ...fields }
      try {
        localStorage.setItem('userInfo', JSON.stringify(userStore.userInfo))
      } catch {
        // 隐私浏览可能禁止写入本机缓存，服务器上的标签仍需提交。
      }
    }

    if (patch.label || patch.remove) {
      if (patch.remove) await profileApi.removeLabel()
      else await profileApi.saveLabel(patch.label)
      if (!current(epoch)) return
      setLabel(patch.label)
    }
    ElMessage.success(t('settings.profileSaved'))
  } catch {
    // 普通请求失败由拦截器提示。资料已保存时需明确指出未写入的字段。
    if (current(epoch) && committed) ElMessage.warning(t('device.profileLabelUnsaved'))
  } finally {
    if (current(epoch)) profileSaving.value = false
  }
}

function setLabel(value) {
  savedLabel.value = profileLabel(value)
  Object.assign(labelForm, savedLabel.value)
}

const clearLabel = async () => {
  if (busy.value || labelState.value !== 'ready') return
  const epoch = generation.value
  clearing.value = true
  try {
    if (savedLabel.value?.label) await profileApi.removeLabel()
    if (!current(epoch)) return
    setLabel(null)
    ElMessage.success(t('settings.labelRemoved'))
  } catch {
    // 拦截器已提示，继续显示原来的标签以便重试。
  } finally {
    if (current(epoch)) clearing.value = false
  }
}

// 退出登录:个人设置最下方,确认后登出并刷新回未登录首页
const onLogout = () => {
  ElMessageBox.confirm(t('settings.logoutConfirm'), t('nav.logout'), {
    confirmButtonText: t('common.confirm'),
    cancelButtonText: t('common.cancel'),
    type: 'warning',
    closeOnClickModal: true,
  })
    .then(() => {
      userStore.logout()
      location.reload()
    })
    .catch(() => {})
}

// 头像上传:先弹裁剪框,裁剪后再上传
const avatarCropperRef = ref(null)
let cropGeneration = 0
const onAvatarFileSelected = (options) => {
  if (busy.value) return
  cropGeneration = generation.value
  avatarCropperRef.value?.open(options.file)
}

const onAvatarCropped = async (file) => {
  const epoch = cropGeneration
  if (!current(epoch) || busy.value) return
  avatarBusy.value = true
  try {
    const data = await fileApi.upload(file)
    if (!current(epoch)) return
    if (!data?.url) throw new Error('upload')
    profile.avatar = data.url
    ElMessage.success(t('settings.avatarUploaded'))
  } catch {
    if (current(epoch)) ElMessage.error(t('settings.uploadFailed'))
  } finally {
    if (current(epoch)) avatarBusy.value = false
  }
}

async function loadProfile() {
  const epoch = generation.value
  profileState.value = 'loading'
  try {
    const p = await profileApi.get({ isBackgroundRead: () => true })
    if (!current(epoch)) return
    if (!p || String(p.id) !== String(userStore.userInfo?.id)) throw new Error('profile')
    Object.assign(profile, { nickname: p.nickname || '', avatar: p.avatar || '', birthday: p.birthday || null, gender: p.gender ?? 0 })
    presenceStatus.value = p.presenceStatus || 'ONLINE'
    profileState.value = 'ready'
  } catch {
    if (current(epoch)) profileState.value = 'failed'
  }
}

async function loadLabel() {
  const epoch = generation.value
  labelState.value = 'loading'
  try {
    const label = await profileApi.label({ isBackgroundRead: () => true })
    if (!current(epoch)) return
    setLabel(label)
    labelState.value = 'ready'
  } catch {
    if (current(epoch)) labelState.value = 'failed'
  }
}

// 账号或家庭变化时关闭编辑器并废弃旧请求。标签接口失败不应导致新标签覆盖旧数据。
watch(
  scope,
  (key) => {
    generation.value++
    showLabelDialog.value = false
    newLabelName.value = ''
    customLabels.value = []
    savedLabel.value = null
    Object.assign(labelForm, profileLabel(null))
    Object.assign(profile, { nickname: '', avatar: '', birthday: null, gender: 0 })
    profileSaving.value = presenceSaving.value = avatarBusy.value = clearing.value = false
    profileState.value = labelState.value = 'loading'
    if (key) void Promise.all([loadProfile(), loadLabel()])
  },
  { immediate: true, flush: 'sync' },
)
onBeforeUnmount(() => {
  generation.value++
})
</script>

<style scoped>
.profile-retry {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  font-size: 13px;
  line-height: 1.6;
  color: var(--color-text-secondary);
}
.privacy-entry {
  display: flex;
  align-items: center;
  gap: 14px;
  color: var(--color-text);
  text-decoration: none;
}
.privacy-entry:is(:hover, :focus-visible) {
  border-color: var(--leaf-accent);
}
.privacy-entry span {
  flex: 1;
}
.privacy-entry strong {
  font-size: 15px;
}
.privacy-entry small {
  display: block;
  margin-top: 4px;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.privacy-entry .el-icon {
  color: var(--leaf-ink);
}
.privacy-lock {
  font-size: 20px;
  border-radius: 50%;
  background: var(--leaf-wash);
  padding: 10px;
  box-sizing: content-box;
}

.settings-card {
  margin-bottom: 16px;
  background: var(--color-card);
}
.label-row {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
}
.upload-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
/* 表单提交按钮:右下角对齐 */
.form-footer {
  display: flex;
  justify-content: flex-end;
  margin-top: 4px;
}
.avatar-preview {
  width: 80px;
  height: 80px;
  border-radius: 50%;
  object-fit: cover;
  border: 1px solid var(--color-border);
  cursor: pointer;
}
.uploader-btn {
  width: 80px;
  height: 80px;
  border-radius: 50%;
  border: 1px dashed var(--color-border);
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--color-text-secondary);
  font-size: 12px;
  text-align: center;
  cursor: pointer;
  background: var(--color-bg);
}
@media (max-width: 768px) {
  .settings-card .el-input,
  .settings-card .el-select {
    width: 100%;
  }
}
</style>
