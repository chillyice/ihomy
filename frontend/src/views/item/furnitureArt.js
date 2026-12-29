// 图标使用各自家具坐标系，以家具中心为旋转原点。包围框已随朝向交换宽深。
const icons = new Map([
  ['沙发', 'art0'],
  ['茶几', 'art1'],
  ['电视柜', 'art2'],
  ['餐桌', 'art3'],
  ['双人床', 'art4'],
  ['衣柜', 'art5'],
  ['床头柜', 'art6'],
  ['书桌', 'art7'],
  ['书柜', 'art8'],
  ['绿植', 'art9'],
  ['单椅', 'art10'],
  ['橱柜', 'art11'],
  ['边柜', 'art12'],
  ['冰箱', 'art13'],
  ['地毯', 'art14'],
  ['柜子', 'art15'],
  ['椅子', 'art16'],
  ['书架', 'art8'],
  ['床', 'art4'],
  ['厨房台面', 'art11'],
])
export const knownType = (type) => icons.has(type)
export function artKey(type) {
  return icons.get(type) || icons.get('柜子')
}
export function artTransform(f) {
  const { x, y, w, h, rotation = 0 } = f
  const [a, b] = rotation % 180 ? [h, w] : [w, h]
  return 'translate(' + (x + w / 2) + ' ' + (y + h / 2) + ') rotate(' + (rotation ?? 0) + ') translate(' + -a / 2 + ' ' + -b / 2 + ')'
}
