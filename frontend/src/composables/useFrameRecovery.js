import { onScopeDispose, ref, watch } from 'vue'

// 浏览器的 load 只保证文档加载完。静态 WebAssembly 页还需等画布和引擎都可用。
// 只在首次使用前自动重建，已有操作的页面必须由用户明确选择是否重新载入。
export function useFrameRecovery(frameEl, onReady) {
  const frameKey = ref(0)
  const frameLoaded = ref(false)
  const frameFailed = ref(false)
  const needsAudio = ref(false)
  const delays = [1500, 5500]
  let attempts = 0
  let used = false
  let dispose = () => {}
  let readySince = 0

  function markUsed() {
    used = true
  }

  function replaceFrame() {
    dispose()
    frameLoaded.value = false
    frameFailed.value = false
    needsAudio.value = false
    frameKey.value++
  }

  function reloadFrame() {
    used = false
    attempts = 0
    replaceFrame()
  }

  watch(
    frameEl,
    (frame) => {
      dispose()
      if (!frame) return
      const started = performance.now()
      let stopped = false
      let retry, poll, doc, canvas
      let lastStatus
      let lastProgress = started
      readySince = 0
      const inputEvents = ['pointerdown', 'touchstart', 'keydown']
      const onInput = (event) => {
        if (event.isTrusted) markUsed()
      }
      function timedOut() {
        if (stopped || frameEl.value !== frame || frameLoaded.value || retry != null) return
        // 慢请求保留原实例。文档已加载却一直没有启动进度时，至多自动补一次。
        if (doc && !attempts && performance.now() - lastProgress >= 30000) return onLost()
        frameFailed.value = true
      }
      // 慢链路可手动重试，迟到的真实就绪信号仍可移除提示。
      const timeout = setTimeout(timedOut, 45000)
      function stopMonitoring(keepInput = false) {
        clearTimeout(timeout)
        clearTimeout(poll)
        frame.removeEventListener('load', onLoad)
        canvas?.removeEventListener('webglcontextlost', onLost)
        if (!keepInput) for (const name of inputEvents) doc?.removeEventListener(name, onInput, true)
      }
      function onLost() {
        if (stopped || frameEl.value !== frame || retry != null) return
        // 退避期间也保留输入监听，用户在重试前开始操作时不能丢掉这一局。
        stopMonitoring(true)
        frameLoaded.value = false
        if (used || attempts >= delays.length || (readySince && performance.now() - readySince > 20000)) {
          frameFailed.value = true
          return
        }
        frameFailed.value = false
        retry = setTimeout(() => {
          if (stopped || frameEl.value !== frame) return
          if (used) frameFailed.value = true
          else replaceFrame()
        }, delays[attempts++])
      }
      function inspect() {
        if (stopped || frameEl.value !== frame || retry != null) return
        const status = doc?.getElementById('status')
        if (!canvas || !status) return onLost()
        // HTML 默认的 300 × 150 画布可能一直是空的。初始化成功时引擎会主动设置绘图区大小。
        const host = doc.defaultView
        const startedEngine = status.hidden && host?.Module?.calledRun
        const sized = canvas.hasAttribute('width') && canvas.hasAttribute('height') && canvas.width && canvas.height
        const now = performance.now()
        const stage = startedEngine ? 'running' : status.hidden ? 'initializing' : status.textContent
        if (stage !== lastStatus) {
          lastStatus = stage
          lastProgress = now
        }
        if (!status.hidden && /上下文丢失|载入失败/.test(status.textContent)) {
          onLost()
        } else if (startedEngine && sized) {
          clearTimeout(timeout)
          frameFailed.value = false
          needsAudio.value = false
          frameLoaded.value = true
          readySince = performance.now()
          onReady()
        } else if (startedEngine && !sized && !host.AudioContext && !host.webkitAudioContext && performance.now() - started > 1200) {
          stopMonitoring()
          needsAudio.value = true
          frameFailed.value = true
        } else if (startedEngine && now - lastProgress >= 12000) {
          // WebKit 有时已执行入口却没有设置画布尺寸，也不会发出 contextlost。
          onLost()
        } else if (now - started < 120000) {
          poll = setTimeout(inspect, frameFailed.value ? 1000 : 250)
        } else {
          frameFailed.value = true
        }
      }
      function onLoad() {
        if (stopped || frameEl.value !== frame || doc || retry != null) return
        const current = frame.contentDocument
        if (current?.URL === 'about:blank') return
        clearTimeout(poll)
        doc = current
        frame.removeEventListener('load', onLoad)
        canvas = doc?.getElementById('canvas')
        for (const name of inputEvents) doc?.addEventListener(name, onInput, true)
        canvas?.addEventListener('webglcontextlost', onLost)
        inspect()
      }
      dispose = () => {
        stopped = true
        stopMonitoring()
        clearTimeout(retry)
      }
      // WebKit 重建进程时可能先换文档、后补发 load。只接管已完成的同源文档。
      function waitForDocument() {
        if (stopped || doc || frameEl.value !== frame || retry != null) return
        const current = frame.contentDocument
        if (current?.readyState === 'complete' && current.URL !== 'about:blank') return onLoad()
        if (performance.now() - started < 45000) poll = setTimeout(waitForDocument, 500)
      }
      frame.addEventListener('load', onLoad)
      waitForDocument()
    },
    { flush: 'post' },
  )
  onScopeDispose(() => dispose())
  return { frameKey, frameLoaded, frameFailed, needsAudio, reloadFrame, markUsed }
}
