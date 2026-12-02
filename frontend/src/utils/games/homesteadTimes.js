/** 执行次数输入:只留数字(最多四位,后端上限 9999);空串 = 永久做下去 */
export function digitsOnly(value) {
  return String(value ?? '')
    .replace(/\D/g, '')
    .slice(0, 4)
}
