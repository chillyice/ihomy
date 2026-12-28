// 国际化入口:语言偏好 localStorage('ihomy-lang'),默认跟随浏览器语言。
// 中文是默认语言、随首屏加载;英文按需动态加载(减少首屏体积),切到英文前先补文案再切换。
// 新增功能文案必须同步补 zh-CN.js 与 en.js 两个语言文件。
import { createI18n } from 'vue-i18n'
import { deviceZH, deviceEN } from './deviceMessages'
import zhCN from './zh-CN'

export const SUPPORTED_LOCALES = ['zh-CN', 'en']

const LOCALE_LOADERS = {
  en: () => import('./en'),
}
const loadedLocales = new Set(['zh-CN'])

function detectLocale() {
  const saved = typeof localStorage !== 'undefined' ? localStorage.getItem('ihomy-lang') : null
  if (saved && SUPPORTED_LOCALES.includes(saved)) return saved
  const nav = (typeof navigator !== 'undefined' && navigator.language ? navigator.language : 'zh-CN').toLowerCase()
  return nav.startsWith('zh') ? 'zh-CN' : 'en'
}

const i18n = createI18n({
  legacy: false,
  globalInjection: true,
  locale: detectLocale(),
  fallbackLocale: 'zh-CN',
  messages: {
    'zh-CN': {
      ...zhCN,
      device: deviceZH,
      agreement: {
        title: '隐私协议',
        read: '我已阅读并同意',
        link: '《隐私协议》',
        accept: '我已阅读并同意《隐私协议》',
        confirm: '同意并继续',
        leave: '不同意，退出登录',
        close: '返回注册',
        retry: '重新加载',
        loading: '正在获取隐私协议…',
        failed: '暂时无法确认协议版本，请检查网络后重试。',
        intro: '请阅读新版协议，同意后即可继续使用 ihomy。',
        enable: '开启家庭安全',
        household: '家庭授权',
        edition: '版本 {edition}',
        reviewHint: '处理监护申请、举报与申诉',
        manageHint: '查看隐私协议、管理监护授权与个人数据',
        family: '我同意开启当前家庭的安全与监护功能',
      },
      privacyNav: {
        title: '账号与家庭安全',
        manage: '隐私、监护与账号管理',
        policy: '隐私协议与注销进度',
        review: '家庭审核台',
        support: '隐私与技术支持',
      },
    },
  },
})

/** 确保该语言的文案已就绪(中文恒可用;英文首次调用时拉取对应 chunk)。 */
export async function ensureLocale(locale) {
  if (!SUPPORTED_LOCALES.includes(locale) || loadedLocales.has(locale)) return
  const loader = LOCALE_LOADERS[locale]
  if (!loader) return
  const mod = await loader()
  i18n.global.setLocaleMessage(locale, {
    ...mod.default,
    device: deviceEN,
    agreement: {
      title: 'Privacy agreement',
      read: 'I have read and accept the',
      link: 'Privacy agreement',
      accept: 'I have read and accept the privacy agreement',
      confirm: 'Agree and continue',
      leave: 'Decline and sign out',
      close: 'Back to registration',
      retry: 'Reload',
      loading: 'Loading the privacy agreement…',
      failed: 'Unable to verify the agreement. Check your connection and try again.',
      intro: 'Please read and accept the latest agreement to continue using ihomy.',
      enable: 'Enable family safety',
      household: 'Family permissions',
      edition: 'Version {edition}',
      reviewHint: 'Review guardian requests, reports and appeals',
      manageHint: 'Privacy agreement, guardians and personal data',
      family: 'I agree to enable safety and guardianship for this household',
    },
    privacyNav: {
      title: 'Account and family safety',
      manage: 'Privacy, guardians and account',
      policy: 'Privacy and deletion status',
      review: 'Family review',
      support: 'Privacy and support',
    },
  })
  loadedLocales.add(locale)
}

// 宿主首次打开时走 main.js 原有的文案预加载逻辑，不持久化到 Web。
export function selectLocale(locale) {
  if (!SUPPORTED_LOCALES.includes(locale)) return
  i18n.global.locale.value = locale
  if (typeof document !== 'undefined') document.documentElement.lang = locale
}

export async function applyLocale(locale) {
  localStorage.setItem('ihomy-lang', locale)
  try {
    await ensureLocale(locale)
  } finally {
    // 文案加载失败也切过去:fallbackLocale(zh-CN)仍能显示中文,不至于卡在旧语言
    selectLocale(locale)
  }
}

if (typeof document !== 'undefined') document.documentElement.lang = i18n.global.locale.value

export default i18n
