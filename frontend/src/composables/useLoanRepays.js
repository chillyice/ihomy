import { ref } from 'vue'
import { bookApi, financeApi, loanApi } from '@/api'
import { useUserStore } from '@/stores/user'

const pending = new Map()
const keyOf = (user) => `${user.userInfo?.id}:${user.userInfo?.familyId}`
const canSync = (user) => user.isLoggedIn && user.canWriteBook && (user.isOwner || user.hasPerm('loan:view'))
const missingEndpoint = (error) => error?.response?.status === 404 || error?.code === 404

// 旧服务器没有对账接口。只有明确的 404 才降级，超时、拒绝及其他错误不能触发第二条写路径。
async function reconcile(user, key) {
  try {
    return await loanApi.reconcile()
  } catch (error) {
    if (!missingEndpoint(error)) throw error
  }
  const [loans, { loanRepayItems }] = await Promise.all([loanApi.list(), import('@/utils/loanRepay')])
  const items = loanRepayItems(loans)
  const counts = { created: 0, moved: 0, adjusted: 0 }
  for (let i = 0; i < items.length; i += 200) {
    if (!canSync(user) || keyOf(user) !== key) return null
    const result = await loanApi.syncRepay(items.slice(i, i + 200))
    for (const name of Object.keys(counts)) counts[name] += Number(result?.[name]) || 0
  }
  return counts
}

async function fetchNetWorth() {
  try {
    return await loanApi.netWorth()
  } catch (error) {
    if (!missingEndpoint(error)) throw error
  }
  const [accounts, products, loans, { resolveAssetCard }, { loanLedger, loanEngineInput }] = await Promise.all([
    bookApi.accounts(),
    financeApi.list(),
    loanApi.list(),
    import('@/utils/assetCard'),
    import('@/utils/loan'),
  ])
  if (![accounts, products, loans].every(Array.isArray)) return null
  if (loans.some((loan) => !loanLedger(loanEngineInput(loan)).valid)) return { available: false, reason: 'INVALID_LOAN' }
  return { available: true, ...resolveAssetCard({ accounts, products, loans, canViewLoan: true }) }
}

// 同一家庭、同一账号的首页和账本并发打开时共用一次对账。
export async function syncLoanRepays() {
  const user = useUserStore()
  if (!canSync(user)) return null
  const key = keyOf(user)
  if (!pending.has(key)) {
    pending.set(
      key,
      reconcile(user, key).finally(() => pending.delete(key)),
    )
  }
  return pending.get(key)
}

// 账本和首页使用同一份服务端资产快照，权限变化、切家庭或旧请求迟到时清空旧值。
export function useNetWorth() {
  const user = useUserStore()
  const assetCard = ref(null)
  const assetError = ref('')
  let revision = 0

  const clearAssets = () => {
    revision++
    assetCard.value = null
    assetError.value = ''
  }
  const loadAssets = async () => {
    clearAssets()
    if (!user.isLoggedIn || !user.canReadBook) return
    if (!user.isOwner && !user.hasPerm('loan:view')) {
      assetError.value = 'book.ledger.netForbidden'
      return
    }
    const current = revision
    const key = keyOf(user)
    const result = await fetchNetWorth().catch(() => null)
    if (current !== revision || keyOf(user) !== key || !user.canReadBook || !user.isLoggedIn) return
    if (result?.available && [result.fund, result.invest, result.debt, result.net].every(Number.isFinite)) assetCard.value = result
    else assetError.value = result?.reason === 'INVALID_LOAN' ? 'book.ledger.netInvalid' : 'book.ledger.netUnavailable'
  }
  return { assetCard, assetError, loadAssets, clearAssets }
}
