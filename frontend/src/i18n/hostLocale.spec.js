import { afterEach, describe, expect, it, vi } from 'vitest'
import i18n, { selectLocale } from './index'

const originalLocale = i18n.global.locale.value
afterEach(() => {
  selectLocale(originalLocale)
  vi.unstubAllGlobals()
})

describe('原生容器语言', () => {
  it('优先展示宿主语言，同步文档语言但不覆盖浏览器偏好', () => {
    const setItem = vi.fn()
    vi.stubGlobal('localStorage', { setItem })
    vi.stubGlobal('document', { documentElement: {} })
    for (const locale of ['en', 'zh-CN']) {
      selectLocale(locale)
      expect(i18n.global.locale.value).toBe(locale)
      expect(document.documentElement.lang).toBe(locale)
    }
    expect(setItem).not.toHaveBeenCalled()
  })

  it('兼容没有语言字段的早期原生包，忽略不支持的语言', () => {
    selectLocale('zh-CN')
    for (const value of [undefined, 'en-US', null, false]) {
      selectLocale(value)
      expect(i18n.global.locale.value).toBe('zh-CN')
    }
  })
})
