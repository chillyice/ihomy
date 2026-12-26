// 仅处理本项目复制出的 EmulatorJS 运行时。升级后如入口变化，让构建明确提示复查。
export function prepareEmulatorRuntime(source) {
  const update = 'if (this.debug || (window.location && ["localhost", "127.0.0.1"].includes(location.hostname))) this.checkForUpdates();'
  const entry = 'initGameCore(js, wasm, thread) {'
  if (!source.includes(update) || !source.includes(entry)) {
    throw new Error('EmulatorJS 运行时入口已变更，请复核离线更新和常亮权限处理')
  }
  return source
    .replace(update, 'if (this.debug) this.checkForUpdates();')
    .replace(entry, entry + '\n        js = (' + handleOptionalWakeLock.toString() + ')(js);')
}

// 各核心只在关闭时才 await sentinelPromise，首次拒绝会提前产生 unhandledrejection。
// 保留原 Promise 给核心自己的释放分支，只补充拒绝处理器。原生权限、WASM 和存档均不变。
export function handleOptionalWakeLock(bytes) {
  const script = typeof bytes === 'string' ? bytes : new TextDecoder().decode(bytes)
  const request = 'RPE.sentinelPromise=navigator.wakeLock.request("screen")'
  if (!script.includes(request)) return bytes
  return script.replace(request, request + ';RPE.sentinelPromise.catch(() => {})')
}
