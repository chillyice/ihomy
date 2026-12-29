import { computed, onBeforeUnmount, reactive, watch } from 'vue'
import { storeApi } from '@/api'

export function validPolicy(policy) {
  const doc = policy?.agreement
  return !!doc?.version && !!doc.edition && ['zh-CN', 'en'].every((lang) => doc.sections?.[lang]?.length)
}

// No browser flag can approve an account. Discard late responses after logout or a change of identity.
export function useAgreement(user, onAccepted) {
  const account = computed(() => (user.isLoggedIn && !user.mustChangePassword ? String(user.userInfo?.id || 'session') : ''))
  const gate = reactive({ locked: false, policy: null, failed: false, saving: false, reload, accept })
  let generation = 0
  let checking = false
  async function unlock(run) {
    // 仅在解除当前弹窗时跳转。已签署账号的后台检查保留原页面。
    if (gate.locked && onAccepted) await onAccepted()
    if (run === generation) {
      gate.locked = false
      gate.policy = null
    }
  }
  async function reload() {
    const run = ++generation
    checking = true
    // Keep the dialog open only while refreshing an already visible one; otherwise check in the background.
    const visible = gate.locked && !!(gate.policy || gate.failed)
    Object.assign(gate, { locked: visible, failed: false, saving: false, policy: null })
    if (!account.value) {
      gate.locked = false
      checking = false
      return
    }
    // Login writes the token just before the user ID. Coalesce those two synchronous changes.
    if (!user.userInfo?.id) {
      await Promise.resolve()
      if (run !== generation) return
    }
    try {
      const result = await storeApi.agreement()
      if (run !== generation) return
      if ((user.userInfo?.id && result.userId !== user.userInfo.id) || !validPolicy(result.policy)) throw new Error('agreement')
      if (result.accepted === true) await unlock(run)
      else {
        gate.policy = result.policy
        gate.locked = true
      }
    } catch {
      if (run === generation) gate.failed = true
    } finally {
      if (run === generation) checking = false
    }
  }
  async function accept(version) {
    if (!version || gate.policy?.agreement.version !== version || gate.saving) return
    const run = generation
    gate.saving = true
    try {
      await storeApi.acceptAgreement(version)
      if (run === generation) await unlock(run)
    } catch {
      // A newer document may have been published while the dialog was open.
      if (run === generation) await reload()
    } finally {
      if (run === generation) gate.saving = false
    }
  }
  function required() {
    if (!gate.locked && !checking && account.value) void reload()
  }
  watch(account, reload, { immediate: true, flush: 'sync' })
  window.addEventListener('ihomy:privacy-required', required)
  onBeforeUnmount(() => {
    generation++
    window.removeEventListener('ihomy:privacy-required', required)
  })
  return gate
}
