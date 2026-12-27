import { describe, expect, it } from 'vitest'
import { profileLabel, profilePatch } from './profileForm'

describe('个人资料与家庭身份标签独立更新', () => {
  const raw = { nickname: '  小禾 ', birthday: '', avatar: '', gender: 0, familyId: 91, presenceStatus: 'AWAY' }
  const saved = profileLabel({ label: '家人', color: '#a5c1ef' })
  it('清空生日必须带 null，不能把会话家庭和在线状态回写', () => {
    expect(profilePatch(raw, saved, saved)).toEqual({ fields: { nickname: '小禾', avatar: '', birthday: null, gender: 0 } })
  })
  it('仅在确实加载过原有标签时发出移除请求', () => {
    expect(profilePatch(raw, {}, saved).remove).toBe(true)
    expect(profilePatch(raw, {}, null).remove).toBeUndefined()
    expect(profilePatch(raw, {}, profileLabel(null)).remove).toBe(false)
    expect(profilePatch(raw, saved, null).label).toBeUndefined()
  })
  it('只提交实际修改的颜色或文字，空颜色回到默认色', () => {
    expect(profilePatch(raw, { label: ' 家人 ', color: '#a5c1ef' }, saved).label).toBeUndefined()
    expect(profilePatch(raw, { label: '家人', color: null }, saved).label).toEqual({ label: '家人', color: '#C9807A' })
    expect(profilePatch(raw, { label: '自定义', color: '#0A1B2C' }, saved).label).toEqual({ label: '自定义', color: '#0A1B2C' })
  })
  it('保存前校验昵称和标签的长度', () => {
    for (const name of ['  ', '名'.repeat(51)]) expect(profilePatch({ nickname: name }, {}, saved).error).toBeTruthy()
    expect(profilePatch(raw, { label: '签'.repeat(21) }, saved).error).toBeTruthy()
    expect(profilePatch({ ...raw, nickname: '名'.repeat(50) }, { label: '签'.repeat(20) }, saved).error).toBeUndefined()
  })
})
