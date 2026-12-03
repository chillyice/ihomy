// 播放器、全屏和通话覆盖层出现时,桌沿上的装饰(爪印、桌宠)一起让位。
const PLAYBACK = '.photo-viewer,.el-image-viewer__wrapper,.pc-overlay,.ss,.call-overlay,.morning-overlay'

export function inDeskPlayback() {
  return (
    document.fullscreenElement ||
    document.webkitFullscreenElement ||
    [...document.querySelectorAll('video')].some((video) => video.webkitDisplayingFullscreen) ||
    [...document.querySelectorAll(PLAYBACK)].some((el) => el.getClientRects().length)
  )
}
