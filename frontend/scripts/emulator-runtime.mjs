// 仅处理本项目复制出的 EmulatorJS 运行时。升级后如入口变化，让构建明确提示复查。
export function prepareEmulatorRuntime(source) {
  const update = 'if (this.debug || (window.location && ["localhost", "127.0.0.1"].includes(location.hostname))) this.checkForUpdates();'
  const entry = 'initGameCore(js, wasm, thread) {'
  const recordButton = 'if (this.config.buttonOpts.screenRecord.visible === false)'
  const recordOptions = 'const screenRecordFPS = this.capture.video.fps.toString();'
  const finishOptions = 'checkForEmptyMenu(screenCaptureOptions);'
  // 移动 Safari 启动静音核心、或切走页面释放音频后，OpenAL 对象可能存在但没有 currentCtx。
  const audioGuard = 'if (!this.Module.AL) return;'
  if (![update, entry, recordButton, recordOptions, finishOptions, audioGuard].every((marker) => source.includes(marker))) {
    throw new Error('EmulatorJS 运行时入口已变更，请复核离线更新、常亮权限、音频和录屏能力处理')
  }
  return source
    .replace(update, 'if (this.debug) this.checkForUpdates();')
    .replace(audioGuard, 'if (!this.Module?.AL?.currentCtx?.sources?.length) break;')
    .replace(recordButton, 'if (!this.canRecordCanvas() || this.config.buttonOpts.screenRecord.visible === false)')
    .replace(recordOptions, 'if (this.canRecordCanvas()) {\n        ' + recordOptions)
    .replace(finishOptions, '}\n        ' + finishOptions)
    .replace(
      entry,
      `canRecordCanvas() { return (${canRecordCanvas.toString()})(window); }\n    ${entry}\n        js = (${handleOptionalWakeLock.toString()})(js);`,
    )
}

// 部分 WKWebView / WebKit 只支持游戏画布，不提供录制或可用的编码格式。
// 仅隐藏对应按钮及录屏菜单，保留截图、画质设定和游戏本身。
export function canRecordCanvas(scope) {
  const recorder = scope.MediaRecorder
  return (
    typeof recorder === 'function' &&
    typeof recorder.isTypeSupported === 'function' &&
    typeof scope.HTMLCanvasElement?.prototype?.captureStream === 'function' &&
    (recorder.isTypeSupported('video/mp4') || recorder.isTypeSupported('video/webm'))
  )
}

// 各核心只在关闭时才 await sentinelPromise，首次拒绝会提前产生 unhandledrejection。
// 保留原 Promise 给核心自己的释放分支，只补充拒绝处理器。原生权限、WASM 和存档均不变。
export function handleOptionalWakeLock(bytes) {
  const script = typeof bytes === 'string' ? bytes : new TextDecoder().decode(bytes)
  const request = 'RPE.sentinelPromise=navigator.wakeLock.request("screen")'
  if (!script.includes(request)) return bytes
  return script.replace(request, request + ';RPE.sentinelPromise.catch(() => {})')
}
