// 原生能力总入口:只在壳内由 App.vue 懒加载调用;所有子模块再各自按需 import,
// 保证 Capacitor 运行时代码不进入 Web 首屏包。
import { isIOSApp, isNativeApp } from '@/utils/platform'

let booted = null

export function bootNative() {
  if (!isNativeApp()) return Promise.resolve()
  if (!booted) {
    booted = Promise.allSettled([
      import('./device').then((m) => m.installDevice()),
      import('./kitchenTimer').then((m) => m.installTimer()),
      isIOSApp() && import('./callActivity').then((m) => m.installCallActivity()),
      import('./backButton').then((m) => m.initBackButton()),
      import('./statusBar').then((m) => m.initStatusBar()),
      import('./links').then((m) => m.installLinkHandler()),
      import('./network').then((m) => m.initNetworkStatus()),
      import('./credentials').then((m) => m.installCredentialShim()),
      // 诊断采集尽早装:越早接管,启动期前端报错越不会漏
      import('./diagnostics').then((m) => m.installDiagnostics()),
      import('./deeplink').then((m) => m.initDeeplink()),
      import('./reminders').then((m) => m.initReminders()),
      import('./appLock').then((m) => m.installAppLock()),
      import('./widgets').then((m) => m.installWidgetBridge()),
      // 后台消息提醒:登录且开关打开时拉起前台服务(依赖上一条先下发 WIDGET 令牌)
      import('./live').then((m) => m.installLiveService()),
      import('./shareInbox').then((m) => m.initShareInbox()),
      // 触觉反馈:先加载插件出口,首次勾选/长按不用等动态 import
      import('./haptics'),
      // 相册自动备份:回前台/启动时按开关补传手机新照片
      import('./photoBackup').then((m) => m.installPhotoBackup()),
      // 绑定本人账号，退出或换号时停用健康同步。
      isIOSApp()
        ? import('./appleHealth').then((m) => m.installAppleHealthBridge())
        : import('./health').then((m) => m.installHealthBridge()),
      // 更新检查放最后:等前面的能力就绪,且不阻塞其它初始化
      !import.meta.env.IHOMY_IOS_STORE && import('./appUpdate').then((m) => m.checkAppUpdate()),
    ]).then((results) => {
      for (const r of results) {
        if (r.status === 'rejected') console.warn('[native] 初始化项失败', r.reason)
      }
    })
  }
  return booted
}

export { getAppVersion } from './version'
