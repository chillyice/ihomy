import { useUserStore } from '@/stores/user'
let pending
function owner() {
  const user = useUserStore()
  return user.isLoggedIn && user.userInfo?.id ? user.userInfo.id + ':' + user.userInfo.familyId : ''
}
export function saveDraft(path, text) {
  const scope = owner()
  pending = scope ? { path, text, scope, expires: Date.now() + 60000 } : null
}
export function takeDraft(path) {
  const item = pending
  pending = null
  return item?.path === path && item.scope === owner() && item.expires > Date.now() ? item.text : ''
}
