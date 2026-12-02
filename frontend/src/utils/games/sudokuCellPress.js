// 长按 500ms 可将单个笔记转正。普通选格由按钮的原生 click 处理，包括键盘激活。
export function createSudokuCellPress({ select, promote }) {
  let timer
  let pointerId = null
  let promotedIndex = -1

  function cancel(event) {
    if (event && event.pointerId !== pointerId) return
    clearTimeout(timer)
    pointerId = null
    promotedIndex = -1
  }

  function down(index, event) {
    if (!event.isPrimary || event.button !== 0) return
    cancel()
    pointerId = event.pointerId
    timer = setTimeout(() => {
      if (promote(index)) promotedIndex = index
    }, 500)
  }

  function end(event) {
    if (event.pointerId === pointerId) clearTimeout(timer)
  }

  function click(index, event) {
    // 部分浏览器的 click 是 MouseEvent，没有 pointerId。下一次按下会清掉旧手势。
    if (event.detail > 0 && promotedIndex === index && (event.pointerId == null || event.pointerId === pointerId)) {
      cancel()
      return
    }
    select(index)
  }

  return { down, end, cancel, click }
}
