// 转成 GLB 的 Y 轴向上坐标，先按实际存入的浮点精度判断面积和朝向。
// 曲面端点可能重合，镜像零件也不能直接沿用原来的顶点顺序。
function addFace(group, geo, first, x0, y0, points) {
  const offset = first * 13
  for (let j = 0; j < 3; j++) {
    const k = offset + j * 13
    points[3 * j] = geo[k] - x0
    points[3 * j + 1] = geo[k + 2]
    points[3 * j + 2] = geo[k + 1] - y0
  }
  const ax = points[3] - points[0],
    ay = points[4] - points[1],
    az = points[5] - points[2]
  const bx = points[6] - points[0],
    by = points[7] - points[1],
    bz = points[8] - points[2]
  let nx = ay * bz - az * by,
    ny = az * bx - ax * bz,
    nz = ax * by - ay * bx
  const area2 = Math.hypot(nx, ny, nz)
  if (!(area2 > 1e-10)) return
  const dot = (k) => nx * geo[k + 3] + ny * geo[k + 5] + nz * geo[k + 4]
  const reversed = dot(offset) + dot(offset + 13) + dot(offset + 26) < 0
  if (reversed) {
    nx = -nx
    ny = -ny
    nz = -nz
  }
  for (let j = 0; j < 3; j++) {
    const vertex = reversed && j !== 0 ? 3 - j : j
    const k = offset + vertex * 13
    for (let d = 0; d < 3; d++) {
      const v = points[vertex * 3 + d]
      group.pts.push(v)
      group.lo[d] = Math.min(group.lo[d], v)
      group.hi[d] = Math.max(group.hi[d], v)
    }
    // 极窄的转角处若平滑法线越过切面，使用该面的单位法线。
    if (dot(k) > 0) group.nor.push(geo[k + 3], geo[k + 5], geo[k + 4])
    else group.nor.push(nx / area2, ny / area2, nz / area2)
    group.col.push(geo[k + 6] ** 2.2, geo[k + 7] ** 2.2, geo[k + 8] ** 2.2)
  }
}

// 只导出当前可见的建筑和家具，不含物品、设备、家庭名称或远端引用。
export function makeGLB({ groups, vertexCount, geo, x0, y0 }) {
  const points = new Float32Array(9)
  const objs = new Map()
  for (let j = 0; j < groups.length; j++) {
    const group = groups[j]
    let name = group.name
    if (name === 'Ground' || name.startsWith('Curtain ')) continue
    let g = objs.get(name)
    if (!g) objs.set(name, (g = { pts: [], nor: [], col: [], lo: [Infinity, Infinity, Infinity], hi: [-Infinity, -Infinity, -Infinity] }))
    let last = groups[j + 1]?.start ?? vertexCount
    for (let i = group.start; i < last; i += 3) addFace(g, geo, i, x0, y0, points)
  }
  const doc = {
    asset: { version: '2.0', generator: 'ihomy' },
    scene: 0,
    scenes: [{ name: 'Floor', nodes: [] }],
    materials: [{ name: 'Interior', doubleSided: true, pbrMetallicRoughness: { metallicFactor: 0, roughnessFactor: 0.83 } }],
    nodes: [],
    meshes: [],
    accessors: [],
    bufferViews: [],
    buffers: [],
  }
  let bin = [],
    bytes = 0
  function attr(arr, more = {}) {
    let index = doc.bufferViews.length,
      t = new Float32Array(arr)
    doc.bufferViews.push({ buffer: 0, byteOffset: bytes, byteLength: t.byteLength, target: 34962 })
    doc.accessors.push({ bufferView: index, componentType: 5126, count: t.length / 3, type: 'VEC3', ...more })
    bin.push(t.buffer)
    bytes += t.byteLength
    return index
  }
  for (let [name, g] of objs) {
    if (!g.pts.length) continue
    let i = doc.meshes.length
    doc.scenes[0].nodes.push(i)
    doc.nodes.push({ name, mesh: i })
    doc.meshes.push({
      name,
      primitives: [
        { attributes: { POSITION: attr(g.pts, { min: g.lo, max: g.hi }), NORMAL: attr(g.nor), COLOR_0: attr(g.col) }, material: 0 },
      ],
    })
  }
  doc.buffers.push({ byteLength: bytes })
  let raw = new TextEncoder().encode(JSON.stringify(doc)),
    pad = new Uint8Array((raw.length + 3) & ~3).fill(32)
  pad.set(raw)
  return new Blob(
    [
      new Uint32Array([0x46546c67, 2, 28 + pad.byteLength + bytes, pad.byteLength, 0x4e4f534a]),
      pad,
      new Uint32Array([bytes, 0x004e4942]),
      ...bin,
    ],
    { type: 'model/gltf-binary' },
  )
}
