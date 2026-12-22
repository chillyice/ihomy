import { beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({
  get: vi.fn(),
  android: vi.fn(),
  ios: vi.fn(),
  page: vi.fn(),
  shell: vi.fn(),
  webInfo: vi.fn(),
  peek: vi.fn(),
  stage: vi.fn(),
  queryApk: vi.fn(),
  startApk: vi.fn(),
  autoInstall: vi.fn(),
  getAuto: vi.fn(),
  present: vi.fn(),
  wifi: vi.fn(),
  findIos: vi.fn(),
  openIos: vi.fn(),
  iosAuto: vi.fn(),
  webState: {
    checking: false,
    downloading: false,
    pendingVersion: '',
    failedVersion: '',
    issue: '',
    supported: true,
    auto: true,
  },
}))
vi.mock('@/api/request', () => ({ default: { get: mocks.get } }))
vi.mock('@/utils/assetUrl', () => ({ serverUrl: (path) => 'https://ihomy.top' + path }))
vi.mock('@/utils/platform', () => ({
  getWebVersion: mocks.page,
  isAndroidApp: mocks.android,
  isIOSApp: mocks.ios,
}))
vi.mock('./version', () => ({ getAppVersion: mocks.shell }))
vi.mock('./updater', () => ({
  autoInstallApk: mocks.autoInstall,
  getAutoUpdate: mocks.getAuto,
  getWebInfo: mocks.webInfo,
  queryApkDownload: mocks.queryApk,
  startApkDownload: mocks.startApk,
}))
vi.mock('./webUpdate', () => ({
  peekWebUpdate: mocks.peek,
  stageWebRelease: mocks.stage,
  webUpdateState: mocks.webState,
}))
vi.mock('./wifi', () => ({ onWifi: mocks.wifi }))
vi.mock('./appUpdate', () => ({ presentAppUpdate: mocks.present }))
vi.mock('./iosUpdate', () => ({
  findIosUpdate: mocks.findIos,
  iosAutoCheckEnabled: mocks.iosAuto,
  openIosUpdate: mocks.openIos,
}))

const manifest = {
  version: 'V18.5',
  minShell: 'V18.2',
  minIOS: 'V18.1',
  sha256: 'a'.repeat(64),
  size: 1000,
  signature: 'signed',
}

beforeEach(() => {
  vi.resetModules()
  vi.resetAllMocks()
  const store = new Map()
  vi.stubGlobal('localStorage', { getItem: (key) => store.get(key) ?? null, setItem: (key, value) => store.set(key, value) })
  Object.assign(mocks.webState, { checking: false, downloading: false, pendingVersion: '', issue: '' })
  mocks.android.mockReturnValue(true)
  mocks.ios.mockReturnValue(false)
  mocks.page.mockReturnValue('V18.2')
  mocks.shell.mockResolvedValue('18.2')
  mocks.webInfo.mockResolvedValue({
    signedUpdates: true,
    pendingVersion: '',
    failedVersion: '',
  })
  mocks.peek.mockResolvedValue({ status: 'available', manifest })
  mocks.stage.mockResolvedValue(manifest.version)
  mocks.queryApk.mockResolvedValue(null)
  mocks.startApk.mockResolvedValue({ id: 1, file: 'ihomy-V19.0.apk' })
  mocks.autoInstall.mockResolvedValue()
  mocks.getAuto.mockResolvedValue({ enabled: true, deviceOwner: false })
  mocks.present.mockResolvedValue(true)
  mocks.wifi.mockResolvedValue(true)
  mocks.get.mockResolvedValue({
    version: 'V19.0',
    url: '/files/app/ihomy-V19.0.apk',
    notes: '',
    minSupported: 'V18.0',
    web: null,
  })
})

describe('应用更新中心', () => {
  it('检查发现热更新时按钮可下载，下载后进入待启动', async () => {
    const { checkForUpdate, downloadUpdate, updateCenterState } = await import('./updateCenter')
    const target = await checkForUpdate()
    expect(target).toMatchObject({ kind: 'web', version: 'V18.5' })
    expect(updateCenterState).toMatchObject({ phase: 'available' })

    expect(await downloadUpdate()).toBe(true)
    expect(mocks.stage).toHaveBeenCalledWith(manifest)
    expect(mocks.present).not.toHaveBeenCalled()
    expect(updateCenterState).toMatchObject({ phase: 'downloaded', target: { kind: 'pending', version: 'V18.5' } })
  })

  it('低于最低支持版本时强制装安装包，热更新让路', async () => {
    mocks.shell.mockResolvedValue('18.1')
    mocks.get.mockResolvedValue({
      version: 'V19.0',
      url: '/files/app/ihomy-V19.0.apk',
      notes: 'fix',
      minSupported: 'V18.2',
      web: null,
    })
    const { checkForUpdate } = await import('./updateCenter')
    const target = await checkForUpdate()
    expect(target).toMatchObject({ kind: 'apk', version: 'V19.0', required: true })
    expect(mocks.peek).not.toHaveBeenCalled()
  })

  it('热更新不满足壳要求时回落到安装包，下载走安装包通道', async () => {
    mocks.peek.mockResolvedValue({ status: 'requiresShell', manifest })
    const { checkForUpdate, downloadUpdate } = await import('./updateCenter')
    const target = await checkForUpdate()
    expect(target).toMatchObject({ kind: 'apk', required: false, version: 'V19.0' })
    expect(await downloadUpdate()).toBe(true)
    expect(mocks.present).toHaveBeenCalledWith(
      expect.objectContaining({ version: 'V19.0' }),
      { kind: 'apk', required: false, version: 'V19.0' },
      { interactive: true, autoStart: true },
    )
  })

  it('非 Wi-Fi 不自动检查，Wi-Fi 下后台静默下载安装包且不弹窗', async () => {
    mocks.webInfo.mockResolvedValue(null)
    mocks.wifi.mockResolvedValue(false)
    const { autoCheckUpdate } = await import('./updateCenter')
    expect(await autoCheckUpdate({ force: true })).toBe('no-wifi')
    expect(mocks.get).not.toHaveBeenCalled()

    mocks.wifi.mockResolvedValue(true)
    expect(await autoCheckUpdate({ force: true })).toBe('downloading')
    expect(mocks.startApk).toHaveBeenCalledWith({
      url: 'https://ihomy.top/files/app/ihomy-V19.0.apk',
      file: 'ihomy-V19.0.apk',
      silent: true,
    })
    expect(mocks.present).not.toHaveBeenCalled()
  })

  it('Wi-Fi 自动更新优先静默暂存热更新', async () => {
    const { autoCheckUpdate } = await import('./updateCenter')
    expect(await autoCheckUpdate({ force: true })).toBe('staged')
    expect(mocks.stage).toHaveBeenCalledWith(manifest)
    expect(mocks.startApk).not.toHaveBeenCalled()
    expect(mocks.present).not.toHaveBeenCalled()
  })

  it('已下载好的安装包在自动流程里交给原生自动安装', async () => {
    mocks.webInfo.mockResolvedValue(null)
    mocks.queryApk.mockResolvedValue({ file: 'ihomy-V19.0.apk', status: 'SUCCESSFUL', size: 2 * 1024 * 1024 })
    const { autoCheckUpdate } = await import('./updateCenter')
    expect(await autoCheckUpdate({ force: true })).toBe('ready')
    expect(mocks.autoInstall).toHaveBeenCalledWith('ihomy-V19.0.apk')
    expect(mocks.startApk).not.toHaveBeenCalled()
  })

  it('关闭自动更新后不检查也不下载', async () => {
    mocks.getAuto.mockResolvedValue({ enabled: false, deviceOwner: false })
    const { autoCheckUpdate } = await import('./updateCenter')
    expect(await autoCheckUpdate({ force: true })).toBe('disabled')
    expect(mocks.get).not.toHaveBeenCalled()
  })
})
