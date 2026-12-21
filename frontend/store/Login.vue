<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { authApi } from '@/api'
import { useUserStore } from '@/stores/user'
import Policy from './Policy.vue'
import Account from './Account.vue'
const user = useUserStore(),
  { t } = useI18n()
const reg = ref(false),
  agreed = ref(false),
  adult = ref(false),
  busy = ref(false),
  tip = ref(''),
  image = ref('')
const form = reactive({ email: '', password: '', captchaId: '', captchaCode: '', confirmPassword: '', familyName: '', inviteCode: '' })
async function refresh() {
  form.captchaCode = ''
  try {
    const c = await authApi.captcha()
    form.captchaId = c.captchaId
    image.value = c.image
  } catch {
    tip.value = t('store.offline')
  }
}
onMounted(() => {
  if (!user.mustChangePassword) refresh()
})
async function submit() {
  if (busy.value) return
  busy.value = true
  try {
    if (user.mustChangePassword) {
      await user.changePassword({ oldPassword: form.password, newPassword: form.confirmPassword })
      return
    }
    if (!agreed.value || (reg.value && !adult.value)) return
    if (reg.value) {
      await user.register({ ...form, familyName: '' })
      reg.value = false
      tip.value = t('store.registered')
      await refresh()
    } else {
      const { email, password, captchaId, captchaCode } = form
      await user.login({ email, password, captchaId, captchaCode })
    }
  } catch {
    tip.value = t('store.bad')
    if (!user.mustChangePassword) await refresh()
  } finally {
    busy.value = false
    form.password = ''
    form.confirmPassword = ''
  }
}
function toggleRegistration() {
  reg.value = !reg.value
  agreed.value = false
  form.password = ''
  tip.value = ''
}
function quit() {
  user.logout()
  refresh()
}
</script>
<template>
  <h1>{{ $t('store.intro') }}</h1>
  <form class="panel stack" @submit.prevent="submit">
    <h2>{{ $t(user.mustChangePassword ? 'store.change' : reg ? 'store.register' : 'store.login') }}</h2>
    <input
      v-if="!user.mustChangePassword"
      v-model.trim="form.email"
      type="email"
      autocomplete="email"
      required
      :placeholder="$t('store.email')"
    />
    <input
      v-model="form.password"
      type="password"
      :autocomplete="reg ? 'new-password' : 'current-password'"
      required
      :placeholder="$t('store.password')"
    />
    <input
      v-if="reg || user.mustChangePassword"
      v-model="form.confirmPassword"
      type="password"
      autocomplete="new-password"
      required
      :placeholder="$t(user.mustChangePassword ? 'store.newPass' : 'store.repeat')"
    />
    <template v-if="!user.mustChangePassword">
      <template v-if="reg">
        <input v-model.trim="form.inviteCode" required maxlength="64" :placeholder="$t('store.invite')" />
        <label><input type="checkbox" v-model="adult" required />{{ $t('store.joinConfirm') }}</label>
      </template>
      <div class="row">
        <input v-model.trim="form.captchaCode" required :placeholder="$t('store.captcha')" /><button
          class="captcha"
          type="button"
          @click="refresh"
        >
          <img v-if="image" :src="image" :alt="$t('store.refresh')" /><span v-else>{{ $t('store.refresh') }}</span>
        </button>
      </div>
      <Policy />
      <label><input type="checkbox" v-model="agreed" required />{{ $t('store.agree') }}</label>
    </template>
    <p v-if="tip" role="status">{{ tip }}</p>
    <button class="primary" :disabled="busy">
      {{ $t(user.mustChangePassword ? 'store.change' : reg ? 'store.register' : 'store.login') }}
    </button>
    <button v-if="!user.mustChangePassword" type="button" @click="toggleRegistration">
      {{ $t(reg ? 'store.back' : 'store.newInvite') }}
    </button>
    <button v-else type="button" @click="quit">
      {{ $t('store.logout') }}
    </button>
  </form>
  <Account />
</template>
