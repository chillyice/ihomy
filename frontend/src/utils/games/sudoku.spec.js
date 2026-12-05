import { describe, it, expect } from 'vitest'
import {
  CELLS,
  DIFFICULTIES,
  EDGE_REL,
  HINT_TECHNIQUE,
  VARIANT_KEYS,
  cageIndexOf,
  clearPeerNotes,
  countSolutions,
  diffClearedNotes,
  digitCounts,
  extraGroupsFor,
  findConflicts,
  findNextHint,
  generateJigsawRegions,
  generatePuzzle,
  generateSolution,
  isSolved,
  isValidBoard,
  isValidCages,
  isValidEdges,
  isValidInequalities,
  isValidParity,
  isValidRegions,
  isValidThermos,
  isValidArithPaths,
  isValidPalindromePaths,
  isValidSkyscrapers,
  notesOf,
  RATING_TIER,
  ratePuzzle,
  regionIndexOf,
  restoreClearedNotes,
  visibilityCount,
} from './sudoku'

// 可复现的随机源:同一个种子生成同一道题,测试结果稳定
function seeded(seed = 1) {
  let s = seed >>> 0
  return () => {
    s = (s * 1664525 + 1013904223) >>> 0
    return s / 4294967296
  }
}

const emptyBoard = () => new Array(CELLS).fill(0)

describe('数独生成', () => {
  it('终盘每行/每列/每宫都是 1~9 不重复', () => {
    const board = generateSolution(seeded(7))
    expect(board).toHaveLength(CELLS)
    expect(board.every((v) => v >= 1 && v <= 9)).toBe(true)
    for (let r = 0; r < 9; r++) {
      expect(new Set(board.slice(r * 9, r * 9 + 9)).size).toBe(9)
    }
    for (let c = 0; c < 9; c++) {
      expect(new Set(Array.from({ length: 9 }, (_, r) => board[r * 9 + c])).size).toBe(9)
    }
    expect(findConflicts(board).size).toBe(0)
  })

  it('生成的题目只有一个解,且给定数字都来自终盘', () => {
    const { puzzle, solution, blanks } = generatePuzzle('MEDIUM', seeded(11))
    expect(blanks).toBeGreaterThanOrEqual(40)
    expect(blanks).toBeLessThanOrEqual(DIFFICULTIES.MEDIUM)
    expect(countSolutions(puzzle, 2)).toBe(1)
    for (let i = 0; i < CELLS; i++) {
      if (puzzle[i]) expect(puzzle[i]).toBe(solution[i])
    }
    expect(findConflicts(puzzle).size).toBe(0)
  })

  it('不同种子生成不同题目', () => {
    const a = generatePuzzle('EASY', seeded(1))
    const b = generatePuzzle('EASY', seeded(2))
    expect(a.puzzle.join('')).not.toBe(b.puzzle.join(''))
  })

  it('解计数能识别无解盘面', () => {
    const board = emptyBoard()
    board[0] = 5
    board[1] = 5 // 同一行两个 5
    expect(countSolutions(board, 2)).toBe(0)
  })
})

describe('数独难度评级', () => {
  it('简单/中档只用唯一余数、唯一位置就能推完', () => {
    for (const difficulty of ['EASY', 'MEDIUM']) {
      for (const seed of [5, 6, 7]) {
        const { puzzle } = generatePuzzle(difficulty, seeded(seed))
        const { tier, solved } = ratePuzzle(puzzle)
        expect(solved).toBe(true)
        expect(tier).toBeLessThanOrEqual(RATING_TIER.HIDDEN_SINGLE)
      }
    }
  })

  it('困难档必须动到区块摒除/数对,且不越到专家档', () => {
    for (const seed of [6, 8, 10, 12, 14]) {
      const { puzzle, blanks } = generatePuzzle('HARD', seeded(seed))
      const { tier } = ratePuzzle(puzzle)
      expect(tier).toBeGreaterThanOrEqual(RATING_TIER.LOCKED_CANDIDATES)
      expect(tier).toBeLessThanOrEqual(RATING_TIER.SUBSET)
      expect(blanks).toBeLessThanOrEqual(DIFFICULTIES.HARD)
    }
  })

  it('专家档超出数对/X-Wing 的推导范围,不靠试探推不完', () => {
    for (const seed of [5, 6, 7]) {
      const { puzzle } = generatePuzzle('EXPERT', seeded(seed))
      const { tier, solved } = ratePuzzle(puzzle)
      expect(solved).toBe(false)
      expect(tier).toBeGreaterThanOrEqual(RATING_TIER.X_WING)
    }
  })

  it('带冲突给定的盘面不会被当成已解', () => {
    const board = emptyBoard()
    board[0] = 5
    board[1] = 5
    expect(ratePuzzle(board).solved).toBe(false)
  })

  it('变体口径:附加组/异形区/奇偶标记都能评级,填完的终盘恒为最低档', () => {
    for (const variant of ['DIAGONAL', 'WINDOW', 'ODD_EVEN', 'JIGSAW']) {
      const p = generatePuzzle('EXPERT', seeded(5), { variant })
      const extraGroups = extraGroupsFor(variant)
      const rated = ratePuzzle(p.puzzle, {
        extraGroups: extraGroups.length ? extraGroups : null,
        regions: p.regions || null,
        parity: p.parity || null,
      })
      expect(rated.tier).toBeGreaterThanOrEqual(RATING_TIER.NAKED_SINGLE)
      expect(rated.tier).toBeLessThanOrEqual(RATING_TIER.GUESS)
    }
    expect(ratePuzzle(generateSolution(seeded(3)))).toEqual({
      tier: RATING_TIER.NAKED_SINGLE,
      solved: true,
    })
  })
})

describe('数独判定', () => {
  it('冲突检测覆盖行/列/宫,空格不参与', () => {
    const board = emptyBoard()
    board[0] = 3
    board[8] = 3 // 同行
    board[72] = 4
    board[9] = 4 // 同列(0 列与 0 行交叉处无影响)
    board[10] = 7
    board[11] = 7 // 同宫
    const conflicts = findConflicts(board)
    expect(conflicts.has(0)).toBe(true)
    expect(conflicts.has(8)).toBe(true)
    expect(conflicts.has(72)).toBe(true)
    expect(conflicts.has(9)).toBe(true)
    expect(conflicts.has(10)).toBe(true)
    expect(conflicts.has(11)).toBe(true)
    expect(conflicts.size).toBe(6)
  })

  it('isSolved 要求填满且无冲突', () => {
    const full = generateSolution(seeded(3))
    expect(isSolved(full)).toBe(true)
    const withHole = full.slice()
    withHole[40] = 0
    expect(isSolved(withHole)).toBe(false)
    const withDup = full.slice()
    withDup[1] = withDup[0]
    expect(isSolved(withDup)).toBe(false)
  })

  it('数字计数与笔记转换', () => {
    const board = emptyBoard()
    board[0] = 5
    board[1] = 5
    board[2] = 9
    expect(digitCounts(board)[5]).toBe(2)
    expect(digitCounts(board)[9]).toBe(1)
    expect(digitCounts(board)[1]).toBe(0)

    const mask = (1 << 0) | (1 << 3) | (1 << 8)
    expect(notesOf(mask)).toEqual([1, 4, 9])
  })

  it('落数字后清掉同行/列/宫的相同笔记', () => {
    const notes = new Array(CELLS).fill(0)
    notes[1] = 1 << 4 // 同行邻居,含 5
    notes[9] = 1 << 4 // 同列邻居,含 5
    notes[10] = 1 << 2 // 同宫邻居,含 3(不该被清)
    expect(clearPeerNotes(notes, 0, 5)).toBe(true)
    expect(notesOf(notes[1])).toEqual([])
    expect(notesOf(notes[9])).toEqual([])
    expect(notesOf(notes[10])).toEqual([3])
    // 再清一次没有变化
    expect(clearPeerNotes(notes, 0, 5)).toBe(false)
  })

  it('不规则数独:笔记按异形区清理,不再按九宫', () => {
    // 每行一个区:0 号格的邻居只剩同行/同列,标准九宫里的 10 号格不再是邻居
    const regions = Array.from({ length: 9 }, (_, r) => Array.from({ length: 9 }, (_, c) => r * 9 + c))
    const notes = new Array(CELLS).fill(0)
    notes[1] = 1 << 4 // 同行
    notes[9] = 1 << 4 // 同列
    notes[10] = 1 << 4 // 同标准九宫但不同异形区,也不同行列
    expect(clearPeerNotes(notes, 0, 5, { regions })).toBe(true)
    expect(notesOf(notes[1])).toEqual([])
    expect(notesOf(notes[9])).toEqual([])
    expect(notesOf(notes[10])).toEqual([5])
  })

  it('附加约束组(对角线)也计入笔记清理范围', () => {
    const notes = new Array(CELLS).fill(0)
    notes[40] = 1 << 4 // 与 0 同主对角线,不同行列宫
    expect(clearPeerNotes(notes, 0, 5)).toBe(false)
    expect(clearPeerNotes(notes, 0, 5, { extraGroups: extraGroupsFor('DIAGONAL') })).toBe(true)
    expect(notesOf(notes[40])).toEqual([])
  })

  it('取消落子按记录恢复本格与邻居笔记', () => {
    const notes = new Array(CELLS).fill(0)
    notes[0] = (1 << 4) | (1 << 1) // 本格笔记 2、5
    notes[1] = 1 << 4 // 同行邻居含 5
    notes[10] = 1 << 2 // 同宫邻居含 3
    const before = notes.slice()
    notes[0] = 0
    clearPeerNotes(notes, 0, 5)
    const cleared = diffClearedNotes(before, notes, 0)
    // 只记被清掉的位,本格自己不在列表里
    expect(cleared).toEqual([[1, 1 << 4]])

    const board = emptyBoard()
    board[0] = 5
    board[1] = 3 // 邻居后来已经填了数字,不该被塞回笔记
    restoreClearedNotes(notes, board, 0, before[0], cleared)
    expect(notesOf(notes[0])).toEqual([2, 5])
    expect(notesOf(notes[1])).toEqual([])
    expect(notesOf(notes[10])).toEqual([3])
  })

  it('存档结构校验挡脏数据', () => {
    expect(isValidBoard(emptyBoard())).toBe(true)
    expect(isValidBoard(new Array(80).fill(0))).toBe(false)
    expect(isValidBoard([...emptyBoard().slice(1), 'x'])).toBe(false)
    expect(isValidBoard([...emptyBoard().slice(1), 10])).toBe(false)
  })
})

describe('数独提示', () => {
  it('已填错且尚无重复时提示盘面无解', () => {
    const solution = generateSolution(seeded(321))
    const board = emptyBoard()
    board[0] = (solution[0] % 9) + 1
    expect(findConflicts(board).size).toBe(0)
    expect(findNextHint(board, { solution })).toEqual({ technique: HINT_TECHNIQUE.DEAD })
  })

  it('还原截图中的落子：两个可定位的数对依次把第 9 行第 6 列的 1、3、5、8 缩到 1', () => {
    const board = [...'400900603560034001300000240800000020600810500705000060906007402107492006204600000'].map(Number)
    const hint = findNextHint(board)
    expect(hint).toMatchObject({
      index: 77,
      value: 1,
      technique: HINT_TECHNIQUE.NAKED_SINGLE,
      proof: {
        initial: [1, 3, 5, 8],
        groups: [
          { type: 'row', index: 8, digits: [2, 4, 6] },
          { type: 'col', index: 5, digits: [7] },
          { type: 'box', index: 7, digits: [9] },
        ],
        steps: [
          { kind: 'nakedPair', unit: { type: 'col', index: 5 }, cells: [41, 50], digits: [3, 9], removed: [{ cell: 77, digits: [3] }] },
          { kind: 'nakedPair', unit: { type: 'box', index: 7 }, cells: [58, 76], digits: [5, 8], removed: [{ cell: 77, digits: [5, 8] }] },
        ],
      },
    })
    expect(board[77]).toBe(0)
  })

  // 按提示一路往下填:每一步只认 findNextHint 给的那一格
  const followHints = (start, solution, opts = {}, limit = CELLS) => {
    const board = start.slice()
    const steps = []
    for (let i = 0; i < limit; i++) {
      const hint = findNextHint(board, { ...opts, solution })
      if (!hint) break
      steps.push(hint)
      if (hint.technique === HINT_TECHNIQUE.DEAD) break
      expect(board[hint.index]).toBe(0)
      expect(hint.value).toBe(solution[hint.index])
      board[hint.index] = hint.value
    }
    return { board, steps }
  }

  it('简单/中档题不需要试探,一路提示能填满且每步都与答案一致', () => {
    for (const [difficulty, seed] of [
      ['EASY', 101],
      ['EASY', 102],
      ['MEDIUM', 111],
    ]) {
      const { puzzle, solution } = generatePuzzle(difficulty, seeded(seed))
      const { board, steps } = followHints(puzzle, solution)
      expect(steps.length).toBeGreaterThan(0)
      expect(steps.some((step) => step.technique === HINT_TECHNIQUE.GUESS)).toBe(false)
      expect(steps.some((step) => step.technique === HINT_TECHNIQUE.NAKED_SINGLE)).toBe(true)
      expect(board).toEqual(solution)
    }
  })

  it('困难/专家题:提示给出的落子也与答案一致,且能一路填完', () => {
    for (const [difficulty, seed] of [
      ['HARD', 201],
      ['HARD', 202],
      ['EXPERT', 211],
    ]) {
      const { puzzle, solution } = generatePuzzle(difficulty, seeded(seed))
      const { board, steps } = followHints(puzzle, solution)
      expect(steps.length).toBeGreaterThan(0)
      expect(board).toEqual(solution)
    }
  })

  it('唯一位置:报告的区域里该数字确实只剩一个落点', () => {
    const basicCandidates = (board, index) => {
      const row = Math.floor(index / 9)
      const col = index % 9
      const used = new Set()
      for (let k = 0; k < 9; k++) {
        used.add(board[row * 9 + k])
        used.add(board[k * 9 + col])
      }
      const br = Math.floor(row / 3) * 3
      const bc = Math.floor(col / 3) * 3
      for (let dr = 0; dr < 3; dr++) for (let dc = 0; dc < 3; dc++) used.add(board[(br + dr) * 9 + bc + dc])
      return [1, 2, 3, 4, 5, 6, 7, 8, 9].filter((v) => !used.has(v))
    }
    const unitCells = (type, index) => {
      if (type === 'row') return Array.from({ length: 9 }, (_, c) => index * 9 + c)
      if (type === 'col') return Array.from({ length: 9 }, (_, r) => r * 9 + index)
      const br = Math.floor(index / 3) * 3
      const bc = (index % 3) * 3
      return Array.from({ length: 9 }, (_, k) => (br + Math.floor(k / 3)) * 9 + bc + (k % 3))
    }

    let seen = 0
    for (let seed = 111; seed < 131 && !seen; seed++) {
      const { puzzle, solution } = generatePuzzle('MEDIUM', seeded(seed))
      const board = puzzle.slice()
      for (let guard = 0; guard < CELLS; guard++) {
        const hint = findNextHint(board, { solution })
        if (!hint || hint.technique === HINT_TECHNIQUE.DEAD) break
        if (hint.technique === HINT_TECHNIQUE.HIDDEN_SINGLE) {
          seen += 1
          const cells = unitCells(hint.unitType, hint.unitIndex)
          expect(cells).toContain(hint.index)
          const spots = cells.filter((cell) => !board[cell] && basicCandidates(board, cell).includes(hint.value))
          expect(spots).toEqual([hint.index])
          expect(hint.proof.alternatives.map(({ cell }) => cell)).toEqual(cells.filter((cell) => !board[cell] && cell !== hint.index))
          for (const { peer } of hint.proof.alternatives) expect(board[peer]).toBe(hint.value)
        }
        board[hint.index] = hint.value
      }
    }
    expect(seen).toBeGreaterThan(0)
  })

  it('提示不再依赖选中格:每次都给「按解法该填的那一格」,填满后返回 null', () => {
    const { puzzle, solution } = generatePuzzle('MEDIUM', seeded(401))
    let board = puzzle.slice()
    for (let guard = 0; guard < CELLS; guard++) {
      const hint = findNextHint(board, { solution })
      if (!hint) break
      expect(hint.index).toBeGreaterThanOrEqual(0)
      expect(board[hint.index]).toBe(0)
      board[hint.index] = hint.value
    }
    expect(board).toEqual(solution)
    expect(findNextHint(board, { solution })).toBeNull()
  })

  it('变体口径:对角线/杀手/不等式都能给出与答案一致的落子', () => {
    const results = [
      generatePuzzle('MEDIUM', seeded(411), { variant: 'DIAGONAL' }),
      generatePuzzle('EASY', seeded(412), { variant: 'KILLER' }),
      generatePuzzle('MEDIUM', seeded(413), { variant: 'GREATER' }),
    ]
    for (const result of results) {
      const opts = {
        variant: result.variant,
        extraGroups: extraGroupsFor(result.variant),
        regions: result.regions,
        cages: result.cages,
        inequalities: result.inequalities,
        parity: result.parity,
        edges: result.edges,
        arith: result.arith,
        palindromes: result.palindromes,
      }
      const board = result.puzzle.slice()
      const hint = findNextHint(board, { ...opts, solution: result.solution })
      expect(hint).not.toBeNull()
      expect(hint.value).toBe(result.solution[hint.index])
      expect(hint.index).toBeGreaterThanOrEqual(0)
    }
  })
})

describe('数独变体(对角线/杀手)', () => {
  it('对角线终盘两条对角线都是 1~9,题目唯一解', () => {
    const { puzzle, solution } = generatePuzzle('MEDIUM', seeded(21), { variant: 'DIAGONAL' })
    const mainDiag = Array.from({ length: 9 }, (_, i) => i * 9 + i)
    const antiDiag = Array.from({ length: 9 }, (_, i) => i * 9 + (8 - i))
    for (const diag of [mainDiag, antiDiag]) {
      expect(new Set(diag.map((i) => solution[i])).size).toBe(9)
    }
    expect(countSolutions(puzzle, 2, { extraGroups: extraGroupsFor('DIAGONAL') })).toBe(1)
    expect(generatePuzzle('EASY', seeded(1)).variant).toBe('CLASSIC')
  })

  it('对角线冲突检测:标准模式不冲突,附加对角线组后冲突', () => {
    const board = emptyBoard()
    board[0] = 5 // 主对角线起点
    board[40] = 5 // 中心(同对角线,不同行/列/宫)
    expect(findConflicts(board).size).toBe(0)
    const conflicts = findConflicts(board, extraGroupsFor('DIAGONAL'))
    expect(conflicts.has(0)).toBe(true)
    expect(conflicts.has(40)).toBe(true)
  })

  it('杀手题:全空盘,笼覆盖全盘、笼和与终盘一致且唯一解', () => {
    const { puzzle, solution, cages, blanks } = generatePuzzle('EASY', seeded(13), { variant: 'KILLER' })
    expect(blanks).toBe(CELLS)
    expect(puzzle.every((v) => v === 0)).toBe(true)
    expect(isValidCages(cages)).toBe(true)
    for (const cage of cages) {
      expect(cage.cells.reduce((acc, i) => acc + solution[i], 0)).toBe(cage.sum)
      // 笼内数字互不重复(终盘口径)
      expect(new Set(cage.cells.map((i) => solution[i])).size).toBe(cage.cells.length)
    }
    expect(countSolutions(puzzle, 2, { cages })).toBe(1)
  })

  it('杀手判定:填满无冲突但笼和不对不算完成', () => {
    const full = generateSolution(seeded(3))
    expect(isSolved(full, { cages: [{ cells: [0, 1], sum: full[0] + full[1] }] })).toBe(true)
    expect(isSolved(full, { cages: [{ cells: [0, 1], sum: full[0] + full[1] + 1 }] })).toBe(false)
  })

  it('笼工具:cageIndexOf 映射与 isValidCages 挡脏数据', () => {
    const idx = cageIndexOf([
      { cells: [4, 5], sum: 9 },
      { cells: [6], sum: 2 },
    ])
    expect(idx[4]).toBe(0)
    expect(idx[5]).toBe(0)
    expect(idx[6]).toBe(1)
    expect(idx[7]).toBe(-1)

    expect(isValidCages([])).toBe(false)
    expect(isValidCages([{ cells: [0, 1], sum: 5 }])).toBe(false) // 未覆盖全盘
    expect(
      isValidCages([
        { cells: [0, 0], sum: 3 },
        { cells: [1], sum: 2 },
        ...Array.from({ length: 79 }, (_, k) => ({ cells: [k + 2], sum: 1 })),
      ]),
    ).toBe(false) // 重叠
    expect(isValidCages([{ cells: [0, 1], sum: 0 }, ...Array.from({ length: 79 }, (_, k) => ({ cells: [k + 2], sum: 1 }))])).toBe(false) // sum 越界
  })
})

describe('数独变体(窗口/不规则/不等式/奇偶)', () => {
  const adjacent = (a, b) => {
    const dr = Math.abs(Math.floor(a / 9) - Math.floor(b / 9))
    const dc = Math.abs((a % 9) - (b % 9))
    return dr + dc === 1
  }

  it('窗口数独:四个额外窗口也是 1~9,题目唯一解', () => {
    const windows = extraGroupsFor('WINDOW')
    expect(windows).toHaveLength(4)
    const { puzzle, solution } = generatePuzzle('MEDIUM', seeded(31), { variant: 'WINDOW' })
    for (const cells of windows) expect(new Set(cells.map((i) => solution[i])).size).toBe(9)
    expect(countSolutions(puzzle, 2, { extraGroups: windows })).toBe(1)
    expect(isSolved(solution, { extraGroups: windows })).toBe(true)
  })

  it('不规则区:9 区各 9 格、连通且覆盖全盘,题目唯一解', () => {
    const regions = generateJigsawRegions(seeded(41))
    expect(isValidRegions(regions)).toBe(true)
    const owned = regionIndexOf(regions)
    expect(owned.every((g) => g >= 0)).toBe(true)
    // 每区都连通(BFS 只走同区相邻格)
    for (const cells of regions) {
      const members = new Set(cells)
      const stack = [cells[0]]
      const seen = new Set(stack)
      while (stack.length) {
        const cur = stack.pop()
        for (const nb of [cur - 9, cur + 9, cur - 1, cur + 1]) {
          if (nb < 0 || nb >= CELLS || !members.has(nb) || seen.has(nb)) continue
          if (!adjacent(cur, nb)) continue
          seen.add(nb)
          stack.push(nb)
        }
      }
      expect(seen.size).toBe(9)
    }

    const { puzzle, solution, regions: puzzleRegions } = generatePuzzle('EASY', seeded(42), { variant: 'JIGSAW' })
    expect(isValidRegions(puzzleRegions)).toBe(true)
    for (const cells of puzzleRegions) expect(new Set(cells.map((i) => solution[i])).size).toBe(9)
    expect(countSolutions(puzzle, 2, { regions: puzzleRegions })).toBe(1)
    expect(isSolved(solution, { regions: puzzleRegions })).toBe(true)
  })

  it('不等式:符号覆盖全盘相邻格且方向与终盘一致,题目唯一解', () => {
    const { puzzle, solution, inequalities } = generatePuzzle('MEDIUM', seeded(51), { variant: 'GREATER' })
    expect(isValidInequalities(inequalities)).toBe(true)
    expect(inequalities).toHaveLength(144)
    for (const [a, b] of inequalities) {
      expect(adjacent(a, b)).toBe(true)
      expect(solution[a]).toBeLessThan(solution[b])
    }
    expect(countSolutions(puzzle, 2, { inequalities })).toBe(1)
    expect(isSolved(solution, { inequalities })).toBe(true)
  })

  it('不等式冲突:方向反了会把相邻两格标成冲突', () => {
    const board = emptyBoard()
    board[0] = 7
    board[1] = 3
    expect(findConflicts(board, { inequalities: [[0, 1]] }).has(0)).toBe(true)
    expect(findConflicts(board, { inequalities: [[1, 0]] }).size).toBe(0)
  })

  it('奇偶数独:标记格奇偶与终盘一致,题目唯一解', () => {
    const { puzzle, solution, parity } = generatePuzzle('MEDIUM', seeded(61), { variant: 'ODD_EVEN' })
    expect(isValidParity(parity)).toBe(true)
    expect(parity.filter((p) => p > 0).length).toBeGreaterThan(0)
    for (let i = 0; i < CELLS; i++) {
      if (!parity[i]) continue
      expect(solution[i] % 2).toBe(parity[i] === 1 ? 1 : 0)
    }
    expect(countSolutions(puzzle, 2, { parity })).toBe(1)
    expect(isSolved(solution, { parity })).toBe(true)
  })

  it('新变体的结构校验挡脏数据', () => {
    expect(isValidRegions([])).toBe(false)
    expect(isValidRegions(Array.from({ length: 9 }, () => [0, 1, 2, 3, 4, 5, 6, 7, 8]))).toBe(false) // 重叠
    const regions = Array.from({ length: 9 }, (_, g) => Array.from({ length: 9 }, (_, k) => g * 9 + k))
    expect(isValidRegions(regions)).toBe(true)

    expect(isValidInequalities([])).toBe(false)
    expect(
      isValidInequalities([
        [0, 1],
        [1, 0],
      ]),
    ).toBe(false) // 同一对重复
    expect(isValidInequalities([[0, 0]])).toBe(false)
    expect(isValidInequalities([[0, 81]])).toBe(false)
    expect(
      isValidInequalities([
        [0, 1],
        [1, 2],
      ]),
    ).toBe(true)

    expect(isValidParity(new Array(80).fill(0))).toBe(false)
    expect(isValidParity([...new Array(80).fill(0), 3])).toBe(false)
    expect(isValidParity(new Array(CELLS).fill(0))).toBe(true)
  })
})

describe('数独变体(反马步/反王步)', () => {
  it('反马步终盘没有马步同号,题目唯一解', () => {
    const groups = extraGroupsFor('ANTI_KNIGHT')
    expect(groups.length).toBeGreaterThan(0)
    const { puzzle, solution } = generatePuzzle('MEDIUM', seeded(71), { variant: 'ANTI_KNIGHT' })
    for (const [a, b] of groups) expect(solution[a]).not.toBe(solution[b])
    expect(countSolutions(puzzle, 2, { extraGroups: groups })).toBe(1)
    expect(isSolved(solution, { extraGroups: groups })).toBe(true)
  })

  it('反王步:斜对角相邻格不同号,题目唯一解', () => {
    const groups = extraGroupsFor('ANTI_KING')
    expect(groups.length).toBeGreaterThan(0)
    const { puzzle, solution } = generatePuzzle('MEDIUM', seeded(72), { variant: 'ANTI_KING' })
    for (const [a, b] of groups) expect(solution[a]).not.toBe(solution[b])
    expect(countSolutions(puzzle, 2, { extraGroups: groups })).toBe(1)
    expect(isSolved(solution, { extraGroups: groups })).toBe(true)
  })

  it('反马步冲突:马步位置同号会被标冲突', () => {
    const board = emptyBoard()
    board[0] = 5
    board[11] = 5 // 0 → 11 是马步
    expect(findConflicts(board, extraGroupsFor('ANTI_KNIGHT')).has(0)).toBe(true)
    expect(findConflicts(board, extraGroupsFor('ANTI_KNIGHT')).has(11)).toBe(true)
  })
})

describe('数独变体(温度计/连续/罗马)', () => {
  it('温度计:每条线路严格递增,题目唯一解', () => {
    const { puzzle, solution, thermos, inequalities } = generatePuzzle('MEDIUM', seeded(81), { variant: 'THERMO' })
    expect(isValidThermos(thermos)).toBe(true)
    expect(thermos.length).toBeGreaterThan(0)
    for (const path of thermos) {
      for (let i = 1; i < path.length; i++) expect(solution[path[i]]).toBeGreaterThan(solution[path[i - 1]])
    }
    expect(isValidInequalities(inequalities)).toBe(true)
    expect(countSolutions(puzzle, 2, { inequalities })).toBe(1)
    expect(isSolved(solution, { inequalities })).toBe(true)
  })

  it('连续数独:144 条相邻边逐条标注且与终盘一致,题目唯一解', () => {
    const { puzzle, solution, edges } = generatePuzzle('MEDIUM', seeded(82), { variant: 'CONSECUTIVE' })
    expect(isValidEdges(edges)).toBe(true)
    expect(edges).toHaveLength(144)
    for (const edge of edges) {
      const diff = Math.abs(solution[edge.a] - solution[edge.b])
      if (edge.rel === EDGE_REL.CONSECUTIVE) expect(diff).toBe(1)
      else expect(diff).not.toBe(1)
    }
    expect(countSolutions(puzzle, 2, { edges })).toBe(1)
    expect(isSolved(solution, { edges })).toBe(true)
  })

  it('罗马数独:V 边和为 5、X 边和为 10,未标记边两者都不是,题目唯一解', () => {
    const { puzzle, solution, edges } = generatePuzzle('MEDIUM', seeded(83), { variant: 'XV' })
    expect(isValidEdges(edges)).toBe(true)
    for (const edge of edges) {
      const sum = solution[edge.a] + solution[edge.b]
      if (edge.rel === EDGE_REL.SUM_FIVE) expect(sum).toBe(5)
      else if (edge.rel === EDGE_REL.SUM_TEN) expect(sum).toBe(10)
      else expect(sum).not.toBe(5)
    }
    expect(countSolutions(puzzle, 2, { edges })).toBe(1)
    expect(isSolved(solution, { edges })).toBe(true)
  })

  it('连续边冲突:未标记的相邻格差 1 会被标冲突', () => {
    const board = emptyBoard()
    board[0] = 1
    board[1] = 2
    const conflicts = findConflicts(board, { edges: [{ a: 0, b: 1, rel: EDGE_REL.NOT_CONSECUTIVE }] })
    expect(conflicts.has(0)).toBe(true)
    expect(conflicts.has(1)).toBe(true)
    expect(findConflicts(board, { edges: [{ a: 0, b: 1, rel: EDGE_REL.CONSECUTIVE }] }).size).toBe(0)
  })

  it('新变体都在 VARIANT_KEYS 里,边/温度计结构校验挡脏数据', () => {
    for (const key of ['ANTI_KNIGHT', 'ANTI_KING', 'THERMO', 'CONSECUTIVE', 'XV']) expect(VARIANT_KEYS).toContain(key)
    const { edges } = generatePuzzle('EASY', seeded(84), { variant: 'XV' })
    expect(isValidEdges(edges)).toBe(true)
    expect(isValidEdges(edges.slice(1))).toBe(false)
    expect(isValidEdges([{ ...edges[0], rel: 9 }, ...edges.slice(1)])).toBe(false)
    expect(isValidEdges([{ ...edges[0], b: 80 }, ...edges.slice(1)])).toBe(false)

    expect(isValidThermos([])).toBe(false)
    expect(isValidThermos([[0, 1]])).toBe(true)
    expect(isValidThermos([[0, 2]])).toBe(false)
    expect(
      isValidThermos([
        [0, 1],
        [1, 2],
      ]),
    ).toBe(false)
    expect(
      isValidThermos([
        [0, 1],
        [2, 3],
      ]),
    ).toBe(true)
  })
})

describe('数独变体(摩天楼/等差/回文)', () => {
  it('三种新变体都登记在 VARIANT_KEYS 里', () => {
    for (const key of ['SKYSCRAPER', 'ARITHMETIC', 'PALINDROME']) expect(VARIANT_KEYS).toContain(key)
  })

  it('摩天楼:四边提示与终盘可见楼层数一致,题目唯一解', () => {
    const { puzzle, solution, skyscrapers } = generatePuzzle('MEDIUM', seeded(91), { variant: 'SKYSCRAPER' })
    expect(isValidSkyscrapers(skyscrapers)).toBe(true)
    const sides = [
      ['top', (k) => Array.from({ length: 9 }, (_, r) => r * 9 + k)],
      ['bottom', (k) => Array.from({ length: 9 }, (_, r) => (8 - r) * 9 + k)],
      ['left', (k) => Array.from({ length: 9 }, (_, c) => k * 9 + c)],
      ['right', (k) => Array.from({ length: 9 }, (_, c) => k * 9 + (8 - c))],
    ]
    for (const [side, cellsOf] of sides) {
      for (let k = 0; k < 9; k++) {
        const clue = skyscrapers[side][k]
        if (!clue) continue
        expect(visibilityCount(cellsOf(k).map((cell) => solution[cell]))).toBe(clue)
      }
    }
    expect(puzzle.some((v) => !v)).toBe(true)
    expect(countSolutions(puzzle, 2, { skyscrapers })).toBe(1)
    expect(isSolved(solution, { skyscrapers })).toBe(true)
  })

  it('摩天楼冲突:整行可见数与提示不符时整行标冲突', () => {
    const board = emptyBoard()
    for (let c = 0; c < 9; c++) board[c] = c + 1
    const clue = {
      top: new Array(9).fill(0),
      bottom: new Array(9).fill(0),
      left: new Array(9).fill(0),
      right: new Array(9).fill(0),
    }
    clue.left[0] = 5
    const conflicts = findConflicts(board, { skyscrapers: clue })
    expect(conflicts.size).toBe(9)
    clue.left[0] = 9 // 1~9 从左看正好能看到 9 层
    expect(findConflicts(board, { skyscrapers: clue }).size).toBe(0)
  })

  it('等差:每条线段都是同一行/列的等差数列,题目唯一解', () => {
    const { puzzle, solution, arith } = generatePuzzle('MEDIUM', seeded(92), { variant: 'ARITHMETIC' })
    expect(isValidArithPaths(arith)).toBe(true)
    expect(arith.length).toBeGreaterThan(0)
    for (const path of arith) {
      const values = path.map((cell) => solution[cell])
      const step = values[1] - values[0]
      expect(step).not.toBe(0)
      for (let i = 2; i < values.length; i++) expect(values[i] - values[i - 1]).toBe(step)
    }
    expect(countSolutions(puzzle, 2, { arith })).toBe(1)
    expect(isSolved(solution, { arith })).toBe(true)
  })

  it('等差冲突:已填线段不成等差时整条线标冲突', () => {
    const board = emptyBoard()
    board[0] = 1
    board[1] = 2
    board[2] = 4
    const conflicts = findConflicts(board, { arith: [[0, 1, 2]] })
    expect(conflicts.has(0)).toBe(true)
    expect(conflicts.has(1)).toBe(true)
    expect(conflicts.has(2)).toBe(true)

    board[2] = 3 // 1,2,3 公差 1
    expect(findConflicts(board, { arith: [[0, 1, 2]] }).size).toBe(0)
  })

  it('回文:每条线上对称格数字相同,题目唯一解', () => {
    const { puzzle, solution, palindromes } = generatePuzzle('MEDIUM', seeded(93), { variant: 'PALINDROME' })
    expect(isValidPalindromePaths(palindromes)).toBe(true)
    expect(palindromes.length).toBeGreaterThan(0)
    for (const path of palindromes) {
      for (let i = 0, j = path.length - 1; i < j; i++, j--) expect(solution[path[i]]).toBe(solution[path[j]])
    }
    expect(countSolutions(puzzle, 2, { palindromes })).toBe(1)
    expect(isSolved(solution, { palindromes })).toBe(true)
  })

  it('回文冲突:对称格不同号会被标冲突', () => {
    const board = emptyBoard()
    board[0] = 3
    board[2] = 4
    const conflicts = findConflicts(board, { palindromes: [[0, 1, 2]] })
    expect(conflicts.has(0)).toBe(true)
    expect(conflicts.has(2)).toBe(true)
    expect(conflicts.has(1)).toBe(false)
  })

  it('线段结构校验挡脏数据', () => {
    const blank = () => new Array(9).fill(0)
    expect(isValidSkyscrapers(null)).toBe(false)
    expect(isValidSkyscrapers({ top: blank(), bottom: blank(), left: blank(), right: blank() })).toBe(false) // 一条提示都没有
    expect(isValidSkyscrapers({ top: new Array(8).fill(0), bottom: blank(), left: blank(), right: blank() })).toBe(false)
    const clue = { top: blank(), bottom: blank(), left: blank(), right: blank() }
    clue.left[0] = 4
    clue.top[2] = 3
    clue.right[8] = 2
    clue.bottom[5] = 1
    expect(isValidSkyscrapers(clue)).toBe(true)

    expect(isValidArithPaths([[0, 1, 2]])).toBe(true)
    expect(isValidArithPaths([[0, 9, 18]])).toBe(true)
    expect(isValidArithPaths([[0, 1, 9]])).toBe(false) // 折线不是等差线
    expect(isValidArithPaths([[0, 1]])).toBe(false)
    expect(
      isValidArithPaths([
        [0, 1, 2],
        [2, 3, 4],
      ]),
    ).toBe(false) // 重叠

    expect(isValidPalindromePaths([[0, 1, 10]])).toBe(true) // 回文可以折线
    expect(isValidPalindromePaths([[0, 1, 2]])).toBe(true)
    expect(
      isValidPalindromePaths([
        [0, 1, 2],
        [1, 2, 3],
      ]),
    ).toBe(false)
  })
})

describe('数独变体(九龙/不连续)', () => {
  it('两种新变体都登记在 VARIANT_KEYS 里', () => {
    for (const key of ['DRAGON', 'NON_CONSECUTIVE']) expect(VARIANT_KEYS).toContain(key)
  })

  it('九龙数独:九条龙形额外区各 9 格、连通且覆盖全盘,题目唯一解', () => {
    const groups = extraGroupsFor('DRAGON')
    expect(groups).toHaveLength(9)
    const seen = new Set()
    for (const cells of groups) {
      expect(cells).toHaveLength(9)
      for (const cell of cells) {
        expect(seen.has(cell)).toBe(false)
        seen.add(cell)
      }
      // 连通性:从首格出发沿上下左右能走到每条龙的每一格
      const members = new Set(cells)
      const stack = [cells[0]]
      const walked = new Set(stack)
      while (stack.length) {
        const cell = stack.pop()
        const row = Math.floor(cell / 9)
        const col = cell % 9
        const near = []
        if (row > 0) near.push(cell - 9)
        if (row < 8) near.push(cell + 9)
        if (col > 0) near.push(cell - 1)
        if (col < 8) near.push(cell + 1)
        for (const next of near) {
          if (!members.has(next) || walked.has(next)) continue
          walked.add(next)
          stack.push(next)
        }
      }
      expect(walked.size).toBe(9)
    }
    expect(seen.size).toBe(CELLS)

    const { puzzle, solution } = generatePuzzle('MEDIUM', seeded(91), { variant: 'DRAGON' })
    for (const cells of groups) expect(new Set(cells.map((cell) => solution[cell])).size).toBe(9)
    expect(countSolutions(puzzle, 2, { extraGroups: groups })).toBe(1)
    expect(isSolved(solution, { extraGroups: groups })).toBe(true)
  })

  it('九龙冲突:龙形区内同号会被标冲突', () => {
    const group = extraGroupsFor('DRAGON')[0]
    const board = emptyBoard()
    board[group[0]] = 5
    board[group[1]] = 5
    const conflicts = findConflicts(board, { extraGroups: extraGroupsFor('DRAGON') })
    expect(conflicts.has(group[0])).toBe(true)
    expect(conflicts.has(group[1])).toBe(true)
  })

  it('不连续数独:终盘相邻格都不相差 1,题目唯一解', () => {
    const { puzzle, solution, edges } = generatePuzzle('MEDIUM', seeded(93), { variant: 'NON_CONSECUTIVE' })
    expect(isValidEdges(edges)).toBe(true)
    expect(edges).toHaveLength(144)
    for (const edge of edges) {
      expect(edge.rel).toBe(EDGE_REL.NOT_CONSECUTIVE)
      expect(Math.abs(solution[edge.a] - solution[edge.b])).not.toBe(1)
    }
    expect(countSolutions(puzzle, 2, { edges })).toBe(1)
    expect(isSolved(solution, { edges })).toBe(true)
  })

  it('不连续冲突:相邻格差 1 会被标冲突', () => {
    const { edges } = generatePuzzle('EASY', seeded(94), { variant: 'NON_CONSECUTIVE' })
    const board = emptyBoard()
    board[0] = 3
    board[1] = 4
    const conflicts = findConflicts(board, { edges })
    expect(conflicts.has(0)).toBe(true)
    expect(conflicts.has(1)).toBe(true)
  })
})
