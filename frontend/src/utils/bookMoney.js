// 收支、预算和周期模板都是 DECIMAL(10,2)，账户期初余额为有符号 DECIMAL(14,2)。
// 先检查用户的完整输入。parseFloat、限制最小值或提前四舍五入都会把错误的输入变成另一笔有效金额。
const normal = (raw) =>
  String(raw ?? '')
    .trim()
    .replace(/[。．]/g, '.')
    .replace(/[−－]/g, '-')
const amountPattern = /^(?:[0-9]{1,8}(?:\.[0-9]{0,2})?|\.[0-9]{1,2})$/
const balancePattern = /^[¥￥]?[+-]?(?:(?:[0-9]{1,12}|[0-9]{1,3}(?:[,，][0-9]{3}){1,3})(?:\.[0-9]{0,2})?|\.[0-9]{1,2})$/

export function bookAmount(raw) {
  const value = normal(raw)
  if (!amountPattern.test(value)) return null
  return Number(value) > 0 ? Number(value) : null
}

export function openingBalance(raw) {
  const value = normal(raw)
  if (value === '') return 0
  return balancePattern.test(value) ? Number(value.replace(/[¥￥,，]/g, '')) : null
}

export function toggleBalanceSign(raw) {
  const value = normal(raw)
  const currency = /^[¥￥]/.test(value) ? value[0] : ''
  const digits = value.slice(currency.length)
  if (!/^[+-]?\.?$/.test(digits) && openingBalance(value) == null) return null
  return currency + (digits.startsWith('-') ? digits.slice(1) : '-' + digits.replace(/^\+/, ''))
}

export function stepBookAmount(raw, delta) {
  const value = normal(raw)
  if ((value && !amountPattern.test(value)) || !Number.isSafeInteger(delta)) return null
  const cents = Math.round(Number(value) * 100)
  const next = cents + delta * 100
  if (next > 9999999999 || (next <= 0 && cents <= 1)) return null
  return (Math.max(1, next) / 100).toFixed(2)
}
