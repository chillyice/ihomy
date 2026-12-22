// 自动更新只在 Wi-Fi 下执行；移动网络、断网或明确离线都拦下。
// 取不到状态（旧 WebView/测试环境）按可用处理，真正的原生壳能拿到准确网络类型。
export async function onWifi() {
  try {
    const { Network } = await import('@capacitor/network')
    const status = await Network.getStatus()
    if (!status || status.connected === false) return false
    return status.connectionType === 'wifi' || status.connectionType === 'unknown'
  } catch {
    return true
  }
}
