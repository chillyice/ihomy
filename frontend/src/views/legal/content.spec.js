import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { pages, messages, agreementPage } from './content'

const source = JSON.parse(readFileSync(new URL('../../../../backend/src/main/resources/privacy-agreement.json', import.meta.url), 'utf8'))
describe('public legal documents', () => {
  it('keeps pages and translations in sync', () => {
    expect(Object.keys(messages.en).sort()).toEqual(Object.keys(messages['zh-CN']).sort())
    for (const key of Object.keys(pages)) expect(messages.en[key]).toBeTruthy()
  })
  for (const kind of ['standard', 'dedicated'])
    for (const locale of ['zh-CN', 'en']) {
      it(kind + ' ' + locale, () => {
        const policy = { region: '', backupDays: 0, agreement: { edition: source.edition, sections: source[kind] } }
        const before = JSON.stringify(policy)
        const privacy = agreementPage(policy, locale, 'privacy')
        const terms = agreementPage(policy, locale, 'terms')
        const section = terms.agreement.sections[locale]
        expect(section).toHaveLength(1)
        expect(privacy.agreement.sections[locale]).not.toContain(section[0])
        expect(privacy.agreement.sections[locale].length).toBe(source[kind][locale].length - 1)
        expect(privacy.agreement.sections[locale].some((s) => s.retention)).toBe(true)
        expect(JSON.stringify(policy)).toBe(before)
      })
    }
  it('rejects missing or ambiguous terms', () => {
    expect(agreementPage(null, 'en', 'terms')).toBeNull()
    const term = { title: 'Terms of use' }
    expect(agreementPage({ agreement: { sections: { en: [term, term] } } }, 'en', 'terms')).toBeNull()
  })
})
