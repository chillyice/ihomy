// 房屋、物品和版本号都是 BIGINT。先保护服务端返回的整数字面量，再交给 Axios 解包。
// 同时跳过完整的 JSON 字符串，避免误改备注、名称、转义引号和序列化后的 geometry。
export function preserveItemIntegers(data) {
  if (typeof data !== 'string' || !/\d{16}/.test(data)) return data
  return data.replace(/"(?:[^"\\]|\\.)*"|-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?/g, (token) => {
    if (token.length < 16 || token.startsWith('"') || /[eE.]/.test(token) || Number.isSafeInteger(Number(token))) return token
    return '"' + token + '"'
  })
}

export function prepareItemResponse(config) {
  if (config.url !== '/item' && config.url !== '/auth/families' && !config.url?.startsWith('/item/')) return
  const steps = config.transformResponse
  if (Array.isArray(steps) && !steps.includes(preserveItemIntegers)) config.transformResponse = [preserveItemIntegers, ...steps]
}
