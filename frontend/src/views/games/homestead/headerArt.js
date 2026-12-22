// 与场地长卷分开。Vite 只登记 URL，浏览器按当前可见的页头加载画稿。
const images = import.meta.glob('../../../assets/games/homestead/headers/*.webp', { eager: true, import: 'default' })

export function headerArt(pane, skill, market, service) {
  let key = pane
  if (pane === 'WORK') key = skill
  if (pane === 'TRADE') key = market
  if (pane === 'ENHANCE') key = service
  return images[`../../../assets/games/homestead/headers/${key?.toLowerCase()}.webp`]
}
