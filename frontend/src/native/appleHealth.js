// HealthKit 读权限由系统管理。只传账号、令牌与同步摘要，健康样本留在原生层。
import { watch } from 'vue'
import { healthApi } from '@/api'
import { ensureFreshToken } from '@/api/request'
import { useUserStore } from '@/stores/user'
import { decodeJwtPayload, isTokenExpired } from '@/utils/jwt'
import { isIOSApp } from '@/utils/platform'
import { IhomyHealth } from './health'

function ownerIdFor(user) {
  const id = String(user.userInfo?.id ?? '')
  // 登录令牌与本地资料可能分两次恢复。两者不一致时不使用任何一方的账号。
  return user.isLoggedIn && id && decodeJwtPayload(user.token)?.sub === id ? id : ''
}

function requireOwner(expected) {
  const id = ownerIdFor(useUserStore())
  if (!id || (expected && id !== expected)) throw new Error('LOGIN_REQUIRED')
  return id
}

export function installAppleHealthBridge() {
  if (!isIOSApp()) return
  const user = useUserStore()
  return watch(
    () => ownerIdFor(user),
    (ownerId) => {
      // 登出和切换账号时，原生立即停止旧任务、清除凭据。旧版壳可能没有此方法。
      IhomyHealth.setAccount({ ownerId }).catch(() => {})
    },
    { immediate: true, flush: 'sync' },
  )
}

export async function appleHealthStatus() {
  const ownerId = requireOwner()
  const [capability, last] = await Promise.all([
    IhomyHealth.isAvailable().catch(() => ({ available: false, status: 'UNAVAILABLE' })),
    IhomyHealth.lastSync({ ownerId }).catch(() => null),
  ])
  requireOwner(ownerId)
  return { ...capability, last }
}

export async function requestAppleHealthAccess() {
  const ownerId = requireOwner()
  const result = await IhomyHealth.requestPermissions({ ownerId })
  requireOwner(ownerId)
  // 系统不会告诉 App 用户勾选了哪些只读权限。
  if (!result?.requested) throw new Error('AUTH_REQUIRED')
}

export async function syncAppleHealthNow() {
  const ownerId = requireOwner()
  await ensureFreshToken()
  requireOwner(ownerId)
  const { token } = useUserStore()
  if (isTokenExpired(token, 0)) throw new Error('LOGIN_REQUIRED')
  const result = await IhomyHealth.sync({ ownerId, token, days: 7 })
  requireOwner(ownerId)
  return result
}

async function revoke(ownerId, tokenId) {
  if (!tokenId) return
  requireOwner(ownerId)
  try {
    await healthApi.revokeToken(tokenId)
  } catch {
    throw new Error('REVOKE_FAILED')
  }
}

export async function disableAppleHealthAuto(revokedId) {
  const ownerId = requireOwner()
  const cleared = await IhomyHealth.clearAutoSync({ ownerId })
  requireOwner(ownerId)
  if (cleared?.auto !== false) throw new Error('SYNC_FAILED')
  if (cleared.ownerId === ownerId && cleared.tokenId !== String(revokedId)) {
    await revoke(ownerId, cleared.tokenId)
  }
}

export async function enableAppleHealthAuto(name) {
  const ownerId = requireOwner()
  const created = await healthApi.createToken({ name })
  requireOwner(ownerId)
  try {
    if (!created?.id || !created.token?.startsWith('hk_')) throw new Error('SYNC_FAILED')
    const result = await IhomyHealth.setAutoSync({ ownerId, enabled: true, token: created.token, tokenId: String(created.id) })
    requireOwner(ownerId)
    if (!result?.auto) throw new Error('SYNC_FAILED')
  } catch (error) {
    // 本机保存失败时撤销刚签发的专用令牌，不占用账号的设备额度。
    await revoke(ownerId, created?.id)
    throw error
  }
}
