// 各业务模块 API 汇总:统一走 request 实例,按模块导出供页面使用
import request from '@/api/request'
import { localFilePath, serverUrl } from '@/utils/assetUrl'
import { useUserStore } from '@/stores/user'
import { activityRevision, sharedActivityRead } from './activity'

function activityScope(domain) {
  const user = useUserStore()
  return [user.isLoggedIn, user.userInfo?.id, user.userInfo?.familyId, activityRevision[domain]].join('/')
}

// 公开接口:无需登录,支持 hid(混淆 token)优先、home_id 兜底指定家庭
export const publicApi = {
  getHome: (homeId, hid, config) =>
    request.get('/public/home', { ...config, params: { ...(hid ? { hid } : {}), ...(homeId ? { home_id: homeId } : {}) } }),
  getFeed: (limit = 10, homeId, hid) =>
    request.get('/public/feed', { params: { limit, ...(hid ? { hid } : {}), ...(homeId ? { home_id: homeId } : {}) } }),
  // 天气/太阳:虽为公开接口,但需携带 JWT 才能让后端按「家庭天气地域偏好」定位,
  // 否则后端只能回退 IP 定位,设置里改地域不生效
  getWeather: () => request.get('/public/weather'),
  getWeatherDetail: () => request.get('/public/weather/detail'),
  getSunInfo: (date) => request.get('/public/sun-info', { params: date ? { date } : {} }),
  searchWeatherLocations: (keyword) => request.get('/public/weather/locations', { params: { keyword } }),
  // 月历基础数据(农历/节气/传统节日/法定节假日与调休):month=YYYY-MM,缺省当月;免登录
  calendar: (month, config) => request.get('/public/calendar', { ...config, params: month ? { month } : {} }),
  // 公历/农历互转:传 date 查该日农历,或传 { year, month, day, leap } 查对应公历;免登录
  calendarConvert: (params) => request.get('/public/calendar/convert', { params }),
  // 健康报表分享快照:免登录,凭令牌只看那一份冻结报告(失效即 404)
  healthShared: (token) => request.get(`/public/health/share/${encodeURIComponent(token)}`, { isBackgroundRead: () => true }),
}

// 每日内容:必应每日一图(后端代理)+ 每日知识(公开接口,游客可用)
export const dailyApi = {
  image: () => request.get('/public/daily-image'),
  knowledge: (types) => request.get('/public/daily-knowledge', { params: { types } }),
}

// 沿用已有路径，所有客户端共用账号安全、审核、监护和导出接口。
export const storeApi = {
  policy: () => request.get('/public/store/policy'),
  agreement: () => request.get('/store/agreement'),
  acceptAgreement: (version) => request.post('/store/agreement', { accepted: true, version }),
  profile: () => request.get('/store/profile'),
  aiConsent: () => request.get('/store/ai-consent'),
  changeAiConsent: (decision) => request.post('/store/ai-consent', decision),
  allowAllAiConsent: (decision) => request.post('/store/ai-consent/all', decision),
  revokeAllAiConsent: (decision) => request.post('/store/ai-consent/revoke-all', decision),
  createAlbum: (data) => request.post('/store/albums', data),
  inbox: (cursor = 0) => request.get('/store/inbox', { params: { cursor } }),
  decision: (id, data) => request.post('/store/review/' + id, data),
  retry: (id) => request.post('/store/retry/' + id),
  invite: (role) => request.post('/store/invite/' + role),
  code: () => request.post('/store/code'),
  pair: (data) => request.post('/store/pair', data),
  appeal: (report, reason) => request.post('/store/appeal', { report, reason }),
  preview: () => request.get('/store/preview'),
  deletion: (data) => request.post('/store/deletion', data),
  receipt: (receipt) => request.post('/public/store/receipt', { receipt }),
  home: () => request.get('/store/home'),
  photos: (id) => request.get(`/store/albums/${id}`),
  act: (action, target, note, password) => request.post('/store/actions', { action, target, note, password }),
}

export const authApi = {
  captcha: () => request.get('/auth/captcha'),
  families: () => request.get('/auth/families'),
  // 已登录用户用邀请码加入另一个家庭(只多一条角色绑定,不切当前家庭)
  join: (inviteCode) => request.post('/auth/join', { inviteCode }),
  wallpaperToken: () => request.post('/auth/wallpaper-token'),
  forgotPassword: (data) => request.post('/auth/forgot-password', data),
  resetPassword: (data) => request.post('/auth/reset-password', data),
}

// 首页模块:仪表盘 + 动态流
export const homeApi = {
  getDashboard: () => request.get('/home/dashboard'),
  getFeed: (limit = 20) => request.get('/home/feed', { params: { limit } }),
}

const gardenWrite = (path, body, key) => request.post('/garden/' + path, body, { headers: { 'Idempotency-Key': key } })
export const gardenApi = {
  entry: () => request.get('/garden/entry', { isBackgroundRead: () => true }),
  panorama: () => request.get('/garden', { isBackgroundRead: () => true }),
  openMail: (key) => gardenWrite('mail/open', null, key),
  prepare: (id, key) => gardenWrite('plot/' + id + '/prepare', null, key),
  sow: (slotNo, cropCode, key, venue = 'WINDOWSILL') => gardenWrite('plot', { venue, slotNo, cropCode }, key),
  water: (id, key) => gardenWrite('plot/' + id + '/water', null, key),
  sun: (id, key) => gardenWrite('plot/' + id + '/sun', null, key),
  tasks: () => request.get('/garden/tasks', { isBackgroundRead: () => true }),
  claimTask: (code) => request.post('/garden/tasks/' + encodeURIComponent(code) + '/claim'),
  harvest: (id, key) => gardenWrite('plot/' + id + '/harvest', null, key),
  sell: (itemCode, qty, key) => gardenWrite('sell', { itemCode, qty }, key),
  buySeed: (cropCode, qty, key) => gardenWrite('shop/buy', { cropCode, qty }, key),
}

// 博客
export const blogApi = {
  list: (params) => request.get('/blog/list', { params }),
  detail: (id) => request.get(`/blog/${id}`),
  create: (data) => request.post('/blog', data),
  update: (id, data) => request.put(`/blog/${id}`, data),
  delete: (id) => request.delete(`/blog/${id}`),
  categories: () => request.get('/blog/categories'),
  categoryCounts: () => request.get('/blog/categories/counts'),
  addCategory: (name, parentId) => request.post('/blog/categories', { name, parentId }),
  renameCategory: (id, name, parentId) => request.put('/blog/categories', { id, name, parentId }),
  deleteCategory: (id, mode) => request.delete('/blog/categories', { params: { id, mode } }),
  /** AI 封面:家庭开关 + 图片模型可用状态(available=false 时不显示入口) */
  aiCoverStatus: () => request.get('/blog/ai-cover'),
  setAiCover: (enabled) => request.put('/blog/ai-cover/settings', { enabled }),
  /** 按标题+正文生成封面并落盘;生图通常超过默认 15s 超时 */
  aiCover: (data) => request.post('/blog/ai-cover', data, { timeout: 180000 }),
}

// 日记
export const diaryApi = {
  list: (params) => request.get('/diary/list', { params }),
  detail: (id) => request.get(`/diary/${id}`),
  create: (data) => request.post('/diary', data),
  update: (id, data) => request.put(`/diary/${id}`, data),
  remove: (id) => request.delete(`/diary/${id}`),
}

// 文件上传(FormData 方式)
export const fileApi = {
  upload: (file) => {
    const form = new FormData()
    form.append('file', file)
    return request.post('/file/upload', form, { headers: { 'Content-Type': 'multipart/form-data' } })
  },
}

// 家庭文件:通用文件列表(分享收件「存到文件」与文件页上传共用)
export const familyFileApi = {
  list: (keyword) => request.get('/file/family/list', { params: keyword ? { keyword } : {} }),
  upload: (file) => {
    const form = new FormData()
    form.append('file', file)
    return request.post('/file/family/upload', form, { headers: { 'Content-Type': 'multipart/form-data' } })
  },
  remove: (id) => request.delete(`/file/family/${id}`),
}

// 家庭游戏对战(同种子赛/实时对战;实时信令走 WS game-signal)
export const matchApi = {
  create: (data) => request.post('/game/match', data),
  list: (params) => request.get('/game/match', { params }),
  get: (id) => request.get(`/game/match/${id}`),
  join: (id) => request.post(`/game/match/${id}/join`),
  cancel: (id) => request.post(`/game/match/${id}/cancel`),
  finish: (id, score) => request.post(`/game/match/${id}/finish`, { score }),
}

// 家庭成员、角色调整与邀请码(加入家庭统一走注册带邀请码或 /auth/join)
export const memberApi = {
  list: () => request.get('/member/list'),
  setRole: (userId, roleCode) => request.put(`/member/${userId}/role`, { roleCode }),
  remove: (userId) => request.delete(`/member/${userId}`),
  createInvite: (roleCode) => request.post('/member/invite', { roleCode }),
  inviteList: () => request.get('/member/invite'),
  // 本人切换在线状态(ONLINE/BUSY/AWAY),离线由 WS 连接态决定
  setPresence: (status) => request.put('/member/presence', { status }),
}

// 家庭纪念日(阳历/农历)
export const anniversaryApi = {
  list: () => request.get('/anniversary/list'),
  create: (data) => request.post('/anniversary', data),
  update: (id, data) => request.put(`/anniversary/${id}`, data),
  remove: (id) => request.delete(`/anniversary/${id}`),
}

// 家庭公告/广告位(图片横幅 + 链接,家长维护)
export const announcementApi = {
  list: (params) => request.get('/announcement/list', { params }),
  create: (data) => request.post('/announcement', data),
  update: (id, data) => request.put(`/announcement/${id}`, data),
  remove: (id) => request.delete(`/announcement/${id}`),
}

// 回收站(照片/相册/视频/图书的逻辑删内容)
export const recycleApi = {
  list: (type) => request.get('/recycle/list', { params: { type } }),
  restore: (type, id) => request.post(`/recycle/${id}/restore`, null, { params: { type } }),
  purge: (type, id) => request.delete(`/recycle/${id}`, { params: { type } }),
  empty: (type) => request.delete('/recycle/empty', { params: { type } }),
}

// 相册
export const albumApi = {
  list: () => request.get('/album/list'),
  detail: (id) => request.get(`/album/${id}`),
  shared: (token) => request.get(`/album/shared/${token}`),
  create: (data) => request.post('/album', data),
  update: (id, data) => request.put(`/album/${id}`, data),
  remove: (id) => request.delete(`/album/${id}`),
  refresh: (id) => request.post(`/album/${id}/refresh`),
  /** 取或建「手机备份」相册:按设备标识找,重复调用返回同一只 */
  backup: (data) => request.post('/album/backup', data),
  setCover: (id, file) => {
    const fd = new FormData()
    fd.append('file', file)
    return request.post(`/album/${id}/cover`, fd)
  },
  clearCover: (id) => request.delete(`/album/${id}/cover`),
}

// 照片(批量上传)
export const photoApi = {
  upload: (albumId, files, shareId) => {
    const form = new FormData()
    files.forEach((f) => form.append('files', f))
    if (shareId) form.append('shareId', shareId)
    return request.post(`/album/${albumId}/photos`, form, { headers: { 'Content-Type': 'multipart/form-data' }, timeout: 0 }) // 上传不限时(家庭宽带上行慢,15s 默认超时曾致并发上传全部取消)
  },
  updateDesc: (id, description) => request.put(`/photo/${id}`, { description }),
  /** 更新照片标题与描述:只传要改的字段,空串=清空(未传的保持原值) */
  updatePhoto: (id, data) => request.put(`/photo/${id}`, data),
  remove: (id) => request.delete(`/photo/${id}`),
  /** 批量移动照片到另一本相册,返回实际移动张数 */
  batchMove: (photoIds, albumId) => request.put('/photo/batch/move', { photoIds, albumId }),
  cascade: (limit = 60) => request.get('/photo/cascade', { params: { limit } }),
  saveFromUrl: (albumId, data) => request.post(`/album/${albumId}/photos/from-url`, data),
  /** AI 看图:preview=true 只返回标题/描述不落库(编辑弹窗先预览);识别可能超过默认 15s */
  aiCaption: (id, preview = true) =>
    request.post(`/photo/${id}/ai-caption`, null, { params: { preview }, timeout: preview ? 60000 : 90000 }),
  /** AI 批量生成:后端逐张守门,结果含 updated/failed */
  aiCaptionBatch: (photoIds) => request.post('/photo/batch/ai-caption', { photoIds }, { timeout: 0 }),
  /** 家庭总开关与模型绑定状态(available=false 时不显示 AI 入口) */
  aiCaptionStatus: () => request.get('/photo/ai-caption'),
  setAiCaption: (enabled) => request.put('/photo/ai-caption/settings', { enabled }),
  /** 自动备份单张照片:带内容哈希,服务端命中已存在的会返回 skipped=true */
  backupUpload: (albumId, file, checksum, takenAt) => {
    const form = new FormData()
    form.append('file', file)
    form.append('checksum', checksum)
    if (takenAt) form.append('takenAt', String(takenAt))
    return request.post(`/album/${albumId}/photos/backup`, form, {
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: 0,
    })
  },
}

// 统一点赞
export const likeApi = {
  toggle: (data) => request.post('/like/toggle', data),
  state: (contentType, contentId) => request.get('/like/state', { params: { contentType, contentId } }),
  // 谁送了祝福:仅内容所属家庭可查,跨家庭只回家庭名/圈内称呼
  list: (contentType, contentId) => request.get('/like/list', { params: { contentType, contentId } }),
}

// 统一评论(树形回复)
export const commentApi = {
  list: (contentType, contentId) => request.get('/comment/list', { params: { contentType, contentId } }),
  create: (data) => request.post('/comment', data),
  remove: (id) => request.delete(`/comment/${id}`),
}

// 站内通知
export const notificationApi = {
  list: () => request.get('/notification/list'),
  unreadCount: sharedActivityRead(
    (config) => request.get('/notification/unread-count', config),
    () => activityScope('notifications'),
  ),
  markRead: (id) => request.put(`/notification/${id}/read`),
  markAllRead: () => request.put('/notification/read-all'),
}

// 家庭资料、公开家庭搜索与入家申请
export const familyApi = {
  get: () => request.get('/family'),
  create: (data) => request.post('/family', data),
  update: (data) => {
    const path = localFilePath(data.coverImage)
    return request.put('/family', path ? { ...data, coverImage: path } : data)
  },
  coverBlob: (url, signal) => {
    const path = localFilePath(url)
    return path ? request.get(path, { responseType: 'blob', signal, isBackgroundRead: () => true }) : null
  },
  search: (keyword) => request.get('/family/search', { params: { keyword } }),
  apply: (familyId, message) => request.post('/family/apply', { familyId, message }),
  applyList: () => request.get('/family/apply/list'),
  handleApply: (id, action) => request.put(`/family/apply/${id}`, null, { params: { action } }),
  getWeatherAlertPush: () => request.get('/family/weather-alert-push'),
  setWeatherAlertPush: (enabled) => request.put(`/family/weather-alert-push`, null, { params: { enabled } }),
  /** 本家庭分享出去的记录(审计/撤回) */
  shareAudit: (params) => request.get('/family/share-audit', { params }),
  revokeAllShares: () => request.post('/family/share-audit/revoke-all'),
  /** 默认分享目标:选「亲友圈」时预勾选的家庭(家庭级设置) */
  shareDefaults: () => request.get('/family/share-default'),
  saveShareDefaults: (targetFamilyIds) => request.put('/family/share-default', { targetFamilyIds }),
}

// 亲友圈:家庭之间的「可分享关系」容器;入圈不共享内容,同圈家庭之间可见成员名单(私聊/邀请用)
export const circleApi = {
  list: () => request.get('/circle/list'),
  create: (data) => request.post('/circle', data),
  update: (id, data) => request.put(`/circle/${id}`, data),
  invite: (id) => request.post(`/circle/${id}/invite`),
  join: (code) => request.post('/circle/join', { code }),
  setAlias: (id, alias) => request.put(`/circle/${id}/alias`, { alias }),
  leave: (id) => request.post(`/circle/${id}/leave`),
  removeFamily: (id, familyId) => request.delete(`/circle/${id}/family/${familyId}`),
  disband: (id) => request.delete(`/circle/${id}`),
  familyMembers: (familyId) => request.get('/circle/family-members', { params: { familyId } }),
}

// 内容分享范围(「给谁看」):传具体接收家庭 id(亲友圈在写入时展开为家庭行)
export const audienceApi = {
  get: (type, id) => request.get(`/${type}/${id}/audience`),
  save: (type, id, targetFamilyIds) => request.put(`/${type}/${id}/audience`, { targetFamilyIds }),
  revoke: (type, id) => request.delete(`/${type}/${id}/audience`),
}

// 分享给我的:接收家庭按类型浏览别人家分享来的内容(只读聚合,不做目录/搜索)
export const shareApi = {
  summary: () => request.get('/share/received/summary'),
  received: (params) => request.get('/share/received', { params }),
}

// 天气 API 配置(和风天气凭证,家长可管理)
export const weatherApi = {
  credentials: () => request.get('/weather/credentials'),
  addCredential: (data) => request.post('/weather/credentials', data),
  updateCredential: (id, data) => request.put(`/weather/credentials/${id}`, data),
  deleteCredential: (id) => request.delete(`/weather/credentials/${id}`),
  enableCredential: (id) => request.put(`/weather/credentials/${id}/enable`),
}

// 个人资料
export const profileApi = {
  get: (config) => request.get('/profile', config),
  update: (data) => request.put('/profile', data),
  changePassword: (data) => request.put('/profile/password', data),
  label: (config) => request.get('/profile/label', config),
  saveLabel: (data) => request.put('/profile/label', data),
  removeLabel: () => request.delete('/profile/label'),
}

// 用户界面偏好(首页布局等):跟账号走、跨设备同步;服务端只做不透明存取
export const userPrefApi = {
  all: () => request.get('/user-pref'),
  save: (key, value) => request.put('/user-pref', { key, value }),
}

// 放映厅:视频库 + 想看列表 + 设备目录映射
export const videoApi = {
  list: (params) => request.get('/video/list', { params }),
  // 视频/海报大文件上传:关闭超时(默认 15s 不够大文件传输)
  upload: (file) => {
    const form = new FormData()
    form.append('file', file)
    return request.post('/video/upload', form, { headers: { 'Content-Type': 'multipart/form-data' }, timeout: 0 })
  },
  create: (data) => request.post('/video', data),
  update: (id, data) => request.put(`/video/${id}`, data),
  remove: (id) => request.delete(`/video/${id}`),
  playUrl: (id) => request.get(`/video/${id}/play-url`),
  map: (data) => request.post('/video/map', data),
  refreshMap: () => request.post('/video/refresh'),
  wishList: () => request.get('/video/wish/list'),
  addWish: (data) => request.post('/video/wish', data),
  wishDone: (id) => request.put(`/video/wish/${id}/done`),
  wishRemove: (id) => request.delete(`/video/wish/${id}`),
}

// 放映厅媒体引擎:家庭媒体服务器上的作品(海报墙/详情/播放/观看状态)+ 引擎配置 + 我的播放档案
export const mediaApi = {
  status: () => request.get('/media/status'),
  works: () => request.get('/media/works'),
  work: (itemId) => request.get(`/media/works/${itemId}`),
  // subtitleIndex:位图字幕(PGS/DVDSUB)只能烧进转码画面,传了它就按转码流取地址
  play: (itemId, subtitleIndex) => request.get(`/media/works/${itemId}/play`, subtitleIndex == null ? {} : { params: { subtitleIndex } }),
  played: (itemId, played) => request.post(`/media/works/${itemId}/played`, { played }),
  progress: (itemId, data) => request.post(`/media/works/${itemId}/progress`, data),
  resume: () => request.get('/media/resume'),
  config: () => request.get('/media/config'),
  saveConfig: (data) => request.put('/media/config', data),
  removeConfig: () => request.delete('/media/config'),
  test: (data) => request.post('/media/test', data),
  // 我的播放档案(成员自助:用自己在媒体服务器上的账号,各自续看)
  myAccount: () => request.get('/media/my-account'),
  saveMyAccount: (data) => request.put('/media/my-account', data),
  removeMyAccount: () => request.delete('/media/my-account'),
}

// 积分商城(签到/兑换/上架管理)
export const pointsApi = {
  stats: () => request.get('/points/stats'),
  checkin: () => request.post('/points/checkin'),
  products: () => request.get('/points/products'),
  create: (data) => request.post('/points/products', data),
  update: (id, data) => request.put(`/points/products/${id}`, data),
  remove: (id) => request.delete(`/points/products/${id}`),
  redeem: (id) => request.post(`/points/products/${id}/redeem`),
  myOrders: () => request.get('/points/orders'),
  familyOrders: () => request.get('/points/orders/all'),
  markTaken: (id) => request.put(`/points/orders/${id}/taken`),
  rules: () => request.get('/points/rules'),
  saveRules: (data) => request.put('/points/rules', data),
}

// 成就墙(读取即结算:返回目录/概览/家庭榜/本次新解锁)
export const achievementsApi = {
  overview: () => request.get('/achievements'),
}

// 任务悬赏(发布/领取/完成/确认结算)
export const taskApi = {
  list: () => request.get('/task/list'),
  create: (data) => request.post('/task', data),
  claim: (id) => request.post(`/task/${id}/claim`),
  abandon: (id) => request.post(`/task/${id}/abandon`),
  finish: (id) => request.post(`/task/${id}/finish`),
  confirm: (id) => request.post(`/task/${id}/confirm`),
  cancel: (id) => request.post(`/task/${id}/cancel`),
}

// 提醒事项(一次性/每日/每周/每月/每年,定时站内通知全家庭)
export const reminderApi = {
  list: () => request.get('/reminder/list'),
  create: (data) => request.post('/reminder', data),
  update: (id, data) => request.put(`/reminder/${id}`, data),
  remove: (id) => request.delete(`/reminder/${id}`),
  // date 可选:循环提醒按该日勾选完成(缺省今天);一次性提醒忽略该参数
  toggleDone: (id, date, completeOnly = false) =>
    request.post(`/reminder/${id}/toggle-done`, null, { params: { ...(date ? { date } : {}), ...(completeOnly ? { done: true } : {}) } }),
}

// 家庭计划(计划+子任务,进度自动联动;today=今日计划+今日提醒)
export const planApi = {
  list: () => request.get('/plan/list'),
  today: sharedActivityRead(
    (config) => request.get('/plan/today', config),
    () => activityScope('agenda'),
  ),
  create: (data) => request.post('/plan', data),
  update: (id, data) => request.put(`/plan/${id}`, data),
  remove: (id) => request.delete(`/plan/${id}`),
  addTask: (id, data) => request.post(`/plan/${id}/task`, data),
  updateTask: (id, data) => request.put(`/plan/task/${id}`, data),
  removeTask: (id) => request.delete(`/plan/task/${id}`),
}

// 日程聚合(只读):月历与近期提醒共用。写操作仍走提醒/计划/纪念日各自接口。
// 游客可读 events(只返回演示家庭纪念日),upcoming 游客为空列表。
export const scheduleApi = {
  events: (from, to) => request.get('/schedule/events', { params: { from, to } }),
  // 清单分类筛选:按分类返回全部记录(不受月份区间限制;游客仅纪念日)
  categoryEvents: (type, config) => request.get('/schedule/category-events', { ...config, params: { type } }),
  upcoming: (days = 7) => request.get('/schedule/upcoming', { params: { days } }),
  // 闹钟/卡片数据源:循环事项每期一条,带 key/link/timeZone(原生壳提醒与桌面卡片用)
  occurrences: (from, to) => request.get('/schedule/occurrences', { params: { from, to } }),
}

// 日程「记一笔」(个人私有,全部需登录):新增带 Idempotency-Key 幂等与 2 秒服务端防抖;
// 删除即撤回(物理删);report 返回次数/活跃天数/补零每日趋势/事件汇总/明细。
export const scheduleRecordApi = {
  create: (data, idempotencyKey) =>
    request.post('/schedule/record', data, idempotencyKey ? { headers: { 'Idempotency-Key': idempotencyKey } } : undefined),
  update: (id, data) => request.put(`/schedule/record/${id}`, data),
  remove: (id) => request.delete(`/schedule/record/${id}`),
  list: ({ from, to, itemKey } = {}) =>
    request.get('/schedule/record/list', {
      params: { ...(from ? { from } : {}), ...(to ? { to } : {}), ...(itemKey ? { itemKey } : {}) },
    }),
  report: ({ from, to, itemKey } = {}) =>
    request.get('/schedule/record/report', {
      params: { ...(from ? { from } : {}), ...(to ? { to } : {}), ...(itemKey ? { itemKey } : {}) },
    }),
}

// 小游戏(家庭游戏库:导入 .swf/.gba、添加网页游戏 LINK,列表/详情/改名/改描述/删除;H5 通关奖励;GBA 存档)
// 网页游戏的站点登录信息统一存家庭保险箱,vaultApi 里维护
export const gameApi = {
  list: () => request.get('/game'),
  get: (id) => request.get(`/game/${id}`),
  import: (formData) => request.post('/game/import', formData),
  addLink: (data) => request.post('/game/link', data),
  update: (id, data) => request.put(`/game/${id}`, data),
  remove: (id) => request.delete(`/game/${id}`),
  // 自动归类:只给还没有系列的游戏按名称猜系列,不覆盖手动值
  autoSeries: () => request.post('/game/auto-series'),
  petLinkReward: () => request.post('/game/petlink/reward'),
  sudokuReward: () => request.post('/game/sudoku/reward'),
  game2048Reward: () => request.post('/game/2048/reward'),
  minesweeperReward: () => request.post('/game/minesweeper/reward'),
  solitaireReward: () => request.post('/game/solitaire/reward'),
  spiderReward: () => request.post('/game/spider/reward'),
  freecellReward: () => request.post('/game/freecell/reward'),
  tetrisReward: () => request.post('/game/tetris/reward'),
  snakeReward: () => request.post('/game/snake/reward'),
  mahjongReward: () => request.post('/game/mahjong/reward'),
  doudizhuReward: () => request.post('/game/doudizhu/reward'),
  guandanReward: () => request.post('/game/guandan/reward'),
  baohuangReward: () => request.post('/game/baohuang/reward'),
  goujiReward: () => request.post('/game/gouji/reward'),
  mahjong3dReward: () => request.post('/game/mahjong3d/reward'),
  // GBA 存档落在游戏目录的 saves/ 下,列表按最后修改时间倒序
  listSaves: (id) => request.get(`/game/${id}/saves`),
  downloadSave: (id, name) => request.get(`/game/${id}/saves/${encodeURIComponent(name)}`, { responseType: 'arraybuffer' }),
  uploadSave: (id, blob, name) => {
    const form = new FormData()
    form.append('file', blob, name)
    return request.post(`/game/${id}/saves`, form)
  },
  deleteSave: (id, name) => request.delete(`/game/${id}/saves/${encodeURIComponent(name)}`),
}

// 放置游戏幂等键:写操作带一次性 Key,双击/网络重发不会二次入账(服务端 Redis 去重 10 分钟)
function homesteadOp(opId) {
  return opId ? { headers: { 'Idempotency-Key': opId } } : undefined
}

/** 服务类写操作带排队开关:queued=true 排到队尾,不传就是「立即执行」(插到队头) */
function homesteadQueued(opId, queued) {
  return { ...homesteadOp(opId), params: queued ? { queued: true } : undefined }
}

// 小院慢生活(放置:服务端存档 + 离线结算)。读状态会顺带结算离线收益并返回全量存档;
// 内容表(蓝本/区域/商店)单独一次拉,按 contentVersion 复用,60 秒轮询不再拖着几十件蓝本
export const homesteadApi = {
  state: () => request.get('/game/homestead/state'),
  content: () => request.get('/game/homestead/content'),
  dungeon: (region, monster, expected, opId, difficulty, loadoutIndex) =>
    request.post('/game/homestead/dungeon', null, {
      ...homesteadOp(opId),
      params: { region, monster, expected, difficulty, loadoutIndex },
    }),
  action: (actionCode, times, opId, loadoutIndex) =>
    request.post('/game/homestead/action/start', { actionCode, times, loadoutIndex }, homesteadOp(opId)),
  actionPreview: (code, loadoutIndex) => request.get('/game/homestead/action/preview', { params: { code, loadoutIndex } }),
  stop: (opId) => request.post('/game/homestead/stop', null, homesteadOp(opId)),
  // 动作排到队尾:队头做完(或做满次数)自动接着做下一件;配装随这一格记下,轮到它时换上
  queue: (actionCode, times, opId, loadoutIndex, checkSupply) =>
    request.post('/game/homestead/queue', { actionCode, times, loadoutIndex, checkSupply }, homesteadOp(opId)),
  queuePlan: (steps, loadoutIndex, opId) => request.post('/game/homestead/queue/plan', { steps, loadoutIndex }, homesteadOp(opId)),
  // 战斗排到队尾(monster 空 = 整区一轮):服务端到点自动开打结算,queueRan 说明本次打了几场
  queueBattle: (payload, opId) => request.post('/game/homestead/queue/battle', payload, homesteadOp(opId)),
  expandQueue: (opId) => request.post('/game/homestead/queue/expand', null, homesteadOp(opId)),
  // 队列换位:to=0 立即执行(在做的这件退回队列第一位,半件进度保留)
  moveQueue: (from, to, opId, entryId) => request.post('/game/homestead/queue/move', { from, to, entryId }, homesteadOp(opId)),
  // 删掉队列里的某一格:删队头就是取消正在做的那件,后面的格子顶上继续
  removeQueue: (index, opId, entryId) => request.post('/game/homestead/queue/remove', { index, entryId }, homesteadOp(opId)),
  changeQueueTimes: (index, entryId, remaining, opId) =>
    request.post('/game/homestead/queue/times', { index, entryId, remaining }, homesteadOp(opId)),
  // 服务完成回执:前端弹完结果后确认掉,id 不传即清最近一条
  serviceAck: (id, opId) => request.post('/game/homestead/service/ack', null, { ...homesteadOp(opId), params: id ? { id } : undefined }),
  // 对局回放:播完确认掉最近一场的逐回合日志;id 对不上(播放期间又打了一场)就不清
  battleAck: (id, opId) => request.post('/game/homestead/battle/ack', null, { ...homesteadOp(opId), params: id ? { id } : undefined }),
  // 主动战斗技能栏:顺序即施放优先级,最多 5 个
  combatSkills: (slots, opId, triggers) =>
    request.post('/game/homestead/combat/skills', { slots: slots || [], triggers }, homesteadOp(opId)),
  // 学技能:消耗背包里那本技能书(BOOK_<技能编码>)
  learnSkill: (code, opId) => request.post(`/game/homestead/combat/learn/${encodeURIComponent(code)}`, null, homesteadOp(opId)),
  sell: (itemCode, qty, opId, mode, queued) => request.post('/game/homestead/sell', { itemCode, qty, mode }, homesteadQueued(opId, queued)),
  convert: (itemCode, qty, opId, queued, targetItemCode) =>
    request.post('/game/homestead/conversion', { itemCode, qty, targetItemCode }, homesteadQueued(opId, queued)),
  readStars: (route, opId) => request.post('/game/homestead/stargazing/read', { route }, homesteadOp(opId)),
  visitStars: (route, opId) => request.post('/game/homestead/stargazing/visit', { route }, homesteadOp(opId)),
  blueprints: () => request.get('/game/homestead/blueprints'),
  river: (silent = false) => request.get('/game/homestead/river', silent ? { isBackgroundRead: () => true } : undefined),
  trail: () => request.get('/game/homestead/trail'),
  wild: () => request.get('/game/homestead/wild'),
  visitWild: (data, opId) => request.post('/game/homestead/wild', data, homesteadOp(opId)),
  visitTrail: (data, opId) => request.post('/game/homestead/trail', data, homesteadOp(opId)),
  visitRiver: (data, opId) => request.post('/game/homestead/river', data, homesteadOp(opId)),
  claimDiscoveries: (opId) => request.post('/game/homestead/gather/discoveries/claim', null, homesteadOp(opId)),
  assignApprentice: (skill, action, config, opId) => {
    const params = {
      skill,
      action,
      targetLevel: config?.targetLevel,
      charm: config?.charm,
      minProtectLevel: config?.minProtectLevel,
      protect: Array.isArray(config?.protect) && config.protect.length ? JSON.stringify(config.protect) : undefined,
    }
    return request.post('/game/homestead/apprentice/assign', null, { ...homesteadOp(opId), params })
  },
  gearQuote: (gearCode, selections) => request.post('/game/homestead/gear/quote', { gearCode, selections }),
  toolQuote: (toolCode, selections, replace) => request.post('/game/homestead/tool/quote', { toolCode, selections, replace }),
  gearStance: (gearId, stance, opId) => request.post('/game/homestead/gear/stance', { gearId, stance }, homesteadOp(opId)),
  redeemFind: (token, target, opId, queued) =>
    request.post('/game/homestead/service-find/redeem', null, { ...homesteadOp(opId), params: { token, target, queued: !!queued } }),
  tool: (toolCode, opId, expectedTier, useFind, queued, selections, replace) =>
    request.post('/game/homestead/tool', { toolCode, expectedTier, useFind, selections, replace }, homesteadQueued(opId, queued)),
  // 装备按「实例 id」操作:制造出实例后可强化/分解/锁定/重铸,穿戴 gearId 留空即脱下该部位
  researchGear: (tier, opId) => request.post('/game/homestead/gear/progression', null, { ...homesteadOp(opId), params: { tier } }),
  // 传承料 feedIds 可不传:服务端按「强化最低 → id 最小」自动挑同部位上一档打造装
  craftGear: (gearCode, opId, useFind, qty = 1, queued, feedIds, selections) =>
    request.post('/game/homestead/gear', { gearCode, useFind, qty, feedIds, selections }, homesteadQueued(opId, queued)),
  // 强化走概率:charm 带护符只降一级而不是归零;返回体里带 enhance 一手战果
  enhanceGear: (gearId, charm, opId, materials = [], minProtectLevel = 0, queued) =>
    request.post(
      '/game/homestead/gear/enhance',
      { gearId, charm: !!charm, minProtectLevel, protect: materials.length ? { materials } : undefined },
      homesteadQueued(opId, queued),
    ),
  // 工具按技能强化(一门技能一件工具),护符口径同装备
  enhanceTool: (skill, charm, opId, materials = [], minProtectLevel = 0, queued) =>
    request.post(
      '/game/homestead/tool/enhance',
      { skill, charm: !!charm, minProtectLevel, protect: materials.length ? { materials } : undefined },
      homesteadQueued(opId, queued),
    ),
  // 磨损修复:ownerType=GEAR|TOOL,ownerId 装备实例 id 或工具编码
  repairEnhance: (ownerType, ownerId, opId) => request.post('/game/homestead/enhance/repair', { ownerType, ownerId }, homesteadOp(opId)),
  // 服务加急券:立刻完成当前服务正在做的那一件(kind=CONVERT/TRADE/ENHANCE/SALVAGE)
  rushService: (kind, opId) => request.post('/game/homestead/service/rush', null, { ...homesteadOp(opId), params: { kind } }),
  // 学徒:需先解锁学堂,每级开两个槽位;按技能雇一名,档位决定聘金与初始免费升级
  apprenticeHire: (skill, opId, action, tier) =>
    request.post('/game/homestead/apprentice/hire', null, { ...homesteadOp(opId), params: { skill, action, tier } }),
  apprenticeCollectAll: (opId) => request.post('/game/homestead/apprentice/collect-all', null, homesteadOp(opId)),
  apprenticeCollect: (skill, opId) => request.post('/game/homestead/apprentice/collect', null, { ...homesteadOp(opId), params: { skill } }),
  apprenticeDismiss: (skill, opId) => request.post('/game/homestead/apprentice/dismiss', null, { ...homesteadOp(opId), params: { skill } }),
  apprenticeUpgrade: (skill, track, opId) =>
    request.post('/game/homestead/apprentice/upgrade', null, { ...homesteadOp(opId), params: { skill, track } }),
  apprenticeAssignPipeline: (skill, pipelineId, opId) =>
    request.post('/game/homestead/apprentice/pipeline/assign', null, {
      ...homesteadOp(opId),
      params: { skill, pipelineId },
    }),
  apprenticeSavePipeline: (payload, opId) => request.post('/game/homestead/apprentice/pipeline/save', payload, homesteadOp(opId)),
  apprenticeDeletePipeline: (id, opId) =>
    request.post('/game/homestead/apprentice/pipeline/delete', null, { ...homesteadOp(opId), params: { id } }),
  apprenticeExpandPipeline: (opId) => request.post('/game/homestead/apprentice/pipeline/expand', null, homesteadOp(opId)),
  // 技能周常:每门技能每周一单,做完领本门经验 + 任务水晶(采集/加工还带稀有引子)
  weeklyClaim: (skill, opId) => request.post('/game/homestead/weekly/claim', null, { ...homesteadOp(opId), params: { skill } }),
  // 升品:同家族两件同品质垫子喂给基底,上限 EPIC
  ascendGear: (gearId, materialIds, opId) => request.post('/game/homestead/gear/ascend', { gearId, materialIds }, homesteadOp(opId)),
  // 合并同格两件材质版(主材版 + 特产版 → 第三件独立蓝本),确定性即时完成
  mergeGear: (gearId, withGearId, opId, blueprintCode, queued) =>
    request.post('/game/homestead/gear/merge', { gearId, withGearId, blueprintCode }, homesteadQueued(opId, queued)),
  dismantleGear: (gearId, opId, queued) => request.post('/game/homestead/gear/dismantle', { gearId }, homesteadQueued(opId, queued)),
  // 卖出:按阶层 × 品质 × 强化折铜板(价格由 /state 的 sellPrice 下发)
  sellGear: (gearId, opId) => request.post('/game/homestead/gear/sell', { gearId }, homesteadOp(opId)),
  lockGear: (gearId, locked, opId) => request.post('/game/homestead/gear/lock', { gearId, locked: !!locked }, homesteadOp(opId)),
  // 宝石:合成是工作(按件读条、走队列),产物直接进背包;镶/取即时免费
  craftGem: (gemCode, opId, qty = 1, queued) =>
    request.post('/game/homestead/gear/gem/craft', { gemCode, qty }, homesteadQueued(opId, queued)),
  socketGem: (gearId, gemCode, slot, opId) => request.post('/game/homestead/gear/gem', { gearId, gemCode, slot }, homesteadOp(opId)),
  removeGem: (gearId, slot, opId) => request.post('/game/homestead/gear/gem/remove', { gearId, slot }, homesteadOp(opId)),
  rerollGear: (gearId, opId) => request.post('/game/homestead/gear/reroll', { gearId }, homesteadOp(opId)),
  // 洗练:重掷三维分配与战力档(95%–105%),不改品质/词缀/强化
  refineGear: (gearId, opId) => request.post('/game/homestead/gear/refine', { gearId }, homesteadOp(opId)),
  // 加冕:工具满阶后一次性 +2% 速度、磨损阈值 ×2;套装穿够九件后档位 3/6/9、效果 ×1.5
  crownTool: (toolCode, opId) => request.post('/game/homestead/tool/crown', { toolCode }, homesteadOp(opId)),
  crownSet: (setCode, opId) => request.post('/game/homestead/gear/set/crown', { setCode }, homesteadOp(opId)),
  // 自动配装只传目标和预览标记。实际采用哪些实例由服务端按本人背包重新计算。
  previewAutoGear: (focus, skill) => request.get('/game/homestead/gear/auto/preview', { params: { focus, skill } }),
  autoGear: (focus, opId, skill, expected) =>
    request.post('/game/homestead/gear/auto', null, { params: { focus, skill, expected }, ...homesteadOp(opId) }),
  selectHand: (slot, opId) => request.post('/game/homestead/wear/active', null, { params: { slot }, ...homesteadOp(opId) }),
  previewWear: (gearId, slotCode) => request.get('/game/homestead/wear/preview', { params: { gearId, slotCode } }),
  previewWearTool: (toolCode, slotCode) => request.get('/game/homestead/wear/preview-tool', { params: { toolCode, slotCode } }),
  wear: (slotCode, gearId, opId, toolCode) =>
    request.post(
      '/game/homestead/wear',
      { slotCode: slotCode || '', gearId: gearId || null, toolCode: toolCode || null },
      homesteadOp(opId),
    ),
  // 配装:index 1~50(新建前两套免费,3~5 沿用旧价,6 起每位 +15 万)
  saveLoadout: (index, name, opId) => request.post('/game/homestead/loadout', { index, name }, homesteadOp(opId)),
  previewLoadout: (index, keepMissing = false) => request.get('/game/homestead/loadout/preview', { params: { index, keepMissing } }),
  applyLoadout: (index, opId, expected) =>
    request.post('/game/homestead/loadout/apply', { index }, { params: { expected }, ...homesteadOp(opId) }),
  // 新建配装:把当前穿戴整套存成一条,名称之后可改
  createLoadout: (opId) => request.post('/game/homestead/loadout/create', {}, homesteadOp(opId)),
  // 全部属性快照(只读):skill 留空只折全局加成
  stats: (skill) => request.get('/game/homestead/stats', { params: skill ? { skill } : undefined }),
  startExpedition: (regionCode, opId, fieldItem) =>
    request.post('/game/homestead/expedition/start', { regionCode, ...(fieldItem ? { fieldItem } : {}) }, homesteadOp(opId)),
  // 兑换可一次换多份,积分合计在服务端一次结算
  exchange: (shopCode, qty, opId) => request.post('/game/homestead/shop/exchange', { shopCode, qty: qty || 1 }, homesteadOp(opId)),
  // 大集:每日轮换货品,基础道具可买多份,装备/稀有每次 1 件
  bazaarBuy: (offerCode, qty, opId) => request.post('/game/homestead/bazaar/buy', { offerCode, qty: qty || 1 }, homesteadOp(opId)),
  building: (buildingCode, opId, expectedLevel, useFind) =>
    request.post('/game/homestead/building', { buildingCode, expectedLevel, useFind }, homesteadOp(opId)),
  buildingWorker: (buildingCode, opId, expectedLevel, foodItem) =>
    request.post('/game/homestead/building/worker', { buildingCode, expectedLevel, foodItem }, homesteadOp(opId)),
  buildingInvest: (buildingCode, opId, expectedLevel, items) =>
    request.post('/game/homestead/building/invest', { buildingCode, expectedLevel, items }, homesteadOp(opId)),
  // from:'BAG'(默认)背包 / 'CARRY' 随身行囊
  consume: (itemCode, qty, opId, from) => request.post('/game/homestead/consume', { itemCode, qty, from: from || null }, homesteadOp(opId)),
  // 整袋全量提交(空列表=清空),服务端按差额守恒:背包扣数、卸下原数回背包
  carry: (bag, slots, opId) => request.put('/game/homestead/carry', { bag, slots: slots || [] }, homesteadOp(opId)),
  ranking: () => request.get('/game/homestead/ranking'),
  // 任务板:内容由服务端按 (账号, 生成轮次, 行号, 刷新次数) 现算,这里只报行号与操作
  questAccept: (slot, opId) => request.post('/game/homestead/quest/accept', { slot }, homesteadOp(opId)),
  questClaim: (slot, opId) => request.post('/game/homestead/quest/claim', { slot }, homesteadOp(opId)),
  questAbandon: (slot, opId) => request.post('/game/homestead/quest/abandon', { slot }, homesteadOp(opId)),
  questRefresh: (slot, opId) => request.post('/game/homestead/quest/refresh', { slot }, homesteadOp(opId)),
  questDelete: (slot, opId) => request.post('/game/homestead/quest/delete', { slot }, homesteadOp(opId)),
  // 屏蔽槽:前 9 格选/清技能(skillCode 为空即清空),第 10 格开关讨伐屏蔽
  questBlockSlot: (slot, skillCode, opId) =>
    request.post('/game/homestead/quest/block', { slot, skillCode: skillCode || null }, homesteadOp(opId)),
  questBlockCombat: (blocked, opId) => request.post('/game/homestead/quest/block-combat', { blocked: !!blocked }, homesteadOp(opId)),
  questVisitor: (opId) => request.post('/game/homestead/quest/visitor', null, homesteadOp(opId)),
  questGift: (expected, opId) => request.post('/game/homestead/quest/gift', null, { ...homesteadOp(opId), params: { expected } }),
  questUpgrade: (code, expected, opId) =>
    request.post('/game/homestead/quest/upgrade', null, { ...homesteadOp(opId), params: { code, expected } }),
  questExchange: (code, opId) => request.post('/game/homestead/quest/exchange', { code }, homesteadOp(opId)),
  // 调试面板:只在 app.dev-tools-enabled=true 的测试环境可用(生产后端按 404 处理);
  // 写入后服务端直接回全量存档,前端沿用正常写操作的 applyState 回填
  devItem: (itemCode, qty) => request.post('/game/homestead/dev/item', null, { params: { itemCode, qty } }),
  devWallet: (coins, explorePoints, voyage) =>
    request.post('/game/homestead/dev/wallet', null, { params: { coins, explorePoints, ...voyage } }),
  devSkill: (skillCode, level, xp) => request.post('/game/homestead/dev/skill', null, { params: { skillCode, level, xp } }),
  devTool: (toolCode, tier, enhance, wear) => request.post('/game/homestead/dev/tool', null, { params: { toolCode, tier, enhance, wear } }),
  devGear: (gearCode, quality, enhance) => request.post('/game/homestead/dev/gear', null, { params: { gearCode, quality, enhance } }),
  // 初始化存档:清空本账号全部小院数据,回全量存档(初始玩家)
  devReset: () => request.post('/game/homestead/dev/reset'),
}

// 「一起玩」房间(2~8 人,PK/COOP):点「一起玩」直接进房、房内选游戏;状态变化经 WS game-signal(event=room)推送
export const roomApi = {
  create: (data) => request.post('/game/room', data),
  list: (status) => request.get('/game/room', { params: status ? { status } : {} }),
  get: (id) => request.get(`/game/room/${id}`),
  join: (id) => request.post(`/game/room/${id}/join`),
  // 房主换游戏/玩法(仅等待中):换游戏按进房顺序重排席位,只换玩法不动席位
  setGame: (id, gameCode, mode) => request.post(`/game/room/${id}/game`, mode ? { gameCode, mode } : { gameCode }),
  ready: (id, ready) => request.post(`/game/room/${id}/ready`, { ready }),
  // 自助换位:参战⇄观战直切;满员时观战者向指定参战玩家申请换位,对方同意后互换
  switchRole: (id, role) => request.post(`/game/room/${id}/role`, { role }),
  requestSwap: (id, targetUserId) => request.post(`/game/room/${id}/swap`, { targetUserId }),
  acceptSwap: (id) => request.post(`/game/room/${id}/swap/accept`),
  cancelSwap: (id) => request.post(`/game/room/${id}/swap/cancel`),
  // 对局中让位:把自己的席位让给指定观战者
  yieldSeat: (id, toUserId) => request.post(`/game/room/${id}/yield`, { toUserId }),
  // 邀请:成员走私聊、家庭走对方聊天流(多选,服务端逐个校验同圈/同家庭)
  invite: (id, memberIds, familyIds) => request.post(`/game/room/${id}/invite`, { memberIds, familyIds }),
  // 房间排行榜:只统计本房间的各局成绩
  board: (id) => request.get(`/game/room/${id}/board`),
  start: (id) => request.post(`/game/room/${id}/start`),
  again: (id) => request.post(`/game/room/${id}/again`),
  finish: (id, score, outcome = {}) => request.post(`/game/room/${id}/finish`, { score, ...outcome }),
  end: (id) => request.post(`/game/room/${id}/end`),
  leave: (id) => request.post(`/game/room/${id}/leave`),
  // 房主请成员离开(不能踢自己;对局中走「结束本局」,大厅/局终才可踢)
  kick: (id, targetUserId) => request.post(`/game/room/${id}/kick`, { targetUserId }),
}

// 愿望单(家庭共享愿望,分类/达成/放弃)
export const wishApi = {
  list: () => request.get('/wish/list'),
  create: (data) => request.post('/wish', data),
  update: (id, data) => request.put(`/wish/${id}`, data),
  remove: (id) => request.delete(`/wish/${id}`),
}

// 家庭保险箱(账密与保密文本保管箱):列表只回掩码,查看明文需再次输入当前账号的登录密码
export const vaultApi = {
  list: () => request.get('/vault/list'),
  create: (data) => request.post('/vault', data),
  update: (id, data) => request.put(`/vault/${id}`, data),
  remove: (id) => request.delete(`/vault/${id}`),
  password: (id, password) => request.post(`/vault/${id}/password`, { password }),
  secret: (id, password) => request.post(`/vault/${id}/secret`, { password }),
}

// 音乐曲库 + 歌单管理
export const musicApi = {
  list: () => request.get('/music/list'),
  albums: () => request.get('/music/albums'),
  // 上传不限时(整专辑多文件,家庭宽带上行慢,15s 默认超时会中断,同照片/视频上传)
  upload: (file) => {
    const fd = new FormData()
    fd.append('file', file)
    return request.post('/music/upload', fd, { headers: { 'Content-Type': 'multipart/form-data' }, timeout: 0 })
  },
  uploadAlbum: (files, album) => {
    const fd = new FormData()
    files.forEach((f) => fd.append('files', f))
    if (album) fd.append('album', album)
    return request.post('/music/upload-album', fd, { headers: { 'Content-Type': 'multipart/form-data' }, timeout: 0 })
  },
  add: (data) => request.post('/music', data),
  remove: (id) => request.delete(`/music/${id}`),
  playUrl: (id) => request.get(`/music/${id}/play-url`),
  map: (data) => request.post('/music/map', data),
  refreshMap: () => request.post('/music/refresh'),
  batchRemove: (ids) => request.delete('/music/batch', { data: { ids } }),
  removeByAlbum: (album) => request.delete(`/music/album/${encodeURIComponent(album)}`),
  // 歌单
  playlistList: () => request.get('/music/playlist/list'),
  createPlaylist: (name) => request.post('/music/playlist', { name }),
  deletePlaylist: (id) => request.delete(`/music/playlist/${id}`),
  playlistTracks: (id) => request.get(`/music/playlist/${id}/tracks`),
  addTracks: (id, musicIds) => request.post(`/music/playlist/${id}/tracks`, { musicIds }),
  removeTrack: (id, musicId) => request.delete(`/music/playlist/${id}/tracks/${musicId}`),
  setBackground: (id) => request.put(`/music/playlist/${id}/set-background`),
  unsetBackground: () => request.delete('/music/playlist/unset-background'),
  getBackground: () => request.get('/music/background'),
}

// 记账本(家庭收支记录,月度统计)
export const bookApi = {
  list: (month) => request.get('/book/list', { params: { month } }),
  summary: () => request.get('/book/summary'),
  create: (data) => request.post('/book', data),
  update: (id, data) => request.put(`/book/${id}`, data),
  remove: (id) => request.delete(`/book/${id}`),
  // 总账聚合:year 空 = 全部时段,否则只看该年(期初承接此前累计)
  ledger: (year) => request.get('/book/ledger', { params: { year } }),
  // 账户(现金/银行卡/支付宝等):列表自带实时余额与记录数,记账弹窗与余额条共用
  accounts: () => request.get('/book/accounts'),
  createAccount: (data) => request.post('/book/accounts', data),
  updateAccount: (id, data) => request.put(`/book/accounts/${id}`, data),
  removeAccount: (id) => request.delete(`/book/accounts/${id}`),
  // 预算(按支出分类的月度预算):列表带所选月份的实际支出、剩余与超支
  budget: (month) => request.get('/book/budget', { params: { month } }),
  createBudget: (data) => request.post('/book/budget', data),
  updateBudget: (id, data) => request.put(`/book/budget/${id}`, data),
  removeBudget: (id) => request.delete(`/book/budget/${id}`),
  // 周期模板(房租/工资等固定收支):到点自动生成普通流水,可暂停/恢复,重复触发不会重复生成
  recurring: () => request.get('/book/recurring'),
  createRecurring: (data) => request.post('/book/recurring', data),
  updateRecurring: (id, data) => request.put(`/book/recurring/${id}`, data),
  removeRecurring: (id) => request.delete(`/book/recurring/${id}`),
  setRecurringEnabled: (id, enabled) => request.put(`/book/recurring/${id}/enabled`, null, { params: { enabled } }),
  runRecurring: () => request.post('/book/recurring/run'),
  // 账本权限:本人档位(家长另带各成员档位),家长可按人设置 NONE/READ/WRITE/MANAGE
  permission: () => request.get('/book/permission'),
  setPermission: (userId, level) => request.put(`/book/permission/${userId}`, { level }),
  // 银行流水 CSV 导入:列号从 0 起,-1 表示不映射(日期/金额必填),服务端会再解析一遍并逐行校验
  importCsv: (file, mapping) => {
    const form = new FormData()
    form.append('file', file)
    Object.entries(mapping).forEach(([key, value]) => form.append(key, String(value)))
    return request.post('/book/import', form, { headers: { 'Content-Type': 'multipart/form-data' }, timeout: 0 })
  },
}

// 家庭理财(存款/理财/基金持仓):本金不计支出,收益在赎回时按勾选决定是否记一笔收入
export const financeApi = {
  list: () => request.get('/finance/list'),
  create: (data) => request.post('/finance', data),
  update: (id, data) => request.put(`/finance/${id}`, data),
  remove: (id) => request.delete(`/finance/${id}`),
}

// 已保存的贷款按服务端业务日返回分期和已还期数。试算与未保存的编辑仍在本地计算。
export const loanApi = {
  list: () => request.get('/loan/list', { params: { ledger: true } }),
  netWorth: () => request.get('/loan/net-worth', { isBackgroundRead: () => true }),
  reconcile: () => request.post('/loan/repay/reconcile', null, { isBackgroundRead: () => true }),
  syncRepay: (items) => request.post('/loan/repay/sync', { items }),
  create: (data) => request.post('/loan', data),
  update: (id, data) => request.put(`/loan/${id}`, data),
  remove: (id) => request.delete(`/loan/${id}`),
}

// 运维管理(仅 OPS 角色)
// 注意 timeline 类接口的 types/features 入参:后端按逗号分隔串解析,数组需 join 成串;
// 传 null 表示不带该参数(空数组同样传 null,避免出现 types= 这种空值参数)
export const opsApi = {
  stats: (params) => request.get('/ops/stats', { params }),
  resourceRecords: (params) => request.get('/ops/stats/records', { params }),
  server: () => request.get('/ops/server'),
  logs: (params) => request.get('/ops/logs', { params }),
  logOptions: () => request.get('/ops/logs/options'),
  trafficStats: (params) => request.get('/ops/traffic/stats', { params }),
  trafficEntries: (params) => request.get('/ops/traffic/entries', { params }),
  productStats: (params) => request.get('/ops/product/stats', { params }),
  traceLogs: (params) => request.get('/ops/logs/trace', { params }),
  // 同类异常聚合预警(日志里同一类问题在窗口内反复出现时汇总成一条)
  alerts: (params) => request.get('/ops/alerts', { params }),
  alertSummary: () => request.get('/ops/alerts/summary'),
  ackAlert: (id) => request.post(`/ops/alerts/${id}/ack`),
  ackAllAlerts: () => request.post('/ops/alerts/ack-all'),
  // 预警邮件通知:多条预警按间隔合并成一封,可在运维页单独开关
  alertMailSetting: () => request.get('/ops/alerts/mail-setting'),
  updateAlertMailSetting: (enabled) => request.put('/ops/alerts/mail-setting', { enabled }),
  // 咔哒卡带社区发布审核（V10.76）：列表 / 概览 / 详情 / 通过 / 驳回（已上架=下架）
  kadaSnippets: (params) => request.get('/ops/kada/snippets', { params }),
  kadaSnippetSummary: () => request.get('/ops/kada/snippets/summary'),
  kadaSnippetDetail: (id) => request.get(`/ops/kada/snippets/${id}`),
  approveKadaSnippet: (id, data) => request.post(`/ops/kada/snippets/${id}/approve`, data),
  rejectKadaSnippet: (id, data) => request.post(`/ops/kada/snippets/${id}/reject`, data),
  weatherQuota: () => request.get('/ops/weather/quota'),
  weatherFinance: () => request.get('/ops/weather/finance'),
  weatherStats: () => request.get('/ops/weather/stats'),
  weatherTimeline: (range, types) =>
    request.get('/ops/weather/timeline', { params: { range, types: types?.length ? types.join(',') : null } }),
  weatherTypeDistribution: (range) => request.get('/ops/weather/type-distribution', { params: { range } }),
  // AI 调用统计(按当前家庭)
  aiSummary: () => request.get('/ops/ai/summary'),
  aiTimeline: (range, features) =>
    request.get('/ops/ai/timeline', { params: { range, features: features?.length ? features.join(',') : null } }),
  aiTypeDistribution: (range) => request.get('/ops/ai/type-distribution', { params: { range } }),
  // 开源组件台账(版本检测 + 升级提示)
  ossList: () => request.get('/ops/oss/list'),
  ossSummary: () => request.get('/ops/oss/summary'),
  ossCheck: () => request.post('/ops/oss/check', null, { timeout: 60000 }),
  ossProbe: (id) => request.post(`/ops/oss/${id}/probe`, null, { timeout: 30000 }),
  ossUpgradePlan: (id) => request.get(`/ops/oss/${id}/upgrade-plan`),
  ossUpdate: (id, data) => request.put(`/ops/oss/${id}`, data),
  ossAdd: (data) => request.post('/ops/oss', data),
  ossConfirm: (id) => request.put(`/ops/oss/${id}/confirm`),
  ossIgnore: (id, ignored) => request.put(`/ops/oss/${id}/ignore`, null, { params: { ignored } }),
  ossAssess: (id) => request.post(`/ops/oss/${id}/assess`, null, { timeout: 120000 }),
  ossUpgrade: (id) => request.post(`/ops/oss/${id}/upgrade`),
  // 备份与迁移(V14.51):策略列表 + 按策略执行 + 任务记录/下载/校验/删除
  backupOverview: () => request.get('/ops/backup/overview'),
  backupPolicies: () => request.get('/ops/backup/policies'),
  createBackupPolicy: (data) => request.post('/ops/backup/policies', data),
  updateBackupPolicy: (id, data) => request.put(`/ops/backup/policies/${id}`, data),
  deleteBackupPolicy: (id) => request.delete(`/ops/backup/policies/${id}`),
  runBackupPolicy: (id) => request.post(`/ops/backup/policies/${id}/run`),
  backupModules: () => request.get('/ops/backup/modules'),
  backupJobs: (params) => request.get('/ops/backup/jobs', { params }),
  createBackupJob: (kind) => request.post('/ops/backup/jobs', { kind }),
  verifyBackupJob: (id) => request.post(`/ops/backup/jobs/${id}/verify`),
  deleteBackupJob: (id) => request.delete(`/ops/backup/jobs/${id}`),
  downloadBackupJob: (id) => request.get(`/ops/backup/jobs/${id}/download`, { responseType: 'blob', timeout: 0 }),
}

// 家庭数据导出(V12.54):家长把本家庭数据与引用文件打成迁移包(只导出,不站内导入)
export const familyBackupApi = {
  jobs: (params) => request.get('/backup/jobs', { params }),
  createJob: () => request.post('/backup/jobs'),
  downloadJob: (id) => request.get(`/backup/jobs/${id}/download`, { responseType: 'blob', timeout: 0 }),
  deleteJob: (id) => request.delete(`/backup/jobs/${id}`),
}

// 家谱(家庭隐私数据,需登录)
export const treeApi = {
  list: () => request.get('/tree/list'),
  create: (data) => request.post('/tree', data),
  update: (id, data) => request.put(`/tree/${id}`, data),
  remove: (id) => request.delete(`/tree/${id}`),
  importMembers: (userIds) => request.post('/tree/import-members', { userIds }),
  // 只改一条关系,不动成员的其他资料(fromId 是 toId 的 kind: FATHER/MOTHER/SPOUSE)
  link: (data) => request.post('/tree/relation', data),
  unlink: (params) => request.delete('/tree/relation', { params }),
}

// 聊天室(历史/未读/已读游标;实时走 WebSocket;familyId 指定亲友圈家庭房间,缺省本家)
export const chatApi = {
  rooms: () => request.get('/chat/rooms'),
  history: (params) => request.get('/chat/history', { params }),
  unread: (familyId) => request.get('/chat/unread', { params: { familyId } }),
  read: (msgId, familyId) => request.post('/chat/read', { msgId, familyId }),
  unfurl: (url) => request.post('/chat/unfurl', { url }),
  iceServers: () => request.get('/chat/ice-servers'),
  // 私聊(DM):历史翻页、按人未读分组、把某人发来的全部置已读
  dmHistory: (peerId, params) => request.get('/chat/dm/history', { params: { peerId, ...params } }),
  dmUnread: () => request.get('/chat/dm/unread'),
  dmRead: (peerId) => request.post('/chat/dm/read', { peerId }),
}

// 存储管理(家庭级设备 + 文件浏览 + 目录映射同步)
export const storageApi = {
  devices: () => request.get('/storage/device/list'),
  addDevice: (data) => request.post('/storage/device', data),
  updateDevice: (id, data) => request.put(`/storage/device/${id}`, data),
  removeDevice: (id) => request.delete(`/storage/device/${id}`),
  browse: (deviceId, path) => request.get('/storage/browse', { params: { deviceId, path } }),
  fileUrl: (deviceId, path, download) => {
    // 该地址直接给 <img>/window.open 用,不经过 axios 基址;壳内需补服务端 origin
    const base = serverUrl(`/api/storage/file?deviceId=${deviceId}&path=${encodeURIComponent(path)}`)
    return download ? `${base}&download=true` : base
  },
  map: (data) => request.post('/storage/map', data),
  mkdir: (deviceId, path) => request.post('/storage/entry/mkdir', { deviceId, path }),
  rename: (deviceId, path, newName) => request.put('/storage/entry/rename', { deviceId, path, newName }),
  removeEntries: (deviceId, paths) => request.delete('/storage/entry/batch', { data: { deviceId, paths } }),
  clearThumbs: () => request.delete('/storage/thumbs'),
  syncProgress: (taskId) => request.get(`/storage/sync/progress/${taskId}`),
  baiduCredential: () => request.get('/storage/baidu/credential'),
  saveBaiduCredential: (data) => request.put('/storage/baidu/credential', data),
  baiduAuthUrl: (redirectUri) => request.get('/storage/baidu/auth/url', { params: { redirectUri } }),
  baiduAuthCallback: (data) => request.post('/storage/baidu/auth/callback', data),
}

// 物品定位(房子/房间/家具/物品四级 + 跨级搜索)
export const itemApi = {
  uploadImage: (file) => {
    const form = new FormData()
    form.append('file', file)
    return request.post('/item/media', form, { headers: { 'Content-Type': 'multipart/form-data' } })
  },
  houses: () => request.get('/item/house/list'),
  addHouse: (data) => request.post('/item/house', data),
  updateHouse: (id, data) => request.put(`/item/house/${id}`, data),
  removeHouse: (id, data) => request.delete(`/item/house/${id}`, { data }),
  // 房子协作共享:把房子授权给自己所属的另一个家庭共同维护
  houseShares: (id) => request.get(`/item/house/${id}/shares`),
  saveHouseShares: (id, data) => request.put(`/item/house/${id}/shares`, data),
  revokeHouseShare: (id, familyId) => request.delete(`/item/house/${id}/shares/${familyId}`),
  rooms: (houseId) => request.get('/item/room/list', { params: { houseId } }),
  addRoom: (data) => request.post('/item/room', data),
  updateRoom: (id, data) => request.put(`/item/room/${id}`, data),
  removeRoom: (id) => request.delete(`/item/room/${id}`),
  furnitures: (roomId) => request.get('/item/furniture/list', { params: { roomId } }),
  defaultFridge: () => request.get('/item/furniture/default-fridge'),
  addFurniture: (data) => request.post('/item/furniture', data),
  updateFurniture: (id, data) => request.put(`/item/furniture/${id}`, data),
  removeFurniture: (id) => request.delete(`/item/furniture/${id}`),
  unplaceFurniture: (id) => request.put(`/item/furniture/${id}/unplace`),
  list: (params, signal) => request.get('/item/list', { params, signal }),
  create: (data) => request.post('/item', data),
  update: (id, data) => request.put(`/item/${id}`, data),
  remove: (id, data) => request.delete(`/item/${id}`, { data }),
  take: (id, amount) => request.post(`/item/${id}/take`, { amount }),
  batchAssignFurniture: (data) => request.put('/item/batch/furniture', data),
  floorPlan: (houseId, floor) => request.get('/item/floor-plan', { params: { houseId, floor } }),
  reshapeRooms: (data) => request.put('/item/floor-plan/reshape', data),
  preview: (data) => request.post('/item/floor-plan/preview', data),
  levels: (id, data) => request.put(`/item/house/${id}/levels`, data),
  drawRoom: (id, data) => request.put(`/item/room/${id}/geometry`, data),
  placeFurniture: (id, data) => request.put(`/item/furniture/${id}/placement`, data),
  locations: (data) => request.put('/item/locations', data),
  operation: (id) => request.get(`/item/operations/${id}`, { isBackgroundRead: () => true }),
  undoReshape: (id, data) => request.post(`/item/operations/${id}/undo`, data),
  putPreview: (data) => request.post('/item/ai/put-preview', data),
  saveFloorGeometry: (data) => request.put('/item/floor-plan/geometry', data),
  saveFloorPlans: (id, floorPlans) => request.put(`/item/house/${id}/floor-plans`, { floorPlans }),
  saveRoomGeometry: (id, geometry) => request.put(`/item/room/${id}/geometry`, { geometry }),
  saveFurnitureGeometry: (id, data) => request.put(`/item/furniture/${id}/geometry`, data),
  saveItemPlace: (id, data) => request.put(`/item/${id}/place`, data),
  // 语义找物只读，登记使用上面的 putPreview 后再确认。
  aiFind: (data, signal) => request.post('/item/ai/find', data, { signal }),
}

// AI 接入:能力状态/模型池/功能绑定/对话/图片生成/语音识别(按家庭模型池+功能绑定)
async function transcribeAudio(path, file, language) {
  const user = useUserStore()
  const owner = user.userInfo
  const family = owner?.familyId
  const { confirmVoice } = await import('./confirmVoice')
  await confirmVoice()
  if (!user.isLoggedIn || !owner || user.userInfo !== owner || owner.familyId !== family)
    throw new DOMException('Session changed', 'AbortError')
  const form = new FormData()
  form.append('file', file)
  if (language) form.append('language', language)
  return request.post(path, form, { timeout: 150000 })
}

const workspace = '/ai/workspace'
export function officeApi(scope) {
  const headers = { 'X-Office-Scope': scope }
  const path = workspace + '/office'
  return {
    list: () => request.get(path, { headers, isBackgroundRead: () => true }),
    upload(row, blob, progress) {
      const form = new FormData()
      form.append('expected', row.synced || '')
      form.append('file', blob, 'office.pack')
      return request.post(path + '/' + row.id, form, { headers, timeout: 120000, onUploadProgress: progress })
    },
    pull: (row, progress) =>
      request.get(path + '/' + row.id, {
        headers,
        params: { revision: row.revision },
        responseType: 'arraybuffer',
        timeout: 120000,
        onDownloadProgress: progress,
      }),
    remove: (row) => request.delete(path + '/' + row.id, { headers, params: { revision: row.revision } }),
  }
}
export const workspaceApi = {
  threads: () => request.get(workspace + '/threads'),
  history: (id) => request.get(workspace + '/threads/' + id),
  rename: (id, title) => request.post(workspace + '/threads/' + id + '/title', { title }),
  remove: (id) => request.delete(workspace + '/threads/' + id),
  send: (body) => request.post(workspace + '/runs', body),
  picture: (thread, picture, preview = true) => request.get(`${workspace}/threads/${thread}/pictures/${picture}`, { params: { preview } }),
  analyzeCsv(file, refunds, line) {
    const form = new FormData()
    form.append('file', file, 'data.csv')
    form.append('refunds', String(refunds))
    form.append('line', String(line))
    return request.post(workspace + '/csv', form)
  },
  sendPicture(body, file) {
    const form = new FormData()
    for (const [k, v] of Object.entries(body)) if (v != null) form.append(k, String(v))
    form.append('file', file)
    return request.post(workspace + '/runs/picture', form)
  },
  get: (id) => request.get(workspace + '/runs/' + id),
  stop: (id) => request.post(workspace + '/runs/' + id + '/stop'),
}

export const aiApi = {
  status: () => request.get('/ai/status'),
  models: () => request.get('/ai/models'),
  probeModel: (id) => request.post(`/ai/models/${id}/probe`, {}, { timeout: 35000 }),
  addModel: (data) => request.post('/ai/models', data),
  updateModel: (id, data) => request.put(`/ai/models/${id}`, data),
  deleteModel: (id) => request.delete(`/ai/models/${id}`),
  features: () => request.get('/ai/features'),
  bindFeature: (featureCode, modelId, fallbackModelId) =>
    request.put(`/ai/features/${featureCode}`, { modelId, fallbackModelId: fallbackModelId ?? null }),
  chat: (data) => request.post('/ai/chat', data, { timeout: 150000 }),
  image: (data, featureCode) => request.post(`/ai/image${featureCode ? `?featureCode=${featureCode}` : ''}`, data, { timeout: 180000 }),
  transcribe: (file, language) => transcribeAudio('/ai/transcribe', file, language),
}

const assistantPath = '/ai/assistant'
export const assistantApi = {
  status: () => request.get(`${assistantPath}/status`),
  setEnabled: (enabled) => request.put(`${assistantPath}/settings`, { enabled }),
  conversation: (params) => request.get(`${assistantPath}/conversation`, { params }),
  chat: (data) => request.post(`${assistantPath}/chat`, data, { timeout: 150000 }),
  confirm: (id, data = {}) => request.post(`${assistantPath}/actions/${id}/confirm`, data),
  cancel: (id) => request.post(`${assistantPath}/actions/${id}/cancel`),
  clear: () => request.delete(`${assistantPath}/conversation`),
  pending: () => request.get(`${assistantPath}/actions/pending`),
  transcribe: (file, language) => transcribeAudio(`${assistantPath}/transcribe`, file, language),
}

export const kitchenApi = {
  catalog: () => request.get('/kitchen/meals/catalog'),
  meal: (day, slot) => request.get('/kitchen/meals', { params: { day, slot } }),
  meals: (start, end) => request.get('/kitchen/meals/range', { params: { start, end } }),
  saveMeal: (data) => request.post('/kitchen/meals', data),
  uploadMedia: (file) => {
    const form = new FormData()
    form.append('file', file)
    return request.post('/kitchen/media', form, { timeout: 300000 })
  },
  menu: () => request.get('/kitchen/menu'),
  detail: (id) => request.get(`/kitchen/recipe/${id}`),
  create: (data) => request.post('/kitchen/recipe', data),
  update: (id, data) => request.put(`/kitchen/recipe/${id}`, data),
  remove: (id) => request.delete(`/kitchen/recipe/${id}`),
}

// 电子图书(家庭书架:上传/分类树/在线阅读/书签/批量操作)
export const libraryApi = {
  list: (params) => request.get('/library/list', { params }),
  detail: (id) => request.get(`/library/${id}`),
  create: (data) => request.post('/library', data),
  update: (id, data) => request.put(`/library/${id}`, data),
  delete: (id) => request.delete(`/library/${id}`),
  batchDelete: (ids) => request.delete('/library/batch', { data: { ids } }),
  batchMove: (ids, categoryId) => request.put('/library/batch/move', { ids, categoryId }),
  categories: () => request.get('/library/categories'),
  addCategory: (name, parentId) => request.post('/library/categories', { name, parentId }),
  updateCategory: (id, name, parentId) => request.put(`/library/categories/${id}`, { name, parentId }),
  deleteCategory: (id, mode) => request.delete(`/library/categories/${id}`, { params: { mode } }),
  upload: (file) => {
    const form = new FormData()
    form.append('file', file)
    return request.post('/library/upload', form, { headers: { 'Content-Type': 'multipart/form-data' }, timeout: 0 })
  },
  getBorrow: (id) => request.get(`/library/${id}/borrow`),
  updateBorrow: (id, data) => request.put(`/library/${id}/borrow`, data),
  getBookmarks: (id) => request.get(`/library/${id}/bookmarks`),
  addBookmark: (id, data) => request.post(`/library/${id}/bookmarks`, data),
  deleteBookmark: (bmId) => request.delete(`/library/bookmarks/${bmId}`),
}

// 工具箱-脑图设计(家庭共享思维导图,data 为 simple-mind-map 完整 JSON)
export const mindmapApi = {
  list: () => request.get('/mindmap/list'),
  detail: (id) => request.get(`/mindmap/${id}`),
  create: (data) => request.post('/mindmap', data),
  update: (id, data) => request.put(`/mindmap/${id}`, data),
  remove: (id) => request.delete(`/mindmap/${id}`),
  trash: () => request.get('/mindmap/trash'),
  restore: (id) => request.put(`/mindmap/${id}/restore`),
  purge: (id) => request.delete(`/mindmap/${id}/purge`),
  snapshotList: (id) => request.get(`/mindmap/${id}/snapshot/list`),
  snapshotCreate: (id, source = 'MANUAL') => request.post(`/mindmap/${id}/snapshot`, null, { params: { source } }),
  snapshotGet: (id, sid) => request.get(`/mindmap/${id}/snapshot/${sid}`),
  snapshotRestore: (id, sid) => request.put(`/mindmap/${id}/snapshot/${sid}/restore`),
  snapshotDelete: (id, sid) => request.delete(`/mindmap/${id}/snapshot/${sid}`),
}

// 智能家居中控(Home Assistant 接入:设备列表/历史曲线/开关控制;接入配置为家长权限)
export const iotApi = {
  config: () => request.get('/iot/config'),
  saveConfig: (data) => request.put('/iot/config', data),
  removeConfig: () => request.delete('/iot/config'),
  test: (data) => request.post('/iot/test', data),
  devices: () => request.get('/iot/devices'),
  updateDevice: (id, data) => request.put(`/iot/devices/${id}`, data),
  history: (deviceId, hours) => request.get('/iot/history', { params: { deviceId, hours } }),
  control: (data) => request.post('/iot/control', data),
  plan: (params, signal) => request.get('/iot/plan', { params, signal }),
  watchPlan: (params, signal) => request.get('/iot/plan/watch', { params, signal, timeout: 18000, isBackgroundRead: () => true }),
  bindPlan: (id, data) => request.put(`/iot/plan/${id}/anchor`, data),
  planCommand: (id, data) => request.post(`/iot/plan/${id}/command`, data, { timeout: 20000 }),
  verifyPlan: (id, data) => request.post(`/iot/plan/${id}/verify`, data),
  planScene: (id, data) => request.post(`/iot/plan/${id}/scene`, data, { timeout: 20000 }),
}

// 健康数据(iOS 快捷指令 / Android 健康连接上报):令牌管理、隐私同意、查看审计与读侧趋势
export const healthApi = {
  // 上报与自检(令牌或本人登录态均可)
  ingest: (data, config) => request.post('/health/ingest', data, config),
  ping: () => request.get('/health/ping'),
  // 上报令牌:明文只在生成时返回一次
  tokens: () => request.get('/health/token'),
  createToken: (data) => request.post('/health/token', data),
  revokeToken: (id) => request.delete(`/health/token/${id}`),
  // 隐私:敏感指标同意开关(服务端为准)与查看审计
  consent: () => request.get('/health/consent'),
  saveConsent: (data) => request.put('/health/consent', data),
  viewLog: (days) => request.get('/health/view-log', { params: days ? { days } : {} }),
  clearData: (source) => request.delete('/health/data', { params: { source } }),
  // 读侧:概况 / 睡眠会话 / 分期 / 睡眠统计 / 单指标趋势 / 首页摘要
  overview: (params) => request.get('/health/overview', { params }),
  sleep: (params) => request.get('/health/sleep', { params }),
  stages: (id) => request.get(`/health/sleep/${id}/stages`),
  sleepStats: (params) => request.get('/health/sleep/stats', { params }),
  metric: (params) => request.get('/health/metric', { params }),
  // 训练记录:一次训练一行(类型/起止/时长/距离/消耗),本人独占
  workout: (params) => request.get('/health/workout', { params }),
  summary: (days) => request.get('/health/summary', { params: days ? { days } : {} }),
  // 报表:卡片可自定义;默认锚定最近一天(默认五卡:最近一晚睡眠 + 近 7 天步数/活动消耗 + 最近一天心率 + 异常提醒)
  report: (cards, date) =>
    request.get('/health/report', { params: { ...(cards?.length ? { cards: cards.join(',') } : {}), ...(date ? { date } : {}) } }),
  // 分享:生成的是一份冻结快照,7 天自动删除;手动删除立刻失效
  shares: () => request.get('/health/share'),
  createShare: (data) => request.post('/health/share', data),
  deleteShare: (id) => request.delete(`/health/share/${id}`),
  // 导出:长表 CSV(睡眠/分期/样本),直接回文件流;失败时后端仍回 JSON,由 saveBlobResponse 识别
  exportCsv: (params) => request.get('/health/export', { params, responseType: 'blob', timeout: 0 }),
}

export const touchApi = {
  mine: (query = '', before) => request.get('/touch/mine', { params: { query, before } }),
  choices: (kind, query = '', before) => request.get('/touch/choices', { params: { kind, query, before } }),
  choice: (kind, id) => request.get('/touch/choice', { params: { kind, id } }),
  manage: (code) => request.post('/touch/manage', { code }),
  save: (draft) => request.post('/touch/save', draft),
  change: (command) => request.post('/touch/change', command),
  open: (code, revision) => request.post('/touch/open', { code, revision }),
  stations: (familyId) => request.get('/touch/stations', { params: { familyId } }),
  start: (familyId, name) => request.post('/touch/start', { familyId, name }),
  poll: (channel) => request.post('/touch/poll', channel),
  stop: (channel) => request.post('/touch/stop', channel),
  send: (data) => request.post('/touch/send', data),
}
