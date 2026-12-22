import { beforeEach, describe, expect, it, vi } from 'vitest'

const state = vi.hoisted(() => ({
  native: true,
  plugin: {
    available: vi.fn(),
    getPassword: vi.fn(),
    savePassword: vi.fn(),
  },
}))

vi.mock('@/utils/platform', () => ({ isNativeApp: () => state.native }))
vi.mock('@capacitor/core', () => ({ registerPlugin: () => state.plugin }))

const { passwordAutofillAvailable, fillPasswordFromSystem, savePasswordToSystem } = await import('./passwordAutofill')

beforeEach(() => {
  state.native = true
  state.plugin.available.mockReset()
  state.plugin.getPassword.mockReset()
  state.plugin.savePassword.mockReset()
})

describe('系统密码管理器', () => {
  it('Web 端不调用原生插件', async () => {
    state.native = false
    expect(await passwordAutofillAvailable()).toBe(false)
    expect(await fillPasswordFromSystem()).toBeNull()
    expect(await savePasswordToSystem('user@example.com', 'secret')).toBe(false)
    expect(state.plugin.available).not.toHaveBeenCalled()
    expect(state.plugin.getPassword).not.toHaveBeenCalled()
    expect(state.plugin.savePassword).not.toHaveBeenCalled()
  })

  it('按平台能力决定是否显示填充按钮', async () => {
    state.plugin.available.mockResolvedValue({ available: true })
    expect(await passwordAutofillAvailable()).toBe(true)
    state.plugin.available.mockResolvedValue({ available: false })
    expect(await passwordAutofillAvailable()).toBe(false)
    state.plugin.available.mockRejectedValue(new Error('not implemented'))
    expect(await passwordAutofillAvailable()).toBe(false)
  })

  it('读取系统保存的账号密码', async () => {
    state.plugin.getPassword.mockResolvedValue({ username: 'user@example.com', password: 'secret' })
    expect(await fillPasswordFromSystem()).toEqual({ username: 'user@example.com', password: 'secret' })
  })

  it('用户取消时静默返回,没有凭据时把错误交给页面提示', async () => {
    state.plugin.getPassword.mockRejectedValue(Object.assign(new Error('cancel'), { code: 'USER_CANCELLED' }))
    expect(await fillPasswordFromSystem()).toBeNull()
    state.plugin.getPassword.mockRejectedValue(Object.assign(new Error('no credential'), { code: 'NO_CREDENTIAL' }))
    await expect(fillPasswordFromSystem()).rejects.toMatchObject({ code: 'NO_CREDENTIAL' })
  })

  it('登录成功后把账号密码交给系统密码记录器,失败不影响登录', async () => {
    state.plugin.savePassword.mockResolvedValue({ saved: true })
    expect(await savePasswordToSystem('user@example.com', 'secret')).toBe(true)
    expect(state.plugin.savePassword).toHaveBeenCalledWith({ username: 'user@example.com', password: 'secret' })
    state.plugin.savePassword.mockRejectedValue(new Error('no manager'))
    expect(await savePasswordToSystem('user@example.com', 'secret')).toBe(false)
  })
})
