<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { authApi } from '@/api'
import { useUserStore } from '@/stores/user'
import Policy from './Policy.vue'
const user = useUserStore(),
  { t } = useI18n()
const reg = ref(false),
  join = ref(false),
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
      await user.register({ ...form, familyName: join.value ? '' : form.familyName, inviteCode: join.value ? form.inviteCode : '' })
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
        <label><input v-model="join" type="checkbox" />{{ $t('store.join') }}</label>
        <input v-if="join" v-model.trim="form.inviteCode" required :placeholder="$t('store.invite')" />
        <input v-else v-model.trim="form.familyName" required :placeholder="$t('store.family')" />
        <label><input type="checkbox" v-model="adult" required />{{ $t('store.adult') }}</label>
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
      {{ $t(reg ? 'store.back' : 'store.new') }}
    </button>
    <button v-else type="button" @click="quit">
      {{ $t('store.logout') }}
    </button>
  </form>
</template>
