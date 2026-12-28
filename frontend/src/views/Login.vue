<template>
  <div class="login-page">
    <!-- 背景色块(同首页风格) -->
    <div class="bg-blobs">
      <div class="blob" style="background: #9cd0b5; top: 8%; left: 6%; width: 340px; height: 340px"></div>
      <div class="blob" style="background: #eddb8c; top: 55%; left: 62%; width: 300px; height: 300px"></div>
      <div class="blob" style="background: #ecc0ac; top: 70%; left: 12%; width: 260px; height: 260px"></div>
      <div class="blob" style="background: #a8c9de; top: 15%; left: 70%; width: 280px; height: 280px"></div>
    </div>
    <div class="login-card paper-surface">
      <div class="login-title"><IhomyWordmark /></div>
      <div class="login-sub">{{ isRegister ? $t('login.registerTitle') : $t('login.welcome') }}</div>

      <WorkspaceChoice v-if="!isRegister && !isNative" :busy="loading || autofilling" />
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="onSubmit">
        <el-radio-group v-if="isRegister" v-model="regMode" class="reg-mode">
          <el-radio-button :value="'create'">{{ $t('login.createFamily') }}</el-radio-button>
          <el-radio-button :value="'join'">{{ $t('login.joinFamily') }}</el-radio-button>
        </el-radio-group>

        <el-form-item v-if="isRegister && regMode === 'create'" :label="$t('login.familyName')" prop="familyName">
          <el-input v-model="form.familyName" :placeholder="$t('login.familyNamePlaceholder')" />
        </el-form-item>
        <el-form-item v-if="isRegister && regMode === 'join'" :label="$t('login.inviteCode')" prop="inviteCode">
          <el-input v-model="form.inviteCode" :placeholder="$t('login.inviteCodePlaceholder')" />
        </el-form-item>
        <el-form-item :label="$t('login.email')" prop="email">
          <el-input
            v-model="form.email"
            name="username"
            autocomplete="username"
            inputmode="email"
            autocapitalize="off"
            autocorrect="off"
            spellcheck="false"
            :placeholder="$t('login.emailPlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="$t('login.password')" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            name="password"
            :autocomplete="isRegister ? 'new-password' : 'current-password'"
            show-password
            :placeholder="$t('login.passwordPlaceholder')"
          />
        </el-form-item>
        <el-form-item v-if="isRegister" :label="$t('login.confirmPassword')" prop="confirmPassword">
          <el-input
            v-model="form.confirmPassword"
            type="password"
            name="confirm-password"
            autocomplete="new-password"
            show-password
            :placeholder="$t('login.confirmPasswordPlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="$t('login.captcha')" prop="captchaCode">
          <div class="captcha-row">
            <el-input
              v-model="form.captchaCode"
              name="captcha"
              autocomplete="off"
              autocapitalize="off"
              autocorrect="off"
              spellcheck="false"
              :placeholder="$t('login.captchaPlaceholder')"
            />
            <img
              v-a11y-click
              v-if="captchaImage"
              :src="captchaImage"
              class="captcha-img"
              alt="captcha"
              :title="$t('login.captchaRefresh')"
              @click="loadCaptcha"
            />
          </div>
        </el-form-item>

        <RegistrationAgreement v-if="isRegister" ref="consent" v-model="privacyVersion" />
        <el-button v-if="autofillReady && !isRegister" class="autofill-btn" :loading="autofilling" @click="onAutofill">
          {{ $t('login.autofill') }}
        </el-button>
        <el-button type="primary" native-type="submit" class="submit-btn" :disabled="isRegister && !privacyVersion" :loading="loading">
          {{ isRegister ? $t('login.register') : $t('login.title') }}
        </el-button>
      </el-form>

      <nav v-if="!isRegister" class="login-links">
        <router-link to="/reset-password">{{ $t('login.forgotPassword') }}</router-link>
        <button type="button" @click="showPrivacy = true">{{ $t('privacyNav.policy') }}</button>
        <router-link to="/app">{{ $t(apple ? 'settings.health.appDownload' : 'login.androidApp') }}</router-link>
      </nav>

      <LoginPrivacy v-if="showPrivacy" @close="closePrivacy" />
      <div v-a11y-click class="toggle" @click="toggleMode">
        {{ isRegister ? $t('login.hasAccount') : $t('login.noAccount') }}
      </div>
    </div>
  </div>
</template>

<script setup>
import WorkspaceChoice from '@/workspace/WorkspaceChoice.vue'
import RegistrationAgreement from '@/components/privacy/RegistrationAgreement.vue'
import IhomyWordmark from '@/components/IhomyWordmark.vue'
import { ref, reactive, computed, defineAsyncComponent, watch, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { useUserStore } from '@/stores/user'
import { authApi } from '@/api'
import { appleInstallPlatform, isNativeApp } from '@/utils/platform'
import { ElMessage } from 'element-plus'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const { t } = useI18n()
const isNative = isNativeApp()
const apple = appleInstallPlatform()
const autofillReady = ref(false)
const autofilling = ref(false)
let autofillPromise = null

const loadAutofill = () => {
  if (!isNative) return Promise.resolve(null)
  if (!autofillPromise) autofillPromise = import('@/native/passwordAutofill').catch(() => null)
  return autofillPromise
}

const saveToSystem = (username, password) => {
  if (!isNative) return
  loadAutofill()
    .then((mod) => mod?.savePasswordToSystem(username, password))
    .catch(() => {})
}

const LoginPrivacy = defineAsyncComponent(() => import('./LoginPrivacy.vue'))
const showPrivacy = ref(false)
watch(
  () => route.query.privacy,
  (open) => {
    if (open === '1') showPrivacy.value = true
  },
  { immediate: true },
)
function closePrivacy() {
  showPrivacy.value = false
  if (route.query.privacy === '1') {
    const query = { ...route.query }
    delete query.privacy
    router.replace({ query })
  }
}
const consent = ref(null)
const privacyVersion = ref('')
const isRegister = ref(route.query.register === '1' || !!route.query.invite)
const regMode = ref(route.query.invite ? 'join' : 'create')
const loading = ref(false)
const formRef = ref()
const captchaId = ref('')
const captchaImage = ref('')

const _isReg = route.query.register === '1' || !!route.query.invite
// 演示账号预填:从 .env.local 的 VITE_DEMO_* 读取(仅开发环境配置;生产构建为空,密码不入仓库)
const DEMO_EMAIL = import.meta.env.VITE_DEMO_EMAIL || ''
const DEMO_PASSWORD = import.meta.env.VITE_DEMO_PASSWORD || ''
const form = reactive({
  familyName: '',
  inviteCode: route.query.invite || '',
  email: _isReg ? '' : DEMO_EMAIL,
  password: _isReg ? '' : DEMO_PASSWORD,
  confirmPassword: '',
  captchaCode: _isReg ? '' : 'qwer',
})

const rules = computed(() => ({
  email: [
    { required: true, message: t('login.emailRequired'), trigger: 'blur' },
    { type: 'email', message: t('login.emailInvalid'), trigger: 'blur' },
  ],
  password: [{ required: true, message: t('login.passwordRequired'), trigger: 'blur' }],
  confirmPassword: isRegister.value
    ? [
        { required: true, message: t('login.confirmPasswordRequired'), trigger: 'blur' },
        {
          validator: (r, v, cb) => (v === form.password ? cb() : cb(new Error(t('login.passwordMismatch')))),
          trigger: 'blur',
        },
      ]
    : [],
  captchaCode: [{ required: true, message: t('login.captchaRequired'), trigger: 'blur' }],
  familyName:
    isRegister.value && regMode.value === 'create' ? [{ required: true, message: t('login.familyNameRequired'), trigger: 'blur' }] : [],
  inviteCode:
    isRegister.value && regMode.value === 'join' ? [{ required: true, message: t('login.inviteCodeRequired'), trigger: 'blur' }] : [],
}))

// 加载图形验证码(登录/注册共用,进入页面即加载)
const loadCaptcha = async () => {
  try {
    const data = await authApi.captcha()
    captchaId.value = data.captchaId
    captchaImage.value = data.image
    form.captchaCode = ''
  } catch (e) {
    // 忽略
  }
}
loadCaptcha()

onMounted(async () => {
  const mod = await loadAutofill()
  if (mod) autofillReady.value = await mod.passwordAutofillAvailable()
})

// 系统密码管理器(面容/指纹解锁)填充账号密码
const onAutofill = async () => {
  if (autofilling.value) return
  const mod = await loadAutofill()
  if (!mod) return
  autofilling.value = true
  try {
    const credential = await mod.fillPasswordFromSystem()
    if (!credential) return
    if (credential.username) form.email = credential.username
    if (credential.password) form.password = credential.password
    formRef.value?.clearValidate?.(['email', 'password'])
  } catch (e) {
    if (e?.code === 'NO_CREDENTIAL') ElMessage.warning(t('login.autofillEmpty'))
    else if (e?.code !== 'USER_CANCELLED') ElMessage.warning(t('login.autofillFailed'))
  } finally {
    autofilling.value = false
  }
}

const toggleMode = () => {
  privacyVersion.value = ''
  isRegister.value = !isRegister.value
  if (isRegister.value) {
    form.email = ''
    form.password = ''
    form.confirmPassword = ''
    form.captchaCode = ''
  } else {
    form.email = DEMO_EMAIL
    form.password = DEMO_PASSWORD
    form.captchaCode = 'qwer'
  }
  loadCaptcha()
}

const onSubmit = async () => {
  if (loading.value || (isRegister.value && !privacyVersion.value)) return
  await formRef.value.validate()
  loading.value = true
  try {
    if (isRegister.value) {
      const payload = {
        privacyAccepted: true,
        privacyVersion: privacyVersion.value,
        email: form.email.trim(),
        password: form.password,
        confirmPassword: form.confirmPassword,
        captchaId: captchaId.value,
        captchaCode: form.captchaCode.trim(),
        familyName: regMode.value === 'create' ? form.familyName : '',
        inviteCode: regMode.value === 'join' ? form.inviteCode.trim() : '',
      }
      await userStore.register(payload)
      saveToSystem(payload.email, payload.password)
      // 注册成功后不自动登录:跳转登录页,登录后才能访问自己的家庭
      ElMessage.success(regMode.value === 'create' ? t('login.createdHint') : t('login.joinedHint'))
      isRegister.value = false
      form.password = ''
      form.confirmPassword = ''
      form.captchaCode = ''
      loadCaptcha()
    } else {
      const email = form.email.trim()
      const password = form.password
      await userStore.login({
        email,
        password,
        captchaId: captchaId.value,
        captchaCode: form.captchaCode.trim(),
      })
      if (!userStore.mustChangePassword) saveToSystem(email, password)
      ElMessage.success(t('login.loginSuccess'))
      // 首登强制改密:留在登录页让全局改密弹窗处理,改完再跳转(否则会拉一串被后端拦的接口)
      if (!userStore.mustChangePassword) router.push(route.query.redirect || '/')
    }
  } catch (e) {
    if (isRegister.value) consent.value?.load()
    // 验证码一次性:失败后强制刷新,避免用旧验证码反复试
    loadCaptcha()
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  position: relative;
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #ede4d3 0%, #e2d8c4 50%, #d6cbb4 100%);
  padding: 16px;
  overflow: hidden;
}
/* 背景色块:同首页毛玻璃风格 */
.bg-blobs {
  position: absolute;
  inset: 0;
  z-index: 0;
  pointer-events: none;
}
.blob {
  position: absolute;
  border-radius: 50%;
  filter: blur(60px);
  opacity: 0.4;
}
.login-card {
  position: relative;
  z-index: 1;
  width: 100%;
  max-width: 400px;
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(20px) saturate(1.4);
  -webkit-backdrop-filter: blur(20px) saturate(1.4);
  border: 1px solid rgba(255, 255, 255, 0.5);
  border-radius: 16px;
  padding: 32px 28px;
  box-shadow: 0 12px 40px rgba(58, 46, 34, 0.15);
}
html.dark .login-page {
  background: linear-gradient(135deg, var(--color-bg) 0%, var(--color-bg-2) 50%, var(--color-card) 100%);
}
html.dark .blob {
  opacity: 0.1;
}
html.dark .login-card {
  background-color: rgba(var(--color-card-rgb), 0.55);
  border-color: rgba(255, 255, 255, 0.12);
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.4);
}
.login-title {
  font-size: 26px;
  font-weight: 700;
  color: var(--color-primary);
  text-align: center;
}
.login-sub {
  text-align: center;
  color: var(--color-text-secondary);
  margin: 8px 0 24px;
  font-size: 14px;
}
.reg-mode {
  display: flex;
  margin-bottom: 18px;
}
.reg-mode .el-radio-button {
  flex: 1;
}
.captcha-row {
  display: flex;
  gap: 10px;
  width: 100%;
}
.captcha-img {
  height: 32px;
  border-radius: 4px;
  cursor: pointer;
  border: 1px solid var(--color-border);
}
.autofill-btn {
  width: 100%;
  margin-bottom: 12px;
}
.submit-btn {
  width: 100%;
  margin-top: 8px;
}
.login-links {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  margin-top: 12px;
  gap: 4px 0;
}
.login-links button {
  background: none;
  border: 0;
  cursor: pointer;
  font: inherit;
}
.login-links :is(a, button) {
  padding: 0 10px;
  font-size: 12px;
  line-height: 1.35;
  color: var(--color-text-secondary);
  text-decoration: none;
}
.login-links > * + * {
  border-inline-start: 1px solid var(--color-border);
}
.login-links :is(a, button):is(:hover, :focus-visible) {
  color: var(--leaf-ink);
}
.toggle {
  text-align: center;
  margin-top: 18px;
  color: var(--leaf-ink);
  font-size: 13px;
  cursor: pointer;
}

@media (max-width: 768px) {
  .login-card {
    width: 92vw !important;
    max-width: 400px;
    padding: 24px 20px;
  }
  .login-title {
    font-size: 22px;
  }
}
</style>
