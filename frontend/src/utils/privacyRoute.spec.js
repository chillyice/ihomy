import { describe, it, expect } from 'vitest'
import { privacyRoute, isPrivacyPanel } from './privacyRoute'

describe('privacy destinations', () => {
  it('keeps logged-out visitors on login, even with an old review link', () => {
    expect(privacyRoute({ isLoggedIn: false }, true)).toEqual({ name: 'Login', query: { privacy: '1' } })
  })
  it('keeps self-service in the appropriate directory and reserves review for OPS', () => {
    const member = { isLoggedIn: true }
    const ops = { ...member, isOps: true, isPureOps: true }
    expect(privacyRoute(member, true)).toEqual({ name: 'Settings', query: { tab: 'privacy' } })
    expect(privacyRoute(ops)).toEqual({ name: 'Ops', query: { tab: 'privacy' } })
    expect(privacyRoute({ ...member, isOps: true }, true)).toEqual({ name: 'Ops', query: { tab: 'review' } })
    expect(isPrivacyPanel(privacyRoute(member))).toBe(true)
    expect(isPrivacyPanel(privacyRoute(ops, true))).toBe(false)
    expect(isPrivacyPanel({ name: 'Home', query: { tab: 'privacy' } })).toBe(false)
  })
})
