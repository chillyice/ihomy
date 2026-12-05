// 长按 500ms 可将单个笔记转正。普通选格由按钮的原生 click 处理，包括键盘激活。
export function createSudokuCellPress({ select, promote }) {
  let timer
  let pointerId = null
  // 长按转正后浏览器/手写笔会补发一次 click。它不一定带 pointerId(合成 MouseEvent)，
  // 也可能先收到 pointercancel(长按被系统接管，如 iPad 长按/选择手势)把指针信息清掉，
  // 所以不按指针身份判断，只记「哪一格的补发 click 还没到」，下一次按下(新手势)前都算待吞。
  // 否则快填模式下这一格会被再填一次当前选中的数字。
  let pendingClick = -1

  // 手势取消(pointercancel)：只停长按计时；补发 click 仍要拦住
  function cancel(event) {
    if (event && event.pointerId !== pointerId) return
    clearTimeout(timer)
    pointerId = null
  }

  // 换题/读档等整盘重置：长按状态与待吞的点击一起清掉
  function reset() {
    cancel()
    pendingClick = -1
  }

  function down(index, event) {
    if (!event.isPrimary || event.button !== 0) return
    cancel()
    pendingClick = -1
    pointerId = event.pointerId
    timer = setTimeout(() => {
      if (promote(index)) pendingClick = index
    }, 500)
  }

  function end(event) {
    if (event.pointerId === pointerId) clearTimeout(timer)
  }

  function click(index, event) {
    // detail 为 0 的 click 是键盘激活，不吞；鼠标/触控/手写笔补发的 click 都带 detail
    const swallow = pendingClick === index && event.detail > 0
    pendingClick = -1
    if (swallow) return
    select(index)
  }

  return { down, end, cancel, reset, click }
}
