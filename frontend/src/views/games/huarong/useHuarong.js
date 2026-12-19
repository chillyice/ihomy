import { computed, onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { isBlockingOverlayOpen } from '@/composables/useHotkeys'
import { useUndoHotkey } from '@/composables/useUndoHotkey'
import { ElMessage } from '@/utils/overlayFeedback'
import { haptic } from '@/utils/haptics'
import { gameMuted } from '@/utils/games/gameSound'
import { LEVELS, isSolved, movePiece, solve } from '@/utils/games/huarong'
import { SAVE_KEY, newRun, playMove, readProgress, writeProgress } from '@/utils/games/huarongSave'

export function useHuarong() {
  const { t } = useI18n()
  const progress = ref(readProgress())
  const level = computed(() => LEVELS[progress.value.index])
  const run = computed(() => progress.value.runs[progress.value.index])
  const current = computed(() => run.value.frames[run.value.cursor])
  const won = computed(() => isSolved(current.value))
  const wonOpen = ref(false)
  const levelsOpen = ref(false)
  const selected = ref(null)
  const hint = shallowRef(null)
  const thinking = ref(false)
  const demo = shallowRef(null)
  const step = ref(0)
  const playing = ref(false)
  const board = computed(() => (demo.value ? demo.value.frames[step.value] : current.value))
  const suggestion = computed(() => (demo.value ? demo.value.moves[step.value] : hint.value))
  let timer, showResult, player, worker, audio
  let warned = false
  let timeChanged = false

  function save() {
    timeChanged = false
    if (!writeProgress(progress.value) && !warned) {
      warned = true
      ElMessage.warning(t('games.huarong.storageError'))
    }
  }

  // 另一个标签页落子或导入进度时同步各关，保留本页选择的关卡。
  function syncProgress(event) {
    if (event.key !== SAVE_KEY && event.key !== null) return
    const { runs } = readProgress()
    const incoming = runs[progress.value.index]
    if (incoming.cursor !== run.value.cursor || JSON.stringify(incoming.moves) !== JSON.stringify(run.value.moves)) {
      clearTimeout(showResult)
      wonOpen.value = false
      closeDemo()
    } else {
      // 仅时间或纪录变化时保留棋盘引用，避免打断拖动。
      run.value.elapsed = Math.max(run.value.elapsed, incoming.elapsed)
      run.value.best = incoming.best
      runs[progress.value.index] = run.value
    }
    progress.value.runs = runs
    timeChanged = false
  }

  // 两个短促的泛音模拟木质棋子的落子声，过关时换成上行和弦。
  function sound(victory = false) {
    if (gameMuted.value || !window.AudioContext) return
    try {
      audio ??= new AudioContext()
      if (audio.state === 'suspended') audio.resume().catch(() => {})
      const notes = victory ? [392, 494, 587, 784] : [350, 935]
      notes.forEach((hz, i) => {
        const start = audio.currentTime + (victory ? i * 0.11 : 0)
        const end = start + (victory ? 0.42 : 0.075)
        const osc = audio.createOscillator()
        const gain = audio.createGain()
        osc.frequency.setValueAtTime(hz, start)
        if (!victory) osc.frequency.exponentialRampToValueAtTime(hz * 0.6, end)
        gain.gain.setValueAtTime(victory ? 0.075 : 0.1 / (i + 1), start)
        gain.gain.exponentialRampToValueAtTime(0.0001, end)
        osc.connect(gain).connect(audio.destination)
        osc.start(start)
        osc.stop(end)
      })
    } catch {
      // 无音频权限时仍可下棋。
    }
  }

  function cancelSearch() {
    worker?.terminate()
    worker = null
    thinking.value = false
  }

  function select(piece) {
    cancelSearch()
    hint.value = null
    selected.value = piece
  }

  function pauseDemo() {
    clearInterval(player)
    playing.value = false
  }

  function closeDemo() {
    pauseDemo()
    demo.value = null
    step.value = 0
    select(null)
  }

  function changeLevel(index, restart = false) {
    clearTimeout(showResult)
    wonOpen.value = levelsOpen.value = false
    closeDemo()
    progress.value.index = index
    if (restart) progress.value.runs[index] = newRun(level.value, run.value.best)
    save()
  }

  function afterMove() {
    select(null)
    clearTimeout(showResult)
    wonOpen.value = false
    if (won.value) {
      run.value.best = Math.min(run.value.best ?? Infinity, run.value.cursor)
      showResult = setTimeout(() => {
        wonOpen.value = true
      }, 450)
      haptic('success')
    }
    sound(won.value)
    save()
  }

  function move(action) {
    if (!demo.value && playMove(run.value, action)) afterMove()
  }

  function history(delta) {
    const next = run.value.cursor + delta
    if (demo.value || next < 0 || next >= run.value.frames.length) return
    run.value.cursor = next
    afterMove()
  }
  useUndoHotkey(() => history(-1), { enabled: () => !demo.value && !won.value })

  function seek(index) {
    pauseDemo()
    step.value = index
  }

  function togglePlay() {
    if (playing.value) return pauseDemo()
    if (step.value === demo.value.moves.length) step.value = 0
    playing.value = true
    player = setInterval(() => {
      if (document.hidden || isBlockingOverlayOpen()) return pauseDemo()
      step.value++
      if (step.value === demo.value.moves.length) pauseDemo()
    }, 950)
  }

  function requestHelp(playback) {
    if (won.value || demo.value || thinking.value) return
    select(null)
    thinking.value = true
    const start = [...current.value]
    const finish = (moves) => {
      cancelSearch()
      if (!moves?.length) return ElMessage.warning(t('games.huarong.noSolution'))
      if (!playback) {
        hint.value = moves[0]
        selected.value = moves[0].piece
        return
      }
      // 演示使用独立的棋盘序列，不经过下棋、计时及战绩逻辑。
      const frames = [start]
      for (const action of moves) frames.push(movePiece(frames.at(-1), action))
      demo.value = { frames, moves }
      togglePlay()
    }
    try {
      const job = new Worker(new URL('../../../utils/games/huarong.worker.js', import.meta.url), { type: 'module' })
      worker = job
      job.onmessage = ({ data }) => {
        if (worker === job) finish(data)
      }
      job.onerror = () => {
        if (worker === job) finish(solve(start))
      }
      job.postMessage(start)
    } catch {
      // 受限 WebView 可能不支持模块 Worker，仍保留本机求解。
      finish(solve(start))
    }
  }

  function openLevels() {
    clearTimeout(showResult)
    wonOpen.value = false
    pauseDemo()
    select(null)
    levelsOpen.value = true
  }

  function onHidden() {
    if (document.hidden) {
      pauseDemo()
      if (timeChanged) save()
    }
  }
  onMounted(() => {
    timer = setInterval(() => {
      if (!run.value.cursor || won.value || demo.value || document.hidden || isBlockingOverlayOpen()) return
      timeChanged = true
      if (++run.value.elapsed % 5 === 0) save()
    }, 1000)
    document.addEventListener('visibilitychange', onHidden)
    window.addEventListener('storage', syncProgress)
  })
  onBeforeUnmount(() => {
    if (timeChanged) save()
    cancelSearch()
    pauseDemo()
    clearTimeout(showResult)
    clearInterval(timer)
    document.removeEventListener('visibilitychange', onHidden)
    window.removeEventListener('storage', syncProgress)
    audio?.close().catch(() => {})
  })

  return {
    progress,
    level,
    run,
    board,
    selected,
    won,
    wonOpen,
    levelsOpen,
    thinking,
    suggestion,
    demo,
    step,
    playing,
    select,
    changeLevel,
    move,
    history,
    seek,
    togglePlay,
    closeDemo,
    requestHelp,
    openLevels,
  }
}
