import { shCommon, shVS, shFS, shScreen, shAO, shFilteredAO, shFinal } from './shaders.js'
import { sceneLocation, devicePosition, lightProfile } from './snapshot.js'

const { min, max, abs, cos, sin } = Math,
  rad = Math.PI / 180
const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
const sub = (a, b) => a.map((v, i) => v - b[i])
const clamp = (v, l, h) => Math.max(l, Math.min(v, h))

// 方向与审定样机相反，鼠标和单指共用这条路径。双指缩放、平移保持直觉方向。
export function rotatedView(start, moveX, moveY) {
  return { spin: start.spin - moveX * 0.44, elevation: clamp(start.elevation + moveY * 0.29, 24, 90) }
}

export function createScene(canvas, { onFrame = () => {}, onError = () => {}, onPick = () => {}, onSettle = () => {}, lite = false } = {}) {
  let home,
    dx,
    dy,
    x0,
    y0,
    geo,
    vertexCount,
    model,
    night = false,
    devices = [],
    target = null,
    profileDirty = true,
    pendingProfile = null
  let seed = 88
  const random = () => (seed = (seed * 16807) % 2147483647) / 2147483647
  let disposed = false,
    locked = false,
    timer,
    quality = 1
  const eventScope = new AbortController()
  const listen = (target, type, fn, more = {}) => target.addEventListener(type, fn, { ...more, signal: eventScope.signal })

  let gl,
    gpu,
    targets,
    spin = 0,
    elevation = 68.5,
    zoom = 1,
    aim = [0, 0],
    orbit,
    frame = 0,
    painted = false,
    fastNow = false
  const startEl = 68.5,
    shadowSize = lite ? 768 : 1536
  function orbitFor(w, h) {
    let a = spin * rad,
      b = elevation * rad,
      r = [cos(a), -sin(a), 0],
      u = [-sin(a) * sin(b), -cos(a) * sin(b), cos(b)],
      e = [sin(a) * cos(b), cos(a) * cos(b), sin(b)]
    let W = dx * abs(cos(a)) + dy * abs(sin(a)),
      H = (dx * abs(sin(a)) + dy * abs(cos(a))) * sin(b) + 1.16 * cos(b)
    let margin = clamp(max(dx, dy) * (w <= 680 ? 0.147 : 0.094), 0.45, 3.8)
    let span = max(W + margin, ((H + margin) * w) / h, ((H + 0.33) * w) / max(h - 56, 96)) / zoom
    let center = [x0 + aim[0], y0 + aim[1], 0.32]
    return { r, u, e, span, center, depth: max(17, dx + dy), extent: max(dx + 7.86, dy + 6.6) * 1.04, w, h }
  }
  function screenPoint(P) {
    let { e, r, u, span, center, depth, w, h } = orbit,
      q = sub(P, center)
    let s = w / span / (1 - dot(q, e) / (depth * 3.5))
    return [w / 2 + s * dot(q, r), h / 2 - s * dot(q, u)]
  }
  // WebGL 程序链接完成后 uniform 的位置固定，旋转期间不逐帧查询驱动。
  const locations = new WeakMap()
  function compile(v, f) {
    let p = gl.createProgram()
    for (let [type, src] of [
      [gl.VERTEX_SHADER, v],
      [gl.FRAGMENT_SHADER, f],
    ]) {
      let s = gl.createShader(type)
      gl.shaderSource(s, shCommon + src)
      gl.compileShader(s)
      if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw Error(gl.getShaderInfoLog(s))
      gl.attachShader(p, s)
      gl.deleteShader(s)
    }
    gl.linkProgram(p)
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw Error(gl.getProgramInfoLog(p))
    locations.set(p, Object.create(null))
    return p
  }
  function texture(w, h, depth = false, data = null, one = false) {
    let t = gl.createTexture()
    gl.bindTexture(gl.TEXTURE_2D, t)
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, depth ? gl.NEAREST : gl.LINEAR)
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, depth ? gl.NEAREST : gl.LINEAR)
    for (let k of [gl.TEXTURE_WRAP_S, gl.TEXTURE_WRAP_T]) gl.texParameteri(gl.TEXTURE_2D, k, data ? gl.REPEAT : gl.CLAMP_TO_EDGE)
    gl.texImage2D(
      gl.TEXTURE_2D,
      0,
      depth ? gl.DEPTH_COMPONENT24 : one ? gl.R8 : gl.RGBA8,
      w,
      h,
      0,
      depth ? gl.DEPTH_COMPONENT : one ? gl.RED : gl.RGBA,
      depth ? gl.UNSIGNED_INT : gl.UNSIGNED_BYTE,
      data,
    )
    return t
  }
  function fbo(z, ...list) {
    let f = gl.createFramebuffer()
    gl.bindFramebuffer(gl.FRAMEBUFFER, f)
    if (z) gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.DEPTH_ATTACHMENT, gl.TEXTURE_2D, z, 0)
    let ids = list.map((t, i) => {
      gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0 + i, gl.TEXTURE_2D, t, 0)
      return gl.COLOR_ATTACHMENT0 + i
    })
    gl.drawBuffers(ids.length ? ids : [gl.NONE])
    if (!ids.length) gl.readBuffer(gl.NONE)
    if (gl.checkFramebufferStatus(gl.FRAMEBUFFER) !== gl.FRAMEBUFFER_COMPLETE) throw Error('帧缓冲不可用')
    gl.bindFramebuffer(gl.FRAMEBUFFER, null)
    return f
  }
  function startGPU() {
    gl = canvas.getContext('webgl2', {
      alpha: false,
      antialias: false,
      preserveDrawingBuffer: false,
      powerPreference: 'default',
      depth: false,
    })
    if (!gl) throw Error('当前浏览器没有启用 WebGL 2')
    let noise = new Uint8Array(512 * 512)
    seed = 88
    for (let i = 0; i < noise.length; i++) noise[i] = random() * 255
    gpu = {
      base: compile(shVS, shFS),
      shade: compile(shVS, 'void main(){}'),
      occlusion: compile(shScreen, shAO),
      filterAO: compile(shScreen, shFilteredAO),
      blend: compile(shScreen, shFinal),
      buffer: gl.createBuffer(),
      vao: gl.createVertexArray(),
      noise: texture(512, 512, false, noise, true),
      shadow: texture(shadowSize, shadowSize, true),
      needsShadow: true,
    }
    gpu.shadowFB = fbo(gpu.shadow)
    gpu.sky = texture(shadowSize, shadowSize, true)
    gpu.skyFB = fbo(gpu.sky)
    gpu.profile = gl.createTexture()
    gl.bindTexture(gl.TEXTURE_2D, gpu.profile)
    for (let filter of [gl.TEXTURE_MIN_FILTER, gl.TEXTURE_MAG_FILTER]) gl.texParameteri(gl.TEXTURE_2D, filter, gl.NEAREST)
    gl.bindVertexArray(gpu.vao)
    gl.bindBuffer(gl.ARRAY_BUFFER, gpu.buffer)
    let i = 0
    for (let [n, len] of [3, 3, 3, 1, 2, 1].entries()) {
      gl.enableVertexAttribArray(n)
      gl.vertexAttribPointer(n, len, gl.FLOAT, false, 52, i * 4)
      i += len
    }
    gl.bindVertexArray(null)
  }
  function upload() {
    if (!gpu) startGPU()
    gl.bindBuffer(gl.ARRAY_BUFFER, gpu.buffer)
    gl.bufferData(gl.ARRAY_BUFFER, geo.subarray(0, vertexCount * 13), gl.STATIC_DRAW)
    gpu.needsShadow = true
  }
  function sizeTargets(W, H) {
    if (targets && targets.W === W && targets.H === H) return
    if (targets) {
      for (let n of ['z', 'img', 'normal', 'ao', 'filtered']) gl.deleteTexture(targets[n])
      for (let n of ['main', 'aoBuf', 'filteredBuf']) gl.deleteFramebuffer(targets[n])
    }
    let z = texture(W, H, true),
      img = texture(W, H),
      normal = texture(W, H),
      ao = texture(W, H, false, null, true),
      filtered = texture(W, H, false, null, true)
    targets = { W, H, z, img, normal, ao, filtered, main: fbo(z, img, normal), aoBuf: fbo(null, ao), filteredBuf: fbo(null, filtered) }
    canvas.width = W
    canvas.height = H
  }
  // 仅灯光或屏幕改变时，重绘受影响房间投影内的全部几何，仍保留前景遮挡。
  function lampRect(changed) {
    if (!model.roomBounds || !changed.length) return null
    const { W, H } = targets
    let x1 = W,
      y1 = H,
      x2 = 0,
      y2 = 0
    for (const n of changed) {
      const [x, y, z, X, Y, Z] = model.roomBounds[n]
      if (!Number.isFinite(x)) return null
      for (const a of [x, X])
        for (const b of [y, Y])
          for (const c of [z, Z]) {
            const [u, v] = screenPoint([a, b, c])
            const px = (u * W) / orbit.w,
              py = (1 - v / orbit.h) * H
            x1 = min(x1, px)
            x2 = max(x2, px)
            y1 = min(y1, py)
            y2 = max(y2, py)
          }
    }
    const l = max(0, Math.floor(x1) - 2),
      b = max(0, Math.floor(y1) - 2)
    return [l, b, max(0, min(W, Math.ceil(x2) + 2) - l), max(0, min(H, Math.ceil(y2) + 2) - b)]
  }
  function draw(fast = false) {
    if (disposed || !home?.rooms.length || !gpu || !gl || gl.isContextLost()) return
    let w = canvas.clientWidth,
      h = canvas.clientHeight
    if (!w || !h) return
    let density = fast
      ? min(1.02, Math.sqrt((lite ? 280000 : 525000) / (w * h))) * quality
      : min(lite ? 1.46 : 2.2, Math.sqrt((lite ? 900000 : 2390000) / (w * h)))
    let W = max(1, Math.round(w * density)),
      H = max(1, Math.round(h * density))
    orbit = orbitFor(w, h)
    if (fast && targets?.fw === w && targets?.fh === h && fastNow) {
      W = targets.W
      H = targets.H
    }
    sizeTargets(W, H)
    targets.fw = w
    targets.fh = h
    fastNow = fast
    let { z, img, normal, ao, main, aoBuf } = targets
    let { base, shade, occlusion, blend, shadowFB, shadow, noise, vao } = gpu
    let p,
      uniforms,
      U = (n) => (n in uniforms ? uniforms[n] : (uniforms[n] = gl.getUniformLocation(p, n))),
      I = (n, b) => gl.uniform1i(U(n), b),
      F = (n, v) => gl.uniform1f(U(n), v),
      V = (n, v) => gl.uniform3fv(U(n), v)
    let tex = (n, t, i) => {
      gl.activeTexture(gl.TEXTURE0 + i)
      gl.bindTexture(gl.TEXTURE_2D, t)
      I(n, i)
    }
    const changed = []
    if (profileDirty || pendingProfile) {
      gl.activeTexture(gl.TEXTURE5)
      gl.bindTexture(gl.TEXTURE_2D, gpu.profile)
      const data = profileDirty ? lightProfile(home, devices, !night) : pendingProfile
      const old = gpu.data
      if (!gpu.needsShadow && old?.length === data.length) {
        for (const room of home.rooms) {
          const start = room.zone * 48
          // 窗帘可投下跨房阴影，开合或挂载变化均需更新深度图。
          if (old[start + 4] !== data[start + 4] || old[start + 41] !== data[start + 41]) {
            gpu.needsShadow = true
            break
          }
          for (let k = start + 5; k < start + 41; k++) {
            if (old[k] !== data[k]) {
              changed.push(room.zone)
              break
            }
          }
        }
      }
      gpu.data = data
      pendingProfile = null
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA32F, 12, home.rooms.length + 1, 0, gl.RGBA, gl.FLOAT, data)
      profileDirty = false
    }
    let go = (buffer, pr, W, H) => {
      p = pr
      uniforms = locations.get(pr)
      gl.bindFramebuffer(gl.FRAMEBUFFER, buffer)
      gl.viewport(0, 0, W, H)
      gl.useProgram(p)
      V('eye', orbit.e)
      V('up', orbit.u)
      V('right', orbit.r)
      V('center', orbit.center)
      gl.uniform2f(U('viewport'), W, H)
      gl.uniform2f(U('shadowCenter'), x0, y0)
      F('depthScale', orbit.depth)
      F('span', orbit.span)
      F('shadowExtent', orbit.extent)
      F('day', night ? 0 : 1)
      F('pin', target?.number ?? 0)
      F('region', target?.zone ?? 0)
      tex('profile', gpu.profile, 5)
      I('fast', fast ? 1 : 0)
    }
    gl.enable(gl.DEPTH_TEST)
    gl.depthFunc(gl.LEQUAL)
    gl.bindVertexArray(vao)
    // 阴影与模型使用同一原点，平移镜头无需重绘两张深度图。
    if (gpu.needsShadow) {
      targets.aoView = null
      go(shadowFB, shade, shadowSize, shadowSize)
      gl.clear(gl.DEPTH_BUFFER_BIT)
      I('shadowPass', 1)
      gl.drawArrays(gl.TRIANGLES, 0, vertexCount)
      go(gpu.skyFB, shade, shadowSize, shadowSize)
      gl.clear(gl.DEPTH_BUFFER_BIT)
      I('verticalPass', 1)
      gl.drawArrays(gl.TRIANGLES, 0, vertexCount)
      I('verticalPass', 0)
      gpu.needsShadow = false
    }
    go(main, base, W, H)
    I('shadowPass', 0)
    tex('shadowTex', shadow, 0)
    tex('noiseTex', noise, 1)
    tex('skyTex', gpu.sky, 6)
    const aoView = fast ? null : [spin, elevation, zoom, ...aim, w, h].join('/')
    const mainView = [aoView, night, target?.number, target?.zone].join('/')
    const clip = aoView && aoView === targets.aoView && mainView === targets.mainView ? lampRect(changed) : null
    if (clip) {
      gl.enable(gl.SCISSOR_TEST)
      gl.scissor(...clip)
    }
    gl.clearColor(0.88, 0.82, 0.74, 1)
    gl.clear(gl.DEPTH_BUFFER_BIT | gl.COLOR_BUFFER_BIT)
    gl.drawArrays(gl.TRIANGLES, 0, vertexCount)
    gl.bindVertexArray(null)
    gl.disable(gl.DEPTH_TEST)
    if (clip) gl.disable(gl.SCISSOR_TEST)
    targets.mainView = mainView
    if (fast) targets.aoView = null
    if (!fast && targets.aoView !== aoView) {
      go(aoBuf, occlusion, W, H)
      tex('depthTex', z, 2)
      tex('normalTex', normal, 3)
      gl.drawArrays(gl.TRIANGLES, 0, 3)
      go(targets.filteredBuf, gpu.filterAO, W, H)
      tex('aoTex', ao, 4)
      tex('depthTex', z, 2)
      gl.drawArrays(gl.TRIANGLES, 0, 3)
      targets.aoView = aoView
    }
    go(null, blend, W, H)
    tex('aoTex', targets.filtered, 4)
    tex('img', img, 5)
    gl.drawArrays(gl.TRIANGLES, 0, 3)
    painted = true
    projectMarkers()
    if (!fast) onSettle({ spin, elevation, zoom, locked, night, aim: [...aim] })
  }
  function projectMarkers() {
    if (!painted || disposed || !home || !orbit) return
    let markers = []
    if (!target)
      for (let d of devices) {
        const room = home.rooms.find((r) => r.id === String(d.roomId))
        if (room) {
          let pt = devicePosition(room, d)
          pt[2] = min(pt[2], 0.87)
          markers.push({ id: d.id, point: screenPoint(pt) })
        }
      }
    onFrame({
      point: target?.precise ? screenPoint(target.xyz) : null,
      markers,
      w: orbit.w,
      h: orbit.h,
      spin,
      elevation,
      zoom,
      fast: fastNow,
    })
  }
  function zoneAt(x, y) {
    if (!targets || !painted) return 0
    let c = new Uint8Array(4)
    gl.bindFramebuffer(gl.READ_FRAMEBUFFER, targets.main)
    gl.readBuffer(gl.COLOR_ATTACHMENT1)
    gl.readPixels(
      clamp(Math.floor((x * targets.W) / orbit.w), 0, targets.W - 1),
      clamp(Math.floor((1 - y / orbit.h) * targets.H), 0, targets.H - 1),
      1,
      1,
      gl.RGBA,
      gl.UNSIGNED_BYTE,
      c,
    )
    gl.readBuffer(gl.COLOR_ATTACHMENT0)
    gl.bindFramebuffer(gl.READ_FRAMEBUFFER, null)
    return home.rooms[c[3] - 1]?.id || 0
  }

  let fastRequest = false,
    lastTime = 0,
    slowFrames = 0
  function repaint(fast = false) {
    if (disposed || !model) return
    fastRequest = fast
    clearTimeout(timer)
    if (fast) timer = setTimeout(() => repaint(), 162)
    if (frame) return
    frame = requestAnimationFrame((time) => {
      frame = 0
      if (disposed) return
      if (fastRequest && lastTime && time - lastTime > 40 && ++slowFrames === 4) {
        quality = 0.67
        fastNow = false
      }
      lastTime = fastRequest ? time : 0
      try {
        draw(fastRequest)
      } catch (e) {
        onError(e)
      }
    })
  }
  function reset() {
    spin = 0
    elevation = startEl
    zoom = 1
    aim = [0, 0]
    repaint()
  }
  function adjustZoom(factor, quick = false) {
    zoom = clamp(zoom * factor, 0.48, 5)
    repaint(quick)
  }
  function pan(origin, u, v) {
    if (!orbit) return
    const k = orbit.span / orbit.w,
      R = orbit.r,
      U = orbit.u
    aim = origin.map((x, i) => clamp(x + k * (-R[i] * u + U[i] * v), -max(dx, dy) * 0.65, max(dx, dy) * 0.65))
  }
  const pointers = new Map()
  let gesture
  function pinch() {
    const [a, b] = [...pointers.values()]
    return { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2, d: Math.max(Math.hypot(a.x - b.x, a.y - b.y), 1) }
  }
  const capture = (e) => {
    if (!canvas.hasPointerCapture(e.pointerId)) canvas.setPointerCapture(e.pointerId)
  }
  listen(canvas, 'pointerdown', (e) => {
    if (locked || !painted || e.button > 1) return
    pointers.set(e.pointerId, { x: e.clientX, y: e.clientY })
    if (pointers.size === 1)
      gesture = { x: e.clientX, y: e.clientY, spin, elevation, start: aim.slice(), pan: e.shiftKey || e.button === 1, move: false }
    else if (pointers.size === 2) gesture = { ...pinch(), two: true, move: true, z: zoom, start: aim.slice() }
  })
  listen(window, 'pointermove', (e) => {
    if (!gesture || !pointers.has(e.pointerId)) return
    pointers.set(e.pointerId, { x: e.clientX, y: e.clientY })
    if (gesture.two) {
      if (pointers.size === 2) {
        capture(e)
        let p = pinch()
        zoom = clamp((gesture.z * p.d) / gesture.d, 0.48, 5)
        pan(gesture.start, p.x - gesture.x, p.y - gesture.y)
        repaint(true)
      }
      return
    }
    const u = e.clientX - gesture.x,
      v = e.clientY - gesture.y
    if (!gesture.move && Math.hypot(u, v) < 5) return
    gesture.move = true
    capture(e)
    if (gesture.pan) pan(gesture.start, u, v)
    else {
      const view = rotatedView(gesture, u, v)
      spin = view.spin
      elevation = view.elevation
    }
    repaint(true)
  })
  function endPointer(e) {
    if (!pointers.delete(e.pointerId) || !gesture || pointers.size) return
    const g = gesture
    gesture = null
    if (!g.move && e.type === 'pointerup' && Math.hypot(e.clientX - g.x, e.clientY - g.y) < 5) {
      const b = canvas.getBoundingClientRect()
      if (e.clientX >= b.left && e.clientX < b.right && e.clientY >= b.top && e.clientY < b.bottom) {
        const id = zoneAt(e.clientX - b.left, e.clientY - b.top)
        if (id) onPick(id)
      }
    }
    if (g.move) repaint()
  }
  function interrupt() {
    pointers.clear()
    gesture = null
    if (fastNow) repaint()
  }
  listen(window, 'pointerup', endPointer)
  listen(window, 'pointercancel', endPointer)
  listen(canvas, 'lostpointercapture', endPointer)
  listen(window, 'blur', interrupt)
  listen(
    canvas,
    'wheel',
    (e) => {
      if (locked) return
      e.preventDefault()
      adjustZoom(Math.exp(clamp(-e.deltaY * 0.0018, -0.52, 0.52)), true)
    },
    { passive: false },
  )
  listen(canvas, 'keydown', (e) => {
    if (locked || e.isComposing || e.altKey || e.metaKey || e.ctrlKey) return
    let key = {
      ArrowLeft: 'left',
      ArrowRight: 'right',
      ArrowUp: 'tiltUp',
      ArrowDown: 'tiltDown',
      '+': 'in',
      '=': 'in',
      '-': 'out',
      Home: 'reset',
    }[e.key]
    if (key) {
      e.preventDefault()
      e.stopPropagation()
      action(key)
    }
  })
  listen(canvas, 'webglcontextlost', (e) => {
    e.preventDefault()
    interrupt()
    if (!disposed) onError(Error('SCENE_LOST'))
  })
  const resize = new ResizeObserver(() => repaint())
  resize.observe(canvas)

  function action(key) {
    if (key === 'day' || key === 'night') {
      night = key === 'night'
      profileDirty = true
      repaint()
      return
    }
    if (key === 'lock') {
      locked = !locked
      interrupt()
      repaint()
      return
    }
    if (locked) return
    switch (key) {
      case 'reset':
        reset()
        return
      case 'left':
        spin -= 30
        break
      case 'right':
        spin += 30
        break
      case 'tiltUp':
        elevation = clamp(elevation + 12, 24, 90)
        break
      case 'tiltDown':
        elevation = clamp(elevation - 12, 24, 90)
        break
      case 'flat':
        if (elevation > 88) {
          elevation = 48
          spin = 33
        } else {
          elevation = 90
          spin = 0
        }
        break
      case 'oblique':
        spin = 32
        elevation = 48
        break
      case 'in':
        adjustZoom(1.185)
        return
      case 'out':
        adjustZoom(0.845)
        return
    }
    repaint()
  }
  function syncDevices(data) {
    devices = data
    if (!home || disposed) return
    // 轮询只更新了时间戳、状态文案或非光源设备时，无需提交 GPU 绘制。
    pendingProfile = lightProfile(home, devices, !night)
    if (painted && !profileDirty && pendingProfile.every((v, i) => gpu.data[i] === v)) {
      pendingProfile = null
      projectMarkers()
      return
    }
    repaint()
  }
  function locate(point, move = true) {
    target = sceneLocation(home, point)
    if (move && !locked && target) {
      aim = [(target.xyz[0] - x0) * 0.68, (target.xyz[1] - y0) * 0.68]
      zoom = 1.46
      elevation = max(elevation, 58)
    }
    repaint()
  }
  function install(data) {
    model = data
    ;({ home, dx, dy, x0, y0, geo, vertexCount } = model)
    profileDirty = true
    pendingProfile = null
    target = null
    painted = false
    upload()
    repaint()
  }
  function dispose() {
    if (disposed) return
    disposed = true
    resize.disconnect()
    eventScope.abort()
    cancelAnimationFrame(frame)
    clearTimeout(timer)
    pointers.clear()
    if (gl && !gl.isContextLost()) {
      if (targets) {
        for (const k of ['z', 'img', 'normal', 'ao', 'filtered']) gl.deleteTexture(targets[k])
        for (const k of ['main', 'aoBuf', 'filteredBuf']) gl.deleteFramebuffer(targets[k])
      }
      if (gpu) {
        for (const k of ['base', 'shade', 'occlusion', 'filterAO', 'blend']) gl.deleteProgram(gpu[k])
        for (const k of ['shadowFB', 'skyFB']) gl.deleteFramebuffer(gpu[k])
        for (const k of ['noise', 'shadow', 'sky', 'profile']) gl.deleteTexture(gpu[k])
        gl.deleteBuffer(gpu.buffer)
        gl.deleteVertexArray(gpu.vao)
      }
      gl.getExtension('WEBGL_lose_context')?.loseContext()
    }
    gl = gpu = targets = model = home = geo = target = null
    devices = []
  }
  return {
    install,
    action,
    locate,
    dispose,
    syncDevices,
    projectMarkers,
    repaint: () => repaint(),
    model: () => model,
    view: () => ({ spin, elevation, zoom, aim: aim.slice(), night, locked }),
    restore: (v) => {
      if (!v) return
      ;({ spin, elevation, zoom, aim, night, locked } = v)
      profileDirty = true
      repaint()
    },
  }
}
