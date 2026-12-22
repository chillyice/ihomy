// 系统密码管理器接入(仅原生壳):Android Credential Manager / iOS 密码自动填充。
// 这里只读写系统凭据库,不在 App 内另存一份账号密码。
import { registerPlugin } from '@capacitor/core'
import { isNativeApp } from '@/utils/platform'

const IhomyPasswordAutofill = registerPlugin('IhomyPasswordAutofill')

/** 本机是否具备可用的系统密码填充能力(旧壳没有插件 / iOS 未配 Associated Domains 时返回 false) */
export async function passwordAutofillAvailable() {
  if (!isNativeApp()) return false
  try {
    const res = await IhomyPasswordAutofill.available()
    return !!(res && res.available)
  } catch (e) {
    return false
  }
}

/**
 * 唤起系统密码管理器(面容/指纹解锁)取回已保存的账号密码。
 * 用户取消返回 null;没有已保存凭据等错误继续抛出,由页面决定是否提示。
 */
export async function fillPasswordFromSystem() {
  if (!isNativeApp()) return null
  try {
    const res = await IhomyPasswordAutofill.getPassword()
    const username = typeof res?.username === 'string' ? res.username : ''
    const password = typeof res?.password === 'string' ? res.password : ''
    return username || password ? { username, password } : null
  } catch (e) {
    if (e?.code === 'USER_CANCELLED') return null
    throw e
  }
}

/** 登录/注册/改密成功后交给系统密码管理器保存;失败静默忽略,不影响主流程 */
export async function savePasswordToSystem(username, password) {
  if (!isNativeApp() || !username || !password) return false
  try {
    const res = await IhomyPasswordAutofill.savePassword({
      username: String(username),
      password: String(password),
    })
    return !!(res && res.saved)
  } catch (e) {
    return false
  }
}
