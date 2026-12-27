const LABEL_COLOR = '#C9807A'
export function profileLabel(raw) {
  const value = typeof raw?.label === 'string' ? raw.label.trim() : ''
  const color = /^#[\da-f]{6}$/i.test(raw?.color) ? raw.color.toUpperCase() : LABEL_COLOR
  return { label: value, color }
}

// null 表示本次没有取得原始标签。只保存资料，不能用空表单覆盖另一个请求中的标签。
export function profilePatch(profile, label, previous) {
  const nickname = (profile.nickname || '').trim()
  if (!nickname || nickname.length > 50) return { error: 'device.nicknameLength' }
  const fields = {
    nickname,
    avatar: profile.avatar || '',
    birthday: profile.birthday || null,
    gender: profile.gender ?? 0,
  }
  if (previous == null) return { fields }
  const current = profileLabel(label)
  if (current.label.length > 20) return { error: 'device.labelLength' }
  if (!current.label) return { fields, remove: !!previous.label }
  if (current.label === previous.label && current.color === previous.color) return { fields }
  return { fields, label: current }
}
