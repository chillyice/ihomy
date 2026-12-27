import { describe, it, expect } from 'vitest'
import { readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'

// 统一游戏外壳守门(docs/UI设计提示词.md §43):
//   1) 每个游戏页要么已经迁到 GameShell,要么在「未迁移」名单里显式挂号 —— 新页面必须做选择;
//   2) 已迁移的页面不许再自己拼 PageToolbar / GameHeader / game-topbar,也不许写 calc(100dvh - Npx);
//   3) 外壳样式唯一来源是 main.css 的「统一游戏外壳」段。
// 每批迁移完成后,把该文件从 PENDING 挪到 MIGRATED,PENDING 只减不增。
const SRC = join(fileURLToPath(new URL('.', import.meta.url)), '..', '..')
const GAME_DIR = join(SRC, 'views/games')
const CARDS_DIR = join(GAME_DIR, 'cards')
/** iframe 转自研的开源小游戏组件(gameShellAdoption 同样要求进外壳) */
const EMBEDDED_DIR = join(GAME_DIR, 'embedded')

/** 已迁到 GameShell 的游戏页(全部自研舞台页;P9/P10 的 embed 本地化组件同批登记) */
const MIGRATED = [
  'ArrowEscape.vue',
  'Baohuang.vue',
  'BubbleGame.vue',
  'Cards.vue',
  'ChineseCheckers.vue',
  'Doudizhu.vue',
  'EightBall.vue',
  'Embermoon.vue',
  'EmbedGame.vue',
  'Game2048.vue',
  'Gomoku.vue',
  'Gouji.vue',
  'Guandan.vue',
  'Homestead.vue',
  'Huarong.vue',
  'Ludo.vue',
  'Mahjong.vue',
  'Mahjong3d.vue',
  'Match3Game.vue',
  'Minesweeper.vue',
  'PetLinkLink.vue',
  'ReversiGame.vue',
  'Runway52.vue',
  'Snake.vue',
  'SnakeMatch.vue',
  'Sudoku.vue',
  'Tetris.vue',
  'TrexGame.vue',
  'WebGame.vue',
  'XiangqiGame.vue',
]

/** 尚未迁移(按计划分批进行);不是游戏舞台的页面归 EXEMPT */
const PENDING = []

/** 不是游戏舞台:大厅/房间/详情/播放器分发/桌面下载/模拟器 */
const EXEMPT = ['DesktopGame.vue', 'EmulatorPlayer.vue', 'GamePlayer.vue', 'GameRoom.vue', 'Games.vue', 'MatchDetail.vue']

/** 纸牌三桌与其翻面子件由 Cards.vue 承载,随 Cards.vue 一起迁移(CardDragGhost 走下方显式例外) */
const CARD_BOARD = ['CardFlip.vue', 'FreeCellBoard.vue', 'KlondikeBoard.vue', 'SpiderBoard.vue']

const read = (file) => readFileSync(file, 'utf8')
const vueFiles = (dir) => readdirSync(dir).filter((n) => n.endsWith('.vue'))

/** 页面在 views/games 之外时按 embedded/ 解析(MIGRATED 名单同时覆盖两处) */
const stagePath = (name) => {
  if (name === 'EightBall.vue') return join(SRC, 'components/games/EightBallTable.vue')
  try {
    readFileSync(join(GAME_DIR, name))
    return join(GAME_DIR, name)
  } catch {
    return join(EMBEDDED_DIR, name)
  }
}

describe('统一游戏外壳守门', () => {
  it('每个游戏页都必须在迁移名单里挂号', () => {
    const known = new Set([...MIGRATED, ...PENDING, ...EXEMPT, ...CARD_BOARD])
    const unknown = [...vueFiles(GAME_DIR), ...vueFiles(CARDS_DIR), ...vueFiles(EMBEDDED_DIR)].filter(
      (name) => !known.has(name) && !(name === 'CardDragGhost.vue'),
    )
    expect(unknown, `新游戏页请决定是否用 GameShell 并登记到本文件:\n${unknown.join('\n')}`).toEqual([])
  })

  it('八球切换房间时重建对局舞台', () => {
    const src = read(join(GAME_DIR, 'EightBall.vue'))
    expect(src).toContain("import EightBallTable from '@/components/games/EightBallTable.vue'")
    expect(src).toMatch(/<EightBallTable\b[^>]*:key="[^"]*route\.query\.room/)
  })

  it('已迁移页不再自己拼头部,也不用魔法数算高度', () => {
    for (const name of MIGRATED) {
      const src = read(stagePath(name))
      expect(src, `${name} 应使用 GameShell`).toContain("from '@/components/games/GameShell.vue'")
      expect(src, `${name} 不应再引入 PageToolbar`).not.toContain('components/PageToolbar.vue')
      expect(src, `${name} 不应再引入 GameHeader`).not.toContain('components/games/GameHeader.vue')
      expect(src, `${name} 不应再写 game-topbar`).not.toContain('game-topbar')
      expect(src, `${name} 不要再用 calc(100dvh - Npx) 猜高度,改用 --gs-h`).not.toMatch(/calc\(\s*100dvh\s*-/)
    }
  })

  it('带「新游戏」键的页面必须声明进行中确认', () => {
    // 外壳在 new-game-confirm 为真时先弹确认框;不声明就会一键清掉进行中的对局
    for (const name of MIGRATED) {
      const src = read(stagePath(name))
      if (!src.includes(':new-game=')) continue
      expect(src, `${name} 的「新游戏」要配 :new-game-confirm,否则进行中的对局会被直接重开`).toMatch(/:new-game-confirm="/)
    }
  })

  it('数独首次开局弹窗允许直接返回上级，重开的弹窗可以取消', () => {
    const sudoku = read(stagePath('Sudoku.vue'))
    expect(sudoku).toContain(':closable="chooserClosable"')
    const firstVisitActions = sudoku.match(/<template v-if="!chooserClosable" #extra>([\s\S]*?)<\/template>/)?.[1]
    expect(firstVisitActions).toMatch(/<el-button\b[^>]*\bdata-back-to-parent\b[^>]*@click="navigateBack\(router\)"/)
  })

  it('全屏时「新游戏」确认框挂回整页,不挂 body', () => {
    // 全屏元素(body 之外)才是被绘制的范围,消息框默认挂 body 会看不见
    const shell = read(join(SRC, 'components/games/GameShell.vue'))
    expect(shell).toMatch(/ElMessageBox\.confirm[\s\S]*?appendTo:\s*isFullscreen\.value\s*\?\s*pageEl\.value/)
  })

  it('全屏舞台里的命令式弹层都走全屏兼容封装', () => {
    // 元素级全屏下 body 不在绘制范围;直接从 element-plus 导入的 ElMessage/ElMessageBox/ElNotification
    // 默认挂 body,全屏时看不见,必须经 utils/overlayFeedback 自动挂回全屏元素。
    const files = []
    const walk = (dir) =>
      readdirSync(dir, { withFileTypes: true }).forEach((entry) => {
        const file = join(dir, entry.name)
        if (entry.isDirectory()) walk(file)
        else if (/\.(vue|js)$/.test(entry.name) && !entry.name.endsWith('.spec.js')) files.push(file)
      })
    walk(GAME_DIR)
    walk(join(SRC, 'components/games'))
    for (const extra of [
      join(SRC, 'composables/useGameRoomPlay.js'),
      join(SRC, 'views/tools/FlashPlayer.vue'),
      join(SRC, 'api/request.js'),
      join(SRC, 'stores/sync.js'),
      join(SRC, 'stores/call.js'),
      join(SRC, 'utils/chatShare.js'),
      join(SRC, 'native/shareOut.js'),
      join(SRC, 'native/appUpdate.js'),
      join(SRC, 'native/call.js'),
      join(SRC, 'native/links.js'),
      join(SRC, 'native/network.js'),
      join(SRC, 'native/reminders.js'),
    ])
      files.push(extra)
    const directImport = /import\s*\{[^}]*\bEl(?:Message|MessageBox|Notification)\b[^}]*\}\s*from\s*['"]element-plus['"]/
    for (const file of [...new Set(files)]) {
      expect(read(file), `${file} 应从 @/utils/overlayFeedback 导入命令式弹层`).not.toMatch(directImport)
    }
  })

  it('全屏游戏页与调试面板的下拉层不默认挂 body', () => {
    const files = [
      ...MIGRATED.map(stagePath),
      join(GAME_DIR, 'homestead/DevPanel.vue'),
      join(SRC, 'components/games/GameSetupDialog.vue'),
      join(SRC, 'components/games/GameScoreShare.vue'),
    ]
    for (const file of files) {
      for (const tag of read(file).match(/<el-select\b[\s\S]*?>/g) || []) {
        expect(tag, `${file} 的 el-select 需 :teleported="!isFullscreen" 之类的全屏守卫`).toMatch(/:teleported=/)
      }
    }
  })

  it('外壳样式唯一来源是 main.css 的统一游戏外壳段', () => {
    const css = read(join(SRC, 'styles/main.css'))
    for (const sel of ['.page.game-shell', '.gs-head', '.gs-controls', '.gs-body']) {
      expect(css, `main.css 缺少 ${sel}`).toContain(sel)
    }
    for (const token of ['--gs-pad', '--gs-gap', '--gs-head-h', '--gs-control-h', '--gs-radius']) {
      expect(css, `main.css 缺少 ${token}`).toContain(token)
    }
    // 外壳通过实测把游戏区尺寸写成 CSS 变量
    const shell = read(join(SRC, 'components/games/GameShell.vue'))
    expect(shell).toContain('--gs-w')
    expect(shell).toContain('--gs-h')
  })
})
