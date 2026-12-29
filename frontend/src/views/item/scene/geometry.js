// 局部三维网格。每个顶点依次存放位置、法线、颜色、材质、纹理坐标和对象编号。
// 几何只在楼层快照变化时重新生成，设备状态与镜头变化只更新着色器输入。
export function buildModel(home, lite = false) {
  const min = Math.min,
    max = Math.max,
    sin = Math.sin,
    cos = Math.cos,
    pi = Math.PI,
    tau = 2 * pi,
    rad = pi / 180,
    abs = Math.abs
  const sq = (v) => v * v,
    clamp = (x, a, b) => Math.max(a, Math.min(x, b)),
    dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2],
    sub = (a, b) => a.map((v, i) => v - b[i]),
    add = (a, b) => a.map((v, i) => v + b[i]),
    mul = (a, m) => a.map((v) => v * m),
    cross = ([x, y, z], [X, Y, Z]) => [y * Z - z * Y, z * X - x * Z, x * Y - y * X],
    normalize = (a) => mul(a, 1 / (Math.hypot(...a) || 1))
  let seed = 1,
    random = () => (seed = (seed * 16807) % 2147483647) / 2147483647,
    pick = (a) => a[Math.floor(random() * a.length)]
  let tag,
    shift = null,
    vertexCount = 0,
    groups = [],
    geo = new Float32Array(13 * 48000),
    dx,
    dy,
    x0,
    y0
  const swatch = {}
  const wood = 'b57a48',
    honey = 'cf9b66',
    light = 'e6bc8e',
    cream = 'fff6e6',
    dark = '362d25',
    gold = 'b3884c',
    wall = 'fff5e3',
    walnut = '895435'
  function rgb(c) {
    if (Array.isArray(c)) return c
    if (swatch[c]) return swatch[c]
    let n = parseInt(c.replace('#', ''), 16)
    return (swatch[c] = [(n >> 16) / 255, ((n >> 8) & 255) / 255, (n & 255) / 255])
  }
  function buffer() {
    if ((vertexCount + 3) * 13 <= geo.length) return
    if (geo.length >= 13 * 1536000) throw new RangeError('SCENE_COMPLEX')
    let n = new Float32Array(geo.length * 2)
    n.set(geo)
    geo = n
  }
  let furnitureID = 0,
    zone = 0
  function vertex(p, n, c, type, uv) {
    let i = vertexCount++ * 13,
      [x, y, z] = p,
      [X, Y, Z] = n
    if (shift) {
      let [u, v, a, b] = shift
      geo[i++] = u + x * a - y * b
      geo[i++] = v + x * b + y * a
      geo[i++] = z
      geo[i++] = X * a - Y * b
      geo[i++] = X * b + Y * a
      geo[i++] = Z
    } else {
      geo[i++] = x
      geo[i++] = y
      geo[i++] = z
      geo[i++] = X
      geo[i++] = Y
      geo[i++] = Z
    }
    geo[i++] = c[0]
    geo[i++] = c[1]
    geo[i++] = c[2]
    geo[i++] = type
    geo[i++] = uv[0]
    geo[i++] = uv[1]
    geo[i] = zone + 256 * furnitureID
  }
  function uvOf(p, n) {
    return abs(n[2]) > 0.58 ? [p[0], p[1]] : abs(n[1]) > abs(n[0]) ? [p[0], p[2]] : [p[1], p[2]]
  }
  function tri(a, b, c, col, m = 0, na = null, nb = null, nc = null, ua = null, ub = null, uc = null) {
    if (!na) {
      na = normalize(cross(sub(b, a), sub(c, a)))
      if (dot(na, na) < 0.5) return
    }
    if (!nb) nb = nc = na
    let color = rgb(col)
    buffer()
    if (groups.at(-1)?.name !== tag) groups.push({ name: tag, start: vertexCount })
    vertex(a, na, color, m, ua || uvOf(a, na))
    vertex(b, nb, color, m, ub || uvOf(b, nb))
    vertex(c, nc, color, m, uc || uvOf(c, nc))
  }
  function poly(p, c, m = 0) {
    for (let j = 2; j < p.length; j++) tri(p[0], p[j - 1], p[j], c, m)
  }
  function box(x, y, z, w, d, h, c, m = 0, t = c) {
    if (w <= 0 || d <= 0) return
    let X = x + w,
      Y = y + d,
      Z = z + h
    poly(
      [
        [x, y, Z],
        [X, y, Z],
        [X, Y, Z],
        [x, Y, Z],
      ],
      t,
      m,
    )
    if (h <= 0) return
    poly(
      [
        [x, y, z],
        [x, Y, z],
        [X, Y, z],
        [X, y, z],
      ],
      c,
      m,
    )
    poly(
      [
        [x, Y, z],
        [x, Y, Z],
        [X, Y, Z],
        [X, Y, z],
      ],
      c,
      m,
    )
    poly(
      [
        [X, y, z],
        [X, y, Z],
        [x, y, Z],
        [x, y, z],
      ],
      c,
      m,
    )
    poly(
      [
        [X, Y, z],
        [X, Y, Z],
        [X, y, Z],
        [X, y, z],
      ],
      c,
      m,
    )
    poly(
      [
        [x, y, z],
        [x, y, Z],
        [x, Y, Z],
        [x, Y, z],
      ],
      c,
      m,
    )
  }
  function at(x, y, a, fn) {
    let tmp = shift || [0, 0, 1, 0],
      old = shift,
      [X, Y, c, s] = tmp
    shift = [X + c * x - s * y, Y + s * x + c * y, c * cos(a) - s * sin(a), s * cos(a) + c * sin(a)]
    fn()
    shift = old
  }
  function grid(n, m, fn, c, mt = 0) {
    let last = []
    if (lite) {
      if (n > 8) n = Math.ceil(n * 0.48)
      if (m > 5) m = Math.ceil(m * 0.5)
    }
    for (let j = 0; j <= m; j++) {
      let row = []
      for (let i = 0; i <= n; i++) {
        let point = fn(i / n, j / m)
        if (!point[2]) point[2] = uvOf(point[0], point[1])
        row.push(point)
        if (i && j) {
          let A = last[i - 1],
            B = last[i],
            C = row[i],
            D = row[i - 1]
          tri(A[0], B[0], C[0], c, mt, A[1], B[1], C[1], A[2], B[2], C[2])
          tri(C[0], D[0], A[0], c, mt, C[1], D[1], A[1], C[2], D[2], A[2])
        }
      }
      last = row
    }
  }
  // Rounded stock with normals interpolated around the edges.
  function soft(x, y, z, w, d, h, c, r = 0.025, m = 1, N = 3) {
    if (lite) N = 1
    r = min(0.499 * min(w, d, h), r)
    if (r <= 0.0025) return box(x, y, z, w, d, h, c, m)
    let center = [x + w / 2, y + d / 2, z + h / 2],
      half = [w / 2, d / 2, h / 2],
      last = 2 * N + 1
    function coord(i, o) {
      let j = Math.round(i * last)
      return j <= N ? -half[o] + (r * j) / N : half[o] - (r * (last - j)) / N
    }
    for (let k = 0; k < 3; k++)
      for (let sign of [-1, 1]) {
        let u = (k + (sign > 0 ? 1 : 2)) % 3,
          v = (k + (sign > 0 ? 2 : 1)) % 3
        grid(
          last,
          last,
          (a, b) => {
            let q = [0, 0, 0]
            q[k] = half[k] * sign
            q[u] = coord(a, u)
            q[v] = coord(b, v)
            let base = q.map((t, i) => clamp(t, -half[i] + r, half[i] - r)),
              normal = normalize(sub(q, base)),
              p = add(center, add(base, mul(normal, r)))
            return [p, normal, k === 2 ? [p[0], p[1]] : k === 1 ? [p[0], p[2]] : [p[1], p[2]]]
          },
          c,
          m,
        )
      }
  }
  function rod(a, b, r, c, mat = 1, R = r, N = 9) {
    if (lite) N = Math.max(4, Math.ceil(N * 0.55))
    const axis = normalize(sub(b, a)),
      u = normalize(cross(axis, abs(axis[2]) > 0.88 ? [0, 1, 0] : [0, 0, 1])),
      v = cross(axis, u)
    let prev, q, p, dir, old
    for (let j = 0; j <= N; j++) {
      let t = (j / N) * tau
      dir = add(mul(u, cos(t)), mul(v, sin(t)))
      p = add(a, mul(dir, r))
      q = add(b, mul(dir, R))
      if (j) {
        let [P, Q] = prev
        tri(P, p, q, c, mat, old, dir, dir)
        tri(q, Q, P, c, mat, dir, old, old)
        tri(a, p, P, c, mat, mul(axis, -1))
        tri(b, Q, q, c, mat, axis)
      }
      old = dir
      prev = [p, q]
    }
  }
  function disc(x, y, z, r, h, c, m = 1, top = r, N = 24) {
    rod([x, y, z], [x, y, z + h], r, c, m, top, N)
  }
  function ellipse(x, y, z, w, d, h, c, mat = 1, N = 44) {
    let ring = (t, off) => [x + (w * cos(t)) / 2, y + (d * sin(t)) / 2, z + off]
    for (let j = 0; j < N; j++) {
      let a = (j * tau) / N,
        b = ((j + 1) * tau) / N
      let A = ring(a, 0),
        B = ring(b, 0),
        C = ring(b, h),
        D = ring(a, h)
      poly([A, B, C, D], c, mat)
      tri([x, y, z + h], D, C, c, mat)
      tri([x, y, z], B, A, c, mat)
    }
  }
  function cushion(x, y, z, w, d, h, c, angle = 0, ex = 0.39, roll = 0, loom = 2, wrinkle = 0.009, segments = 28) {
    let pow = (t) => Math.sign(t) * Math.pow(abs(t), ex),
      scale = [0.5 * w, 0.5 * d, 0.5 * h],
      co = cos(angle),
      si = sin(angle),
      cr = cos(roll),
      sr = sin(roll)
    function warp([u, v, s]) {
      let b = v * cr - s * sr,
        t = v * sr + s * cr
      return [u * co - b * si, u * si + b * co, t]
    }
    grid(
      segments,
      14,
      (a, b) => {
        let A = a * tau,
          B = (b - 0.5) * pi,
          t = cos(B)
        let rn = [t * cos(A), t * sin(A), sin(B)],
          p = rn.map(pow),
          q = mul(p, 1)
        let wrinkle1 =
          wrinkle *
          (0.65 * sin(17 * p[0] + 2 * p[1]) + 0.45 * sin(42 * p[0] + 4 * p[1]) + sin(37 * p[1] + 2 * p[0]) * 0.25) *
          (0.25 + 0.75 * abs(p[1]))
        let normal = normalize(rn.map((s, i) => (Math.sign(s) * Math.pow(abs(s), 2 - ex)) / scale[i]))
        let po = add(
          p.map((v, i) => v * scale[i]),
          mul(normal, wrinkle1),
        )
        let n = normalize(add(normal, [wrinkle * 3 * sin(38 * q[0] + 6 * q[1]), wrinkle * 4 * sin(q[1] * 28 + 8 * q[0]), 0]))
        return [add([x, y, z], warp(po)), warp(n), [po[0], po[1] + po[2] * 0.32]]
      },
      c,
      loom,
    )
  }
  function pot(x, y, z, r) {
    disc(x, y, z, r * 0.78, 0.95 * r, 'c29c78', 3, r, 18)
    disc(x, y, z + 0.9 * r, r, 0.107 * r, 'e9d8bd', 3, r * 0.99, 18)
    disc(x, y, z + r * 1.01, 0.88 * r, 0.01, '60422f', 3, 0.88 * r, 18)
  }
  function plant(x, y, z, r, n = 22, palm = false) {
    if (lite) n = Math.ceil(n * 0.45)
    pot(x, y, z, r * 0.79)
    for (let j = 0; j < n; j++) {
      let a = j * 2.399 + random() * 0.09,
        length = r * (0.52 + 1.23 * random()),
        height = r * (1.1 + 1.04 * random()) + (palm ? 0.7 * r : 0),
        width = r * (palm ? 0.098 : 0.17 + 0.19 * random()),
        start = [x + 0.11 * r * cos(a), y + 0.11 * r * sin(a), z + 0.78 * r]
      let c = pick(['608041', '416634', '748943', '8a994b', '5b7533', '344f21', '48622f'])
      let u = [cos(a), sin(a), 0],
        v = [-sin(a), cos(a), 0],
        up = [0, 0, 1],
        lean = sin(a * 17) * 0.4
      let bend = palm ? 2.16 + random() * 0.43 : 1.14 + random() * 1.08
      grid(
        2,
        7,
        (d, t) => {
          let m = 2 * d - 1,
            f = Math.abs(sin(t * pi)) ** 0.61,
            dx = length * (0.19 * t + 0.81 * t * t),
            dz = height * sin(t * bend),
            w = width * m * f
          let dist = add(add(mul(u, dx), mul(v, w)), mul(up, dz + abs(m) * f * r * 0.095 + w * lean))
          let N = normalize(
            add(add(mul(u, -height * bend * cos(t * bend)), mul(up, length * (0.19 + 1.62 * t))), mul(v, length * (lean + 0.69 * m))),
          )
          return [add(start, dist), N, [d, t]]
        },
        c,
        7,
      )
    }
  }
  function vase(x, y, z, r) {
    disc(x, y, z, 0.48 * r, 0.75 * r, 'e8d1b3', 3, 0.68 * r)
    disc(x, y, z + 0.745 * r, 0.68 * r, 0.62 * r, 'e8d1b3', 3, 0.29 * r)
    for (let j = 0; j < 15; j++) {
      let a = j * 2.4,
        l = r * (1.2 * random() + 0.21),
        Z = z + r * (2 + random() * 1.45),
        X = x + l * cos(a),
        Y = y + l * sin(a)
      rod([x, y, z + 1.27 * r], [X, Y, Z], 0.004, '627337', 0, 0.003, 4)
      for (let t = 0; t < 3; t++) {
        let b = a + t * 2.3,
          h = Z - t * r * 0.34
        tri(
          [X, Y, h],
          [X + r * 0.5 * cos(b - 0.4), Y + r * 0.5 * sin(b - 0.4), h + 0.025],
          [X + r * 0.87 * cos(b), Y + r * 0.87 * sin(b), h + 0.04],
          pick(['788949', '526b34', '476436']),
          7,
        )
      }
    }
  }
  function book(x, y, z, w, d, c, r = 0.075) {
    at(x, y, r, () => {
      box(-w / 2, -d / 2, z, w, d, 0.039, c)
      box(-w / 2 + 0.006, -d / 2 + 0.005, z + 0.006, w - 0.012, d - 0.003, 0.026, 'f6ecda')
      box(-w / 2 + 0.01, -d / 2 + 0.01, z + 0.04, w - 0.02, d - 0.02, 0.001, c)
      box(-w / 2 + 0.012, -d / 2 + 0.006, z + 0.041, 0.007, d - 0.012, 0.001, 'd1ae80')
      for (let j = 0; j < 3; j++) box(-w * 0.27, -d * 0.224 + j * 0.013, z + 0.041, w * (j === 2 ? 0.23 : 0.39), 0.006, 0.002, 'b39877')
    })
  }
  function books(x, y, z) {
    book(x, y, z, 0.24, 0.185, '805949')
    book(x + 0.011, y, z + 0.042, 0.21, 0.157, 'eee3c9', -0.04)
  }
  function lamp(x, y, z, s = 1) {
    disc(x, y, z, 0.105 * s, 0.032 * s, gold, 9)
    disc(x, y, z, 0.015 * s, 0.21 * s, 'b68c46', 9)
    disc(x, y, z + 0.13 * s, 0.145 * s, 0.173 * s, 'ffdfa6', 11, 0.103 * s, 32)
    disc(x, y, z + 0.304 * s, 0.091 * s, 0.002, 'ffeecc', 11, 0.091 * s, 32)
  }

  function chair(x, y, z, rot, study = false) {
    at(x, y, rot, () => {
      for (let a of [-1, 1])
        for (let b of [-1, 1]) rod([a * 0.195, b * 0.187, 0.026], [a * 0.163, b * 0.158, 0.477], 0.019, wood, 1, 0.026, 8)
      soft(-0.221, -0.22, 0.418, 0.442, 0.44, 0.066, honey, 0.03, 1, 2)
      cushion(0, -0.01, 0.5, 0.416, 0.401, 0.071, study ? 'a5a18a' : 'd2ac7a', 0, 0.52, 0, 2, 0.002, 16)
      for (let i of [-1, 1]) rod([i * 0.18, 0.164, 0.466], [i * 0.183, 0.231, 0.847], 0.018, wood)
      for (let j = 0; j < 14; j++) {
        let a = (j / 14) * 2.7 - 1.35,
          b = ((j + 1) / 14) * 2.7 - 1.35
        let v = (a, h, d) => [sin(a) * d, 0.1 + 0.145 * cos(a), h + 0.011 * cos(a)]
        for (let k = 0; k < 2; k++) {
          let x1 = k ? 0.766 : 0.803,
            x2 = k ? 0.834 : 0.856
          const c = study ? '9e7148' : honey
          let O = [sin(a) * 0.215, 0.107 + cos(a) * 0.16, x2],
            P = [sin(b) * 0.215, 0.107 + cos(b) * 0.16, x2]
          poly([v(a, x1, 0.19), v(b, x1, 0.19), v(b, x2, 0.19), v(a, x2, 0.19)], c, 1)
          poly([v(a, x2, 0.19), v(b, x2, 0.19), P, O], c, 1)
          poly([O, P, v(b, x1, 0.215), v(a, x1, 0.215)], wood, 1)
        }
      }
    })
  }
  function dinner() {
    for (let a of [-1, 1]) for (let b of [-1, 1]) rod([a * 0.765, b * 0.336, 0.016], [a * 0.72, b * 0.312, 0.742], 0.035, wood, 1, 0.051)
    soft(-0.88, -0.44, 0.701, 1.76, 0.88, 0.089, 'b47e4e', 0.04, 1, 3)
    for (let i of [-0.56, 0, 0.56])
      for (let j of [-1, 1]) {
        chair(i, j * 0.552, 0, j > 0 ? 0 : pi)
        if (i) {
          let a = i * 0.83,
            b = j * 0.206
          disc(a, b, 0.791, 0.162, 0.009, 'd6b479', 8)
          disc(a, b, 0.8, 0.102, 0.018, 'f9f0e2', 3, 0.123)
          disc(a, b, 0.819, 0.106, 0.002, 'e9d8bd', 3)
          rod([a + 0.163, b - 0.071, 0.814], [a + 0.163, b + 0.063, 0.814], 0.008, 'd6ae6e', 9, 0.008)
        }
      }
    vase(0, 0, 0.794, 0.099)
  }
  function cupboard(x, y, z, w, d, h, n, style) {
    soft(x, y, z, w, d, h, wood, 0.018, 1, 2)
    for (let i = 0; i < n; i++) {
      let X = x + (w * i) / n
      soft(X + 0.009, y + d - 0.004, z + 0.012, w / n - 0.018, 0.024, h - 0.024, i % 2 ? 'c28a57' : 'c8915f', 0.009, 1, 1)
      if (style === 'slats')
        for (let j = 0; j < 11; j++) box(X + 0.018 + ((w / n - 0.04) * j) / 11, y + d + 0.02, z + 0.032, 0.016, 0.009, h - 0.064, wood, 1)
      if (style !== 'slats') box(X + (w / n) * 0.48, y + d + 0.019, z + h * 0.77, 0.107, 0.026, 0.014, '775736', 9)
    }
    box(x - 0.008, y - 0.004, z + h, w + 0.016, d + 0.034, 0.023, honey, 1)
  }
  function couch() {
    for (let x of [-1.12, 1.12]) for (let y of [-0.35, 0.35]) disc(x, y, 0.031, 0.042, 0.137, wood, 1, 0.053, 12)
    soft(-1.297, -0.448, 0.135, 2.594, 0.906, 0.248, 'ddc5a0', 0.088, 2, 3)
    soft(-1.277, 0.237, 0.25, 2.554, 0.223, 0.585, 'e4d7b8', 0.092, 2, 3)
    for (let x of [-1.177, 1.177]) cushion(x, 0.001, 0.475, 0.236, 0.939, 0.477, 'f4e3c2', 0, 0.29, 0, 2, 0.004)
    for (let i of [-1, 0, 1]) {
      cushion(i * 0.714, -0.134, 0.413, 0.72, 0.707, 0.202, 'fff2da', 0, 0.275, 0, 2, 0.005)
      cushion(i * 0.711, 0.211, 0.671, 0.723, 0.262, 0.527, 'f6e5c4', 0, 0.36, -0.141, 2, 0.006)
    }
    cushion(0.767, -0.024, 0.689, 0.449, 0.197, 0.444, 'cd7957', 0.18, 0.53, -0.23, 2, 0.014)
    cushion(-0.764, -0.054, 0.709, 0.44, 0.219, 0.46, '899974', -0.24, 0.51, -0.22, 2, 0.012)
  }
  function leatherChair() {
    for (let x of [-0.316, 0.316]) for (let y of [-0.252, 0.251]) rod([x, y, 0.013], [x * 0.88, y * 0.91, 0.276], 0.023, walnut, 1, 0.037)
    cushion(0, -0.008, 0.315, 0.812, 0.78, 0.228, 'ae6241', 0, 0.46, 0, 4, 0.004)
    cushion(0, -0.307, 0.594, 0.818, 0.196, 0.68, 'be724d', 0, 0.42, 0.12, 4, 0.004)
    for (let x of [-0.329, 0.329]) cushion(x, -0.01, 0.54, 0.161, 0.746, 0.346, 'bd7048', 0, 0.46, 0, 4, 0.004)
    cushion(0, 0.068, 0.436, 0.553, 0.618, 0.161, 'db8856', 0, 0.37, 0, 4, 0.005)
    cushion(0, -0.188, 0.66, 0.541, 0.134, 0.452, 'd98152', 0, 0.44, 0.107, 4, 0.003)
    {
      grid(
        22,
        9,
        (u, v) => {
          let x = 0.118 + u * 0.375,
            y = -0.016 + v * 0.356,
            h = 0.539 + 0.209 * Math.exp(-sq((u - 0.54) * 3.24)) - 0.182 * u ** 9 + 0.011 * cos(v * 27 + u)
          return [[x, y, h], normalize([(u - 0.5) * 2, sin(27 * v) * 0.4, 1]), [u * 0.3, v * 0.3]]
        },
        'e2c99e',
        8,
      )
    }
  }
  function bed() {
    soft(-0.945, -1.055, 0.111, 1.89, 2.086, 0.278, wood, 0.045, 1, 3)
    soft(-0.959, -1.075, 0.061, 1.918, 0.078, 0.953, 'a56d46', 0.036, 1, 3)
    cushion(0, 0.048, 0.464, 1.868, 1.975, 0.287, cream, 0, 0.25, 0, 2, 0.008)
    for (let i of [-1, 1]) {
      cushion(i * 0.435, -0.707, 0.702, 0.877, 0.513, 0.206, 'fff9e8', 0.025 * i, 0.52, -0.1, 2, 0.016)
      cushion(i * 0.435, -0.907, 0.693, 0.869, 0.253, 0.196, 'f8ebd4', 0.025 * i, 0.44, -0.15, 2, 0.008)
    }
    grid(
      76,
      46,
      (u, v) => {
        let w = 2 * u - 1,
          x = w * 0.986,
          y = v * 1.516 - 0.406
        let h =
          0.669 -
          0.186 * Math.pow(abs(w), 26) -
          0.179 * v ** 30 +
          0.011 * cos(9 * u + 3 * v) +
          0.006 * sin(45 * u - 5 * v) +
          0.009 * cos(16 * v + 9 * u)
        let N = normalize([3 * w ** 25 + 0.087 * sin(46 * u - 3 * v), 3 * v ** 29 + 0.043 * sin(y * 13), 1])
        return [[x, y, h], N, [x, y]]
      },
      '96a58d',
      2,
    )
    cushion(0, -0.284, 0.702, 1.945, 0.251, 0.068, 'a8b598', 0, 0.34, 0, 2, 0.012, 54)
    grid(
      70,
      16,
      (u, v) => {
        let w = 2 * u - 1,
          x = w * 0.969,
          y = 0.582 + v * 0.365 + 0.012 * sin(14 * u)
        let h = 0.719 - 0.155 * Math.pow(abs(w), 24) + 0.009 * cos(55 * u + v) + 0.006 * cos(123 * u - 2 * v) + 0.006 * sin(v * 13)
        return [[x, y, h], normalize([2 * w ** 23 + 0.088 * sin(55 * u + v), 0.017, 1]), [x, y]]
      },
      'ecdab9',
      8,
    )
    for (let j = 0; j < 61; j++) {
      let t = (j / 60) * 1.862 - 0.931,
        s = 0.714 - 0.123 * (t / 0.952) ** 20 + 0.01 * sin(j * 2.1)
      rod([t, 0.932, s], [t + 0.014 * cos(j), 0.995 + random() * 0.029, s - 0.026], 0.004, 'f3debc', 8, 0.004, 4)
    }
  }
  function kitchen() {
    cupboard(-1.29, -0.29, 0.069, 2.58, 0.569, 0.785, 6, 'plain')
    soft(-1.302, -0.302, 0.868, 2.604, 0.611, 0.052, 'f2e7d4', 0.012, 6, 2)
    soft(-1.116, -0.219, 0.92, 0.674, 0.464, 0.018, '212225', 0.008, 9, 2)
    for (let x of [-0.937, -0.622]) {
      disc(x, 0.007, 0.938, 0.132, 0.007, 'a8a39c', 9)
      disc(x, 0.007, 0.946, 0.127, 0.006, '302a26', 9)
    }
    soft(0.151, -0.2, 0.92, 0.624, 0.437, 0.028, 'b8b2a7', 0.013, 9, 2)
    soft(0.192, -0.168, 0.949, 0.54, 0.369, 0.017, '938a79', 0.008, 9, 1)
    disc(0.466, 0.016, 0.966, 0.039, 0.006, '675944', 9)
    rod([0.462, -0.232, 0.92], [0.462, -0.232, 1.122], 0.015, 'b9b3a5', 9)
    for (let i = 0; i < 10; i++) {
      let p = (a) => [0.462, -0.148 - 0.085 * cos(a), 1.122 + 0.085 * sin(a)]
      rod(p((i * pi) / 10), p(((i + 1) * pi) / 10), 0.014, 'c0b9ab', 9, 0.014, 6)
    }
    plant(1.026, 0.028, 0.921, 0.136, 15)
  }
  function desk() {
    soft(-0.874, -0.345, 0.721, 1.748, 0.698, 0.064, 'c29365', 0.021, 1, 2)
    for (let x of [-0.766, 0.766]) for (let y of [-0.281, 0.281]) rod([x, y, 0.02], [x * 0.98, y * 0.91, 0.74], 0.03, wood, 1, 0.041)
    chair(0.03, 0.551, 0, 0, true)
    books(-0.63, -0.03, 0.788)
    soft(-0.215, -0.089, 0.789, 0.43, 0.3, 0.02, 'dfd6bf', 0.009, 9, 2)
    box(-0.177, -0.06, 0.81, 0.354, 0.152, 0.004, '85796b', 9)
    for (let j = 0; j < 6; j++)
      for (let i = 0; i < 11; i++) box(-0.17 + i * 0.031, -0.052 + j * 0.023, 0.815, 0.027, 0.018, 0.002, 'b5ad9b', 9)
    box(-0.215, -0.087, 0.804, 0.43, 0.019, 0.242, dark, 9)
    box(-0.197, -0.064, 0.821, 0.394, 0.006, 0.216, '63706d', 13)
    disc(0.492, -0.145, 0.791, 0.103, 0.02, wood, 9)
    rod([0.49, -0.145, 0.808], [0.49, -0.145, 1.131], 0.009, gold, 9)
    rod([0.49, -0.145, 1.13], [0.257, -0.116, 1.193], 0.014, gold, 9)
    disc(0.26, -0.116, 1.102, 0.092, 0.093, 'b0854c', 9, 0.05)
    disc(0.26, -0.115, 1.093, 0.082, 0.01, 'ffd997', 11)
    plant(0.666, 0.12, 0.79, 0.119, 14)
  }
  function bookcase() {
    box(0.147, -0.843, 0.025, 0.039, 1.686, 1.433, walnut, 1)
    for (let i = 0; i < 5; i++) {
      let z = 0.04 + i * 0.354
      box(-0.19, -0.85, z, 0.38, 1.705, 0.045, honey, 1)
      if (i < 4)
        for (let j = 0; j < 19; j++) {
          let c = pick(['824334', 'b98560', '6f7a58', 'd3ba8c', '776244', 'efdbb1', '67665c', 'ad8075', 'c1cba4', '785148'])
          let y = -0.771 + j * 0.08,
            h = 0.18 + 0.118 * random(),
            x = -0.169 + random() * 0.059
          if ((j + 3 * i) % 9 === 0) continue
          box(x, y, z + 0.05, 0.231, 0.072, h, c, 2)
          box(x + 0.015, y + 0.009, z + 0.05 + h, 0.205, 0.05, 0.002, cream)
          box(x - 0.001, y, z + 0.05 + h * 0.79, 0.008, 0.072, 0.012, 'dfb682', 9)
        }
    }
    for (let y of [-0.85, 0.813]) box(-0.189, y, 0, 0.38, 0.04, 1.496, wood, 1)
    plant(-0.015, 0.522, 1.505, 0.136, 16)
    books(-0.012, -0.482, 1.506)
  }
  function furniture(f) {
    let a = f.d * rad
    shift = null
    tag = 'Object ' + f.number
    furnitureID = f.number
    const start = vertexCount
    if (vertexCount > 720000) {
      box(-0.45, -0.3, 0, 0.9, 0.6, 0.78, 'c5976e', 1)
    } else
      switch (f.k) {
        case '绿植':
          plant(0, 0, 0.006, 0.22, 34, true)
          break
        case '厨房台面':
        case '橱柜':
          kitchen()
          break
        case '餐桌':
          dinner()
          break
        case '床':
        case '双人床':
          bed()
          break
        case '床头柜':
          cupboard(-0.228, -0.21, 0.074, 0.456, 0.407, 0.412, 1)
          lamp(0, 0, 0.507, 0.98)
          break
        case '书架':
        case '书柜':
          at(0, 0, -pi / 2, bookcase)
          break
        case '衣柜':
          at(0, 0, 0, () => {
            cupboard(-1.116, -0.29, 0.033, 2.232, 0.568, 1.49, 5)
            for (let i = 0; i < 5; i++) {
              let x = -1.108 + 0.445 * i
              box(x, -0.29, 1.538, 0.438, 0.594, 0.016, i % 2 ? 'c09469' : 'c79666', 1)
              box(x + 0.175, 0.197, 1.554, 0.086, 0.01, 0.004, walnut, 9)
            }
          })
          break
        case '沙发':
          couch()
          break
        case '茶几':
          ellipse(0, 0, 0.041, 0.832, 0.424, 0.282, wood)
          ellipse(0, 0, 0.316, 1.101, 0.561, 0.074, 'c68a56')
          book(-0.199, -0.012, 0.392, 0.237, 0.18, 'f2e0c3')
          vase(0.226, 0.004, 0.39, 0.079)
          break
        case '电视柜':
          cupboard(-1.066, -0.166, 0.061, 2.136, 0.302, 0.408, 5, 'slats')
          box(-0.297, -0.071, 0.493, 0.594, 0.159, 0.024, dark, 9)
          box(-0.071, -0.034, 0.514, 0.142, 0.054, 0.091, dark, 9)
          soft(-0.629, -0.043, 0.567, 1.258, 0.049, 0.708, '251f1e', 0.011, 9, 2)
          box(-0.608, 0.007, 0.592, 1.216, 0.006, 0.661, '211d1e', 12)
          plant(-0.846, -0.028, 0.493, 0.132, 13)
          disc(0.79, 0.006, 0.494, 0.119, 0.059, cream, 6)
          break
        case '柜子':
        case '边柜':
          cupboard(-0.653, -0.199, 0.035, 1.306, 0.372, 0.761, 3, 'slats')
          plant(0.408, 0.013, 0.82, 0.127, 16)
          books(-0.407, 0.012, 0.82)
          disc(0.019, 0.006, 0.823, 0.109, 0.064, 'ece0c8', 6, 0.121, 20)
          disc(0.019, 0.006, 0.887, 0.099, 0.003, 'b19a79', 1)
          break
        case '书桌':
          desk()
          break
        case '单椅':
          leatherChair()
          break
        case '地毯':
          soft(-0.94, -0.59, 0.002, 1.88, 1.18, 0.019, 'd1ac8b', 0.009, 8, 2)
          box(-0.9, -0.55, 0.02, 1.8, 1.1, 0.008, 'e5d6c1', 8)
          break
        case '冰箱':
          soft(-0.35, -0.35, 0.03, 0.7, 0.68, 1.71, 'adaaa1', 0.028, 9, 3)
          for (let [z, h] of [
            [0.065, 0.51],
            [0.58, 1.16],
          ]) {
            soft(-0.35, 0.305, z, 0.7, 0.058, h, 'd0cfca', 0.021, 9, 2)
            box(-0.31, 0.353, z + 0.07, 0.019, 0.018, h * 0.52, '676259', 9)
          }
          box(0.038, 0.365, 1.32, 0.19, 0.004, 0.09, dark, 9)
          break
        case '椅子':
          chair(0, 0, 0, 0)
          break
        default:
          soft(-0.45, -0.3, 0.01, 0.9, 0.6, 0.71, 'cfad89', 0.035, 1, 3)
      }
    // 在局部空间精确量取模型外框，再按实际家具长宽缩放及绕中心旋转。法线使用逆转置变换。
    let l = Infinity,
      b = Infinity,
      r = -Infinity,
      t = -Infinity,
      top = 0
    for (let k = start * 13; k < vertexCount * 13; k += 13) {
      l = min(l, geo[k])
      b = min(b, geo[k + 1])
      r = max(r, geo[k])
      t = max(t, geo[k + 1])
      top = max(top, geo[k + 2])
    }
    let swap = f.d % 180 !== 0,
      sx = (swap ? f.h : f.w) / (r - l),
      sy = (swap ? f.w : f.h) / (t - b)
    let c = cos(a),
      s = sin(a)
    for (let k = start * 13; k < vertexCount * 13; k += 13) {
      let X = (geo[k] - (l + r) * 0.5) * sx,
        Y = (geo[k + 1] - (t + b) * 0.5) * sy
      geo[k] = f.x + X * c - Y * s
      geo[k + 1] = f.y + X * s + Y * c
      let x = geo[k + 3] / sx,
        y = geo[k + 4] / sy,
        z = geo[k + 5],
        q = 1 / (Math.hypot(x, y, z) || 1)
      geo[k + 3] = (x * c - y * s) * q
      geo[k + 4] = (x * s + y * c) * q
      geo[k + 5] = z * q
    }
    f.top = top
    furnitureID = 0
    shift = null
  }

  vertexCount = 0
  groups = []
  shift = null
  seed = 1117
  zone = 0
  furnitureID = 0
  let rs = home.rooms
  if (!rs.length) throw Error('SCENE_EMPTY')
  const segments = [],
    doors = [],
    X = [],
    Y = [],
    dedup = new Set()
  const bounds = (p) => {
    let xs = p.map((a) => a[0]),
      ys = p.map((a) => a[1])
    return [Math.min(...xs), Math.min(...ys), Math.max(...xs), Math.max(...ys)]
  }
  for (let r of rs) {
    zone = r.zone
    tag = 'Floor ' + zone
    const p = r.p
    let [x, y, R, T] = bounds(p)
    X.push(x, R)
    Y.push(y, T)
    for (const entry of r.openings) doors.push({ ...entry, r })
    let cuts = new Set(p.map((m) => m[1])),
      tile = r.c === 'tile' || r.c === 'stone',
      plank = r.c === 'wood' || r.c === 'walnut'
    let cutsY = [...cuts].sort((a, b) => a - b)
    let edges = p.map((v, i) => [v, p[(i + 1) % p.length]])
    for (let [a, b] of edges) segments.push({ a, b, r })
    for (let j = 1; j < cutsY.length; j++) {
      let l = cutsY[j - 1],
        h = cutsY[j],
        m = (l + h) * 0.5
      let f = edges
        .filter(([a, b]) => a[1] <= m != b[1] <= m)
        .map(
          ([a, b]) =>
            (v) =>
              a[0] + ((b[0] - a[0]) * (v - a[1])) / (b[1] - a[1]),
        )
        .sort((a, b) => a(m) - b(m))
      for (let i = 0; i + 1 < f.length; i += 2) {
        let a = f[i],
          b = f[i + 1]
        let strip = [
          [a(l), l, 0],
          [b(l), l, 0],
          [b(h), h, 0],
          [a(h), h, 0],
        ]
        poly(strip, r.color, plank ? 5 : tile ? 6 : 3)
        poly(
          strip
            .slice()
            .reverse()
            .map(([x, y]) => [x, y, -0.217]),
          'bd9a7a',
          1,
        )
      }
    }
  }
  x0 = (min(...X) + max(...X)) * 0.5
  y0 = (min(...Y) + max(...Y)) * 0.5
  dx = max(...X) - min(...X)
  dy = max(...Y) - min(...Y)
  const endpoints = segments.flatMap((v) => [v.a, v.b]).concat(doors.flatMap((v) => [v.p, v.q]))
  const eps = 1e-6,
    key = (p) => p.map((v) => Math.round(v * 1e5)).join(',')
  for (let { a, b, r } of segments) {
    zone = r.zone
    let lx = b[0] - a[0],
      ly = b[1] - a[1],
      L = Math.hypot(lx, ly)
    if (L < eps) continue
    let c = lx / L,
      s = ly / L
    const same = (p) => Math.abs((p[0] - a[0]) * s - (p[1] - a[1]) * c) < eps
    const val = (p) => (p[0] - a[0]) * c + (p[1] - a[1]) * s,
      back = (t) => [a[0] + t * c, a[1] + t * s]
    let cuts = endpoints
      .filter(same)
      .map(val)
      .filter((v) => v >= -eps && v <= L + eps)
      .sort((a, b) => a - b)
    for (let j = 1; j < cuts.length; j++) {
      let u = cuts[j - 1],
        v = cuts[j],
        l = v - u
      if (l < eps) continue
      let k0 = [key(back(u)), key(back(v))].sort().join('/')
      if (dedup.has(k0)) continue
      dedup.add(k0)
      let opening = doors.find((d) => same(d.p) && same(d.q) && (val(d.p) - (u + v) * 0.5) * (val(d.q) - (u + v) * 0.5) < 0)
      const high = opening?.type === 'window'
      tag = (high ? 'Window ' : opening ? 'Opening ' : 'Wall ') + zone
      shift = [...back(u), c, s]
      box(-0.006, -0.084, -0.217, l + 0.012, 0.168, 0.218, 'dac1a3', 3)
      const cut = r.h * 0.362
      if (!opening) {
        box(-0.081, -0.084, 0, l + 0.162, 0.168, cut, 'f6efdf', 3)
        for (let i of [-0.09, 0.075]) box(-0.01, i, 0, l + 0.02, 0.015, 0.082, 'ddc6a9', 1)
      } else if (!opening.drawn) {
        opening.drawn = true
        const { p, q, type, width, height, sill, swing } = opening
        const a = (q[0] - p[0]) / width,
          b = (q[1] - p[1]) / width
        shift = [...p, a, b]
        zone = opening.r.zone
        const h = height * 0.36
        if (high) {
          let z = sill * 0.36
          box(0, -0.084, 0, width, 0.168, z, wall, 3)
          box(0, -0.114, z, width, 0.228, 0.039, light, 1)
          box(0, -0.014, z + 0.036, width, 0.028, h, 'acd0dc', 10)
          for (let x of [0.007, width * 0.5 - 0.014, width - 0.037]) box(x, -0.047, z + 0.03, 0.032, 0.094, h, wood, 1)
          for (let off of [0.024, h + 0.009]) box(0, -0.048, z + off, width, 0.096, 0.033, 'b08b61', 1)
          tag = 'Curtain ' + zone
          const clockwise =
            opening.r.p.reduce((v, [x, y], i) => {
              let [X, Y] = opening.r.p[(i + 1) % opening.r.p.length]
              return v + x * Y - y * X
            }, 0) > 0
              ? 1
              : -1
          for (let side of [-1, 1])
            grid(
              40,
              5,
              (t, y) => {
                let phase = t * 24 * pi,
                  x = width * (0.5 + side * (0.5 - 0.49 * t)),
                  v = side * width * 0.405 * t
                return [
                  [x, (0.136 + 0.031 * cos(phase)) * clockwise, 0.035 + y * (z + h) + 0.008 * sin(phase * 0.5)],
                  normalize([side * sin(phase) * 1.62, clockwise, 0]),
                  [v * a, v * b],
                ]
              },
              'f5e4c9',
              15,
            )
        } else if (type === 'door') {
          box(0, -0.084, 0.001, width, 0.168, 0.017, light, 1)
          at(0, 0, swing * 0.77, () => {
            box(0, -0.023, 0, width - 0.04, 0.046, h, 'c19364', 1)
            if (width > 0.35)
              for (let k of [-1, 1]) {
                rod([width - 0.151, 0.022 * k, h * 0.52], [width - 0.151, 0.057 * k, h * 0.52], 0.018, gold, 9)
                rod([width - 0.147, 0.057 * k, h * 0.52], [width - 0.228, 0.057 * k, h * 0.52], 0.013, dark, 9)
              }
          })
        }
      }
      zone = r.zone
      shift = null
    }
  }
  for (let r of rs) {
    zone = r.zone
    for (let f of home.fs.filter((t) => t.r === r.id)) furniture(f)
  }
  tag = 'Ground'
  zone = 0
  let q = max(dx, dy, 12) * 4
  box(x0 - q, y0 - q, -0.22, q * 2, q * 2, 0, 'f1dfca', 14)
  // 墙、外开的门扇、窗帘与家具可能超出平面轮廓。用实体的完整包围盒裁切局部照明。
  const roomBounds = Array.from({ length: rs.length + 1 }, () => [Infinity, Infinity, Infinity, -Infinity, -Infinity, -Infinity])
  for (let i = 0; i < vertexCount * 13; i += 13) {
    const room = geo[i + 12] % 256
    if (!room) continue
    const box = roomBounds[room]
    for (let k = 0; k < 3; k++) {
      const v = geo[i + k],
        delta = k < 2 && geo[i + 9] === 15 ? geo[i + 10 + k] : 0
      box[k] = min(box[k], v, v + delta)
      box[k + 3] = max(box[k + 3], v, v + delta)
    }
  }
  return { home, geo: geo.subarray(0, vertexCount * 13), vertexCount, groups, x0, y0, dx, dy, roomBounds, walls: dedup.size }
}
