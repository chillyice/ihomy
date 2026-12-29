<template>
  <div class="mobile-me">
    <!-- 家庭封面:横图门脸,有封面才占位(无封面不留空框),不挂任何点击,避免与下面的设置入口抢手势 -->
    <FamilyCover :src="appStore.family?.coverImage" class="me-cover" :alt="appStore.familyName" />

    <!-- 用户信息 -->
    <div class="me-header paper-surface">
      <el-avatar :size="56" :src="userInfo?.avatar" aria-hidden="true">
        <template v-if="userInfo?.nickname">{{ userInfo.nickname.charAt(0) }}</template>
        <el-icon v-else><User /></el-icon>
      </el-avatar>
      <div class="me-user-info">
        <div class="me-nickname">{{ userInfo?.nickname || $t(userStore.isLoggedIn ? 'mobile.me' : 'mobile.signedOut') }}</div>
        <div class="me-family">{{ appStore.familyName || 'ihomy' }}</div>
      </div>
      <button v-if="!userStore.isLoggedIn" type="button" class="me-login-btn" @click="$router.push('/login')">
        {{ $t('login.title') }}
      </button>
    </div>

    <!-- 家庭切换 -->
    <div v-if="userStore.isLoggedIn && families.length > 1" class="me-section paper-surface">
      <div v-a11y-click class="me-row" @click="showFamilySwitch = !showFamilySwitch">
        <SettingsIcon v-if="isWarm" name="family" class="me-row-icon" />
        <span v-else class="me-row-icon" aria-hidden="true">🔄</span>
        <span class="me-row-text">{{ $t('nav.switchFamily') }}</span>
        <el-icon class="me-row-arrow" :class="{ open: showFamilySwitch }"><ArrowRight /></el-icon>
      </div>
      <transition name="expand">
        <div v-show="showFamilySwitch" class="family-list">
          <div
            v-a11y-click
            v-for="f in families"
            :key="f.familyId"
            class="family-item"
            :class="{ active: f.isCurrent }"
            @click="switchFamily(f.familyId)"
          >
            <FamilyCover :size="44" :src="f.coverImage" class="family-item-cover">{{ (f.name || 'i').charAt(0) }}</FamilyCover>
            <span class="family-item-name">{{ f.name }}</span>
            <el-icon v-if="f.isCurrent"><Check /></el-icon>
          </div>
        </div>
      </transition>
    </div>

    <!-- 设置区 -->
    <div class="me-section paper-surface">
      <div v-a11y-click class="me-row" @click="toggleTheme">
        <SettingsIcon v-if="isWarm" :name="themeStore.isDusk ? 'dusk' : 'dawn'" class="me-row-icon" />
        <span v-else class="me-row-icon" aria-hidden="true">{{ themeStore.isDusk ? '🌙' : '☀️' }}</span>
        <span class="me-row-text">{{ themeStore.isDusk ? $t('theme.dusk') : $t('theme.dawn') }}</span>
        <el-switch :model-value="themeStore.isDusk" size="small" />
      </div>
      <div v-if="lightAvailable && sunLight" class="me-row">
        <SettingsIcon v-if="isWarm" name="appearance" class="me-row-icon" />
        <span v-else class="me-row-icon" aria-hidden="true">✨</span>
        <label for="me-light-effects" class="me-row-text">{{ $t('mobile.lightEffect') }}</label>
        <el-switch id="me-light-effects" v-model="sunLight.effectsEnabled.value" size="small" />
      </div>
      <div v-a11y-click class="me-row" @click="toggleLang">
        <SettingsIcon v-if="isWarm" name="language" class="me-row-icon" />
        <span v-else class="me-row-icon" aria-hidden="true">🌐</span>
        <span class="me-row-text">{{ $t('mobile.language') }}</span>
        <span class="me-row-value">{{ locale === 'en' ? 'EN' : '中' }}</span>
      </div>
      <div v-a11y-click class="me-row" @click="openEditor">
        <SettingsIcon v-if="isWarm" name="client" class="me-row-icon" />
        <span v-else class="me-row-icon" aria-hidden="true">📱</span>
        <span class="me-row-text">{{ $t('mobile.tabEditTitle') }}</span>
        <el-icon class="me-row-arrow"><ArrowRight /></el-icon>
      </div>
    </div>

    <!-- 功能入口 -->
    <div class="me-section paper-surface">
      <div v-a11y-click v-if="userStore.isLoggedIn" class="me-row" @click="$router.push('/settings')">
        <SettingsIcon v-if="isWarm" name="settings" class="me-row-icon" />
        <span v-else class="me-row-icon" aria-hidden="true">⚙️</span>
        <span class="me-row-text">{{ $t('nav.settings') }}</span>
        <el-icon class="me-row-arrow"><ArrowRight /></el-icon>
      </div>
      <div
        v-a11y-click
        v-if="userStore.isLoggedIn && (appleDevice || androidDevice)"
        class="me-row"
        @click="$router.push('/settings?tab=health')"
      >
        <SettingsIcon name="health" class="me-row-icon" />
        <span class="me-row-text">{{ $t(appleDevice ? 'settings.health.appleEntry' : 'settings.health.androidEntry') }}</span>
        <el-icon class="me-row-arrow"><ArrowRight /></el-icon>
      </div>
      <div v-a11y-click v-if="userStore.isLoggedIn" class="me-row" @click="$router.push('/member')">
        <SettingsIcon v-if="isWarm" name="members" class="me-row-icon" />
        <span v-else class="me-row-icon" aria-hidden="true">👥</span>
        <span class="me-row-text">{{ $t('mobile.members') }}</span>
        <el-icon class="me-row-arrow"><ArrowRight /></el-icon>
      </div>
      <div v-a11y-click v-if="userStore.isLoggedIn" class="me-row" @click="$router.push({ path: '/settings', query: { tab: 'profile' } })">
        <SettingsIcon v-if="isWarm" name="profile" class="me-row-icon" />
        <span v-else class="me-row-icon" aria-hidden="true">👤</span>
        <span class="me-row-text">{{ $t('settings.profile') }}</span>
        <el-icon class="me-row-arrow"><ArrowRight /></el-icon>
      </div>
    </div>

    <!-- 退出 -->
    <div v-if="userStore.isLoggedIn" class="me-section paper-surface">
      <div v-a11y-click class="me-row logout" @click="doLogout">
        <span class="me-row-text">{{ $t('nav.logout') }}</span>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, inject, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { ArrowRight, Check, User } from '@element-plus/icons-vue'
import { useAppStore } from '@/stores/app'
import FamilyCover from '@/components/FamilyCover.vue'
import { useUserStore } from '@/stores/user'
import { authApi } from '@/api'
import { useThemeStore } from '@/stores/theme'
import { applyLocale } from '@/i18n'
import { useMobileTabs } from '@/composables/useMobileTabs'
import SettingsIcon from '@/views/settings/SettingsIcon.vue'
import { useDevice } from '@/composables/useDevice'
import { isAndroidApp, isIOS, isIOSApp } from '@/utils/platform'
import { SUN_LIGHT_KEY } from '@/utils/useSunLight'

const { locale, t } = useI18n()
const appStore = useAppStore()
const userStore = useUserStore()
const androidDevice = isAndroidApp() || /Android/i.test(navigator.userAgent)
const appleDevice = isIOSApp() || isIOS()
const { openEditor } = useMobileTabs()
const { lightAvailable } = useDevice()
const sunLight = inject(SUN_LIGHT_KEY)

const userInfo = computed(() => userStore.userInfo)
const themeStore = useThemeStore()
const isWarm = computed(() => themeStore.theme === 'warm')
const families = ref([])
const showFamilySwitch = ref(false)

const toggleTheme = () => {
  themeStore.toggleMode()
}
const toggleLang = () => {
  const next = locale.value === 'en' ? 'zh-CN' : 'en'
  applyLocale(next)
}

const doLogout = () => {
  userStore.logout()
  location.reload()
}

const switchFamily = async (familyId) => {
  try {
    await userStore.switchFamily(familyId, true)
    ElMessage.success(t('nav.switchFamily') + ' ✓')
    location.reload()
  } catch (e) {
    ElMessage.error(e.message || 'Failed')
  }
}

onMounted(async () => {
  if (userStore.isLoggedIn) {
    try {
      families.value = await authApi.families()
    } catch (e) {
      families.value = []
    }
  }
})
</script>

<style scoped>
.mobile-me {
  padding: 12px var(--phone-gutter, 12px);
}

/* 家庭封面横幅:16:9 定高,圆角与下方卡片一致;深色模式不加遮罩(图本身就是内容) */
.me-cover {
  display: block;
  width: 100%;
  aspect-ratio: 16 / 9;
  object-fit: cover;
  border-radius: 14px;
  margin-bottom: 12px;
  background: rgba(0, 0, 0, 0.04);
}

.me-header {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 20px 16px;
  margin-bottom: 16px;
  background: rgba(255, 255, 255, 0.5);
  border-radius: 16px;
  border: 1px solid rgba(0, 0, 0, 0.04);
}
html.dark .me-header {
  background-color: rgba(255, 255, 255, 0.06);
  border-color: rgba(255, 255, 255, 0.06);
}
.me-user-info {
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
}
.me-nickname {
  font-size: 1.125rem;
  font-weight: 600;
  color: var(--color-text-primary, #333);
}
html.dark .me-nickname {
  color: #e8dcc8;
}
.me-family {
  font-size: 0.875rem;
  color: var(--color-text-secondary, #888);
  margin-top: 2px;
}
.me-login-btn {
  display: inline-flex;
  flex: none;
  border: 0;
  font: inherit;
  align-items: center;
  min-height: 44px;
  padding: 6px 16px;
  border-radius: 8px;
  background: var(--color-brand);
  color: var(--color-brand-text);
  font-size: 0.875rem;
  cursor: pointer;
}

.me-section {
  margin-bottom: 12px;
  background: rgba(255, 255, 255, 0.5);
  border-radius: 14px;
  border: 1px solid rgba(0, 0, 0, 0.04);
  overflow: hidden;
}
html.dark .me-section {
  background-color: rgba(255, 255, 255, 0.06);
  border-color: rgba(255, 255, 255, 0.06);
}
html.warm-paper-page :is(.me-header, .me-section) {
  background-color: var(--color-card);
  border-color: var(--color-border);
}

.me-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
  cursor: pointer;
  border-bottom: 1px solid rgba(0, 0, 0, 0.03);
  -webkit-tap-highlight-color: transparent;
  transition: background 0.18s ease;
}
html.dark .me-row {
  border-bottom-color: rgba(255, 255, 255, 0.04);
}
.me-row:last-child {
  border-bottom: none;
}
.me-row:active {
  background: rgba(0, 0, 0, 0.03);
}
html.dark .me-row:active {
  background: rgba(255, 255, 255, 0.04);
}

.me-row-icon {
  font-size: 18px;
  width: 24px;
  text-align: center;
  transition: transform 0.18s var(--ease-spring);
}
svg.me-row-icon {
  width: 28px;
  height: 28px;
}
.me-row:active .me-row-icon {
  transform: scale(0.88);
}
.me-row-text {
  flex: 1;
  font-size: 15px;
  color: var(--color-text-primary, #333);
}
html.dark .me-row-text {
  color: #e8dcc8;
}
.me-row-value {
  font-size: 14px;
  color: var(--color-text-secondary, #888);
}
.me-row-arrow {
  color: var(--color-text-secondary, #aaa);
  transition: transform 0.2s;
  font-size: 14px;
}
.me-row-arrow.open {
  transform: rotate(90deg);
}

.me-row.logout .me-row-text {
  text-align: center;
  color: #b04a3a;
}
html.dark .me-row.logout .me-row-text {
  color: var(--color-danger);
}

.family-list {
  overflow: hidden;
}
.family-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 16px 12px 52px;
  font-size: 14px;
  color: var(--color-text-primary, #333);
  cursor: pointer;
  border-bottom: 1px solid rgba(0, 0, 0, 0.03);
}
html.dark .family-item {
  color: #e8dcc8;
  border-bottom-color: rgba(255, 255, 255, 0.04);
}
/* 家庭封面缩略图:与桌面 56px 同口径,移动端行高更紧,降一档到 44px */
.family-item-cover {
  border-radius: 11px;
  flex-shrink: 0;
}
/* 长家庭名省略不换行(名称占满剩余宽度,勾选图标始终靠右) */
.family-item-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.family-item:last-child {
  border-bottom: none;
}
.family-item.active {
  color: var(--color-primary, var(--color-brand));
  font-weight: 600;
}
html.dark .family-item.active {
  color: var(--color-brand);
}
.family-item:active {
  background: rgba(0, 0, 0, 0.03);
}

.expand-enter-active,
.expand-leave-active {
  transition: max-height 0.25s ease;
  overflow: hidden;
}
.expand-enter-from,
.expand-leave-to {
  max-height: 0;
}
.expand-enter-to,
.expand-leave-from {
  max-height: 300px;
}
</style>
