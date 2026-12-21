import { watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { privacyMessages } from './privacyMessages'
export function usePrivacyMessages() {
  const i18n = useI18n({ useScope: 'global' })
  watch(i18n.locale, (lang) => i18n.mergeLocaleMessage(lang, { store: privacyMessages(lang) }), { immediate: true })
  return i18n
}
