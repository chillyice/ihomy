import { describe, it, expect } from 'vitest'
import {
  parseVersion,
  compareVersion,
  apkFileName,
  webFileName,
  updatePlan,
  chooseUpdate,
  iosCandidates,
  iosBuildUrl,
  formatBytes,
  downloadPercent,
  webRefreshNeeded,
} from './appUpdate'

describe('iOS 个人版更新候选', () => {
  const now = Date.parse('2026-12-18T12:00:00Z')
  const ref = { id: 501, repository_id: 1, head_repository_id: 1, head_branch: 'codex/ios-ipa', head_sha: 'a'.repeat(40) }
  const artifact = { name: 'ihomy-ios-V18.10-7-unsigned', expired: false, expires_at: '2026-12-24T12:00:00Z', workflow_run: ref }
  const repo = { full_name: 'chillyice/ihomy' }
  const run = {
    ...ref,
    repository: repo,
    head_repository: repo,
    event: 'push',
    run_number: 7,
    status: 'completed',
    conclusion: 'success',
    path: '.github/workflows/ios-ipa.yml',
    html_url: 'https://other.invalid/build',
  }

  it('兼容 iOS 原生版本与构建版本，按数字排序，跳过同版和降级', () => {
    const list = [9, 8, 11, 10, 7].map((n) => ({ ...artifact, name: 'ihomy-ios-V18.' + n + '-7-unsigned' }))
    for (const current of ['18.8', 'V18.8']) {
      expect(iosCandidates(current, list, now).map((x) => x.version)).toEqual(['V18.11', 'V18.10', 'V18.9'])
    }
    expect(iosCandidates('unknown', list, now)).toEqual([])
  })

  it('拒绝过期、旧命名、非法分支和外仓产物', () => {
    const invalid = [
      { expired: true },
      { expires_at: new Date(now).toISOString() },
      { name: 'ihomy-ios-7-unsigned' },
      { name: 'ihomy-ios-V18.10-7-unsigned.zip' },
      { workflow_run: { ...ref, head_branch: 'other' } },
      { workflow_run: { ...ref, head_repository_id: 2 } },
      { workflow_run: { ...ref, id: '501/other' } },
    ]
    expect(
      iosCandidates(
        '18.1',
        invalid.map((x) => ({ ...artifact, ...x })),
        now,
      ),
    ).toEqual([])
  })

  it('仅打开受信构建地址，拒绝失败或不匹配的工作流', () => {
    const [candidate] = iosCandidates('18.1', [artifact], now)
    expect(iosBuildUrl(candidate, run)).toBe('https://github.com/chillyice/ihomy/actions/runs/501')
    for (const bad of [
      { event: 'pull_request' },
      { status: 'pending' },
      { conclusion: 'failure' },
      { head_repository: { full_name: 'fork/ihomy' } },
      { head_branch: 'main' },
      { id: 502 },
      { head_sha: 'b'.repeat(40) },
      { run_number: 8 },
      { path: '.github/workflows/ci.yml' },
    ]) {
      expect(iosBuildUrl(candidate, { ...run, ...bad })).toBe('')
    }
  })
})

describe('parseVersion 版本号解析', () => {
  it('标准形态 V<主>.<次>', () => {
    expect(parseVersion('V11.84')).toEqual({ major: 11, minor: 84 })
    expect(parseVersion('  v9.3 ')).toEqual({ major: 9, minor: 3 })
  })

  it('不合法一律 null(宁漏不误)', () => {
    expect(parseVersion('V11')).toBeNull()
    expect(parseVersion('11.84')).toBeNull()
    expect(parseVersion('V11.84.1')).toBeNull()
    expect(parseVersion('')).toBeNull()
    expect(parseVersion(null)).toBeNull()
  })
})

describe('compareVersion 版本比较', () => {
  it('主版本优先于次版本', () => {
    expect(compareVersion('V12.0', 'V11.99')).toBe(1)
    expect(compareVersion('V11.99', 'V12.0')).toBe(-1)
  })

  it('同主版本比次版本', () => {
    expect(compareVersion('V11.83', 'V11.84')).toBe(-1)
    expect(compareVersion('V11.84', 'V11.84')).toBe(0)
    expect(compareVersion('V11.85', 'V11.84')).toBe(1)
  })

  it('任一侧非法返回 null', () => {
    expect(compareVersion('V11.84', 'abc')).toBeNull()
  })
})

describe('apkFileName 安装包缓存文件名', () => {
  it('版本号合法时给出纯文件名', () => {
    expect(apkFileName('V11.84')).toBe('ihomy-V11.84.apk')
  })

  it('版本号非法时返回空串(调用方据此放弃下载)', () => {
    expect(apkFileName('latest')).toBe('')
  })
})

describe('webFileName Web 资源包缓存文件名', () => {
  it('版本号合法时给出纯文件名', () => {
    expect(webFileName('V17.98')).toBe('ihomy-web-V17.98.zip')
  })

  it('版本号非法时返回空串', () => {
    expect(webFileName('latest')).toBe('')
    expect(webFileName('')).toBe('')
  })
})

describe('chooseUpdate 分级更新判定', () => {
  const web = (version, minShell = 'V17.84') => ({ version, minShell, sha256: 'a'.repeat(64), size: 1000 })

  it('APK 与 web 都有新版时优先走热更新', () => {
    expect(
      chooseUpdate({
        shellVersion: 'V17.84',
        pageVersion: 'V17.84',
        apkLatest: 'V17.90',
        minSupported: 'V17.80',
        web: web('V17.95'),
      }),
    ).toEqual({ kind: 'web', required: false, version: 'V17.95' })
  })

  it('热更新不满足条件时回落到安装包', () => {
    expect(
      chooseUpdate({
        shellVersion: 'V17.84',
        pageVersion: 'V17.84',
        apkLatest: 'V17.99',
        minSupported: 'V17.80',
        web: web('V18.0', 'V17.99'),
      }),
    ).toEqual({ kind: 'apk', required: false, version: 'V17.99' })
  })

  it('低于最低支持版本时标记强制更新', () => {
    expect(
      chooseUpdate({
        shellVersion: 'V17.70',
        pageVersion: 'V17.70',
        apkLatest: 'V17.90',
        minSupported: 'V17.80',
        web: web('V17.95'),
      }),
    ).toEqual({ kind: 'apk', required: true, version: 'V17.90' })
  })

  it('壳已是最新 APK,web 更新且壳满足 minShell:走小更新', () => {
    expect(
      chooseUpdate({
        shellVersion: 'V17.84',
        pageVersion: 'V17.84',
        apkLatest: 'V17.84',
        web: web('V17.98', 'V17.84'),
      }),
    ).toEqual({ kind: 'web', required: false, version: 'V17.98' })
  })

  it('已热更到更高页面版本:不重复提示', () => {
    expect(
      chooseUpdate({
        shellVersion: 'V17.84',
        pageVersion: 'V17.98',
        apkLatest: 'V17.84',
        web: web('V17.98'),
      }),
    ).toEqual({ kind: 'none', required: false, version: '' })
    expect(
      chooseUpdate({
        shellVersion: 'V17.84',
        pageVersion: 'V17.99',
        apkLatest: 'V17.84',
        web: web('V17.98'),
      }),
    ).toEqual({ kind: 'none', required: false, version: '' })
  })

  it('页面热更版本低于 web 最新版:继续小更新', () => {
    expect(
      chooseUpdate({
        shellVersion: 'V17.84',
        pageVersion: 'V17.98',
        apkLatest: 'V17.84',
        web: web('V17.99'),
      }),
    ).toEqual({ kind: 'web', required: false, version: 'V17.99' })
  })

  it('壳版本低于 web.minShell:不推小更新', () => {
    expect(
      chooseUpdate({
        shellVersion: 'V17.84',
        pageVersion: 'V17.84',
        apkLatest: 'V17.84',
        web: web('V18.0', 'V17.99'),
      }),
    ).toEqual({ kind: 'none', required: false, version: '' })
  })

  it('老壳不支持热更(webSupported=false):忽略 web 信息', () => {
    expect(
      chooseUpdate({
        shellVersion: 'V17.84',
        pageVersion: 'V17.84',
        apkLatest: 'V17.84',
        web: web('V17.98'),
        webSupported: false,
      }),
    ).toEqual({ kind: 'none', required: false, version: '' })
  })

  it('服务端没有 APK 信息但 web 可用:仍按 web 判定', () => {
    expect(
      chooseUpdate({
        shellVersion: 'V17.84',
        pageVersion: 'V17.84',
        apkLatest: '',
        web: web('V17.98'),
      }),
    ).toEqual({ kind: 'web', required: false, version: 'V17.98' })
  })

  it('壳版本解析失败:不下结论', () => {
    expect(
      chooseUpdate({
        shellVersion: 'unknown',
        pageVersion: 'unknown',
        apkLatest: 'V17.90',
        web: web('V17.98'),
      }).kind,
    ).toBe('unknown')
  })

  it('web 信息不合法:忽略且不误报更新', () => {
    expect(
      chooseUpdate({
        shellVersion: 'V17.84',
        pageVersion: 'V17.84',
        apkLatest: 'V17.84',
        web: { version: 'V17.98', minShell: 'bad' },
      }),
    ).toEqual({ kind: 'none', required: false, version: '' })
    expect(
      chooseUpdate({
        shellVersion: 'V17.84',
        pageVersion: 'V17.84',
        apkLatest: 'V17.84',
        web: null,
      }),
    ).toEqual({ kind: 'none', required: false, version: '' })
  })

  it('壳版本比服务端 APK 新(开发自装包):不降级,但可走 web 更新', () => {
    expect(
      chooseUpdate({
        shellVersion: 'V17.90',
        pageVersion: 'V17.90',
        apkLatest: 'V17.84',
        web: web('V17.91', 'V17.84'),
      }),
    ).toEqual({ kind: 'web', required: false, version: 'V17.91' })
  })
})

describe('updatePlan 更新必要性判定', () => {
  it('已是最新:不打扰', () => {
    expect(updatePlan({ current: 'V11.84', latest: 'V11.84', minSupported: 'V11.80' })).toEqual({
      kind: 'none',
      required: false,
    })
  })

  it('有新版本但仍受支持:可选更新', () => {
    expect(updatePlan({ current: 'V11.82', latest: 'V11.84', minSupported: 'V11.80' })).toEqual({
      kind: 'optional',
      required: false,
    })
  })

  it('低于最低支持版本:强制更新', () => {
    expect(updatePlan({ current: 'V11.79', latest: 'V11.84', minSupported: 'V11.80' })).toEqual({
      kind: 'required',
      required: true,
    })
  })

  it('没配最低支持版本时只做可选更新', () => {
    expect(updatePlan({ current: 'V11.20', latest: 'V11.84' })).toEqual({ kind: 'optional', required: false })
  })

  it('版本号解析失败时不下结论', () => {
    expect(updatePlan({ current: 'unknown', latest: 'V11.84' }).kind).toBe('unknown')
    expect(updatePlan({}).kind).toBe('unknown')
  })

  it('服务端版本低于本机(开发自装包):不提示降级', () => {
    expect(updatePlan({ current: 'V11.90', latest: 'V11.84' }).kind).toBe('none')
  })
})

describe('webRefreshNeeded 网页端新版本提示', () => {
  it('服务端版本更高才提示刷新', () => {
    expect(webRefreshNeeded({ server: 'V12.13', current: 'V12.12' })).toBe(true)
    expect(webRefreshNeeded({ server: 'V13.1', current: 'V12.99' })).toBe(true)
  })

  it('同版本或本机更新时不提示', () => {
    expect(webRefreshNeeded({ server: 'V12.12', current: 'V12.12' })).toBe(false)
    expect(webRefreshNeeded({ server: 'V12.10', current: 'V12.12' })).toBe(false)
  })

  it('任一侧解析失败(dev/unknown)不提示', () => {
    expect(webRefreshNeeded({ server: 'unknown', current: 'V12.12' })).toBe(false)
    expect(webRefreshNeeded({ server: 'V12.13', current: undefined })).toBe(false)
    expect(webRefreshNeeded({})).toBe(false)
  })
})

describe('formatBytes 体积文案', () => {
  it('MB / KB 两档', () => {
    expect(formatBytes(54379554)).toBe('51.9 MB')
    expect(formatBytes(2048)).toBe('2 KB')
    expect(formatBytes(0)).toBe('0 MB')
    expect(formatBytes(undefined)).toBe('0 MB')
  })
})

describe('downloadPercent 下载进度', () => {
  it('按已下载/总量四舍五入', () => {
    expect(downloadPercent(0, 100)).toBe(0)
    expect(downloadPercent(25, 100)).toBe(25)
    expect(downloadPercent(54, 100)).toBe(54)
  })

  it('封顶 99:100% 留给「确认成功」由调用方置位', () => {
    expect(downloadPercent(100, 100)).toBe(99)
    expect(downloadPercent(200, 100)).toBe(99)
  })

  it('总量未知返回 null(界面不显示百分比)', () => {
    expect(downloadPercent(10, 0)).toBeNull()
    expect(downloadPercent(10, -1)).toBeNull()
    expect(downloadPercent(10, undefined)).toBeNull()
  })

  it('已下载字节非法按 0 处理', () => {
    expect(downloadPercent(-5, 100)).toBe(0)
    expect(downloadPercent(undefined, 100)).toBe(0)
  })
})
