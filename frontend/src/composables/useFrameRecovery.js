import { onBeforeUnmount, ref, watch } from 'vue'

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
      readySince = 0
      const inputEvents = ['pointerdown', 'touchstart', 'keydown']
      const onInput = (event) => {
        if (event.isTrusted) markUsed()
      }
      function timedOut() {
        if (!stopped && !frameLoaded.value) frameFailed.value = true
      }
      // 慢链路可手动重试，迟到的真实就绪信号仍可移除提示。
      const timeout = setTimeout(timedOut, 45000)
      function stopMonitoring() {
        clearTimeout(timeout)
        clearTimeout(poll)
        frame.removeEventListener('load', onLoad)
        canvas?.removeEventListener('webglcontextlost', onLost)
        for (const name of inputEvents) doc?.removeEventListener(name, onInput, true)
      }
      function onLost() {
        if (stopped || retry != null) return
        stopMonitoring()
        frameLoaded.value = false
        if (used || attempts >= delays.length || (readySince && performance.now() - readySince > 20000)) {
          frameFailed.value = true
          return
        }
        frameFailed.value = false
        retry = setTimeout(() => {
          if (!stopped && frameEl.value === frame) replaceFrame()
        }, delays[attempts++])
      }
      function inspect() {
        if (stopped || frameEl.value !== frame || retry != null) return
        const status = doc?.getElementById('status')
        if (!canvas || !status) {
          frameFailed.value = true
          return
        }
        // HTML 默认的 300 × 150 画布可能一直是空的。初始化成功时引擎会主动设置绘图区大小。
        const host = doc.defaultView
        const startedEngine = status.hidden && host?.Module?.calledRun
        const sized = canvas.hasAttribute('width') && canvas.hasAttribute('height') && canvas.width && canvas.height
        if (!status.hidden && /上下文丢失/.test(status.textContent)) {
          onLost()
        } else if (startedEngine && sized) {
          clearTimeout(timeout)
          frameFailed.value = false
          needsAudio.value = false
          frameLoaded.value = true
          readySince = performance.now()
          onReady()
        } else if (startedEngine && !sized && !host.AudioContext && !host.webkitAudioContext && performance.now() - started > 1200) {
          needsAudio.value = true
          frameFailed.value = true
        } else if (!status.hidden && /载入失败/.test(status.textContent)) {
          frameFailed.value = true
        } else if (performance.now() - started < 120000) {
          poll = setTimeout(inspect, frameFailed.value ? 1000 : 250)
        } else {
          frameFailed.value = true
        }
      }
      function onLoad() {
        if (stopped || frameEl.value !== frame) return
        doc = frame.contentDocument
        if (doc?.URL === 'about:blank') return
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
      frame.addEventListener('load', onLoad)
      if (frame.contentDocument?.readyState === 'complete') onLoad()
    },
    { flush: 'post' },
  )
  onBeforeUnmount(() => dispose())
  return { frameKey, frameLoaded, frameFailed, needsAudio, reloadFrame, markUsed }
}
