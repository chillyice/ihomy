// Legacy links, role-specific destinations and the restricted-account redirect share this mapping.
export function privacyRoute(user, review = false) {
  if (!user.isLoggedIn) return { name: 'Login', query: { privacy: '1' } }
  if (review && user.isOps) return { name: 'Ops', query: { tab: 'review' } }
  return { name: user.isPureOps ? 'Ops' : 'Settings', query: { tab: 'privacy' } }
}

export function isPrivacyPanel(route) {
  return ['Settings', 'Ops'].includes(route.name) && route.query?.tab === 'privacy'
}
