import { messages } from '../../store/messages'

// Only the deployment-specific promises differ. Case, guardian and handover terms stay shared.
const general = {
  scope: [
    '屏蔽后，在当前家庭的日程、任务列表和相册中隐藏这位家人的内容。其他页面和聊天不受影响。',
    'Hides their items in this household’s calendar, task list and albums. Other pages and chat are unaffected.',
  ],
  rights: [
    '可撤回家庭安全授权、导出本人资料、申请注销或申诉。撤回将停止相关监护和接任流程。注销前请保存所需资料，并先为家庭安排接任人。',
    'You may revoke family safety consent, export data, appeal or request deletion. Revocation ends related guardianship and transfers. Save your data and arrange a successor before deletion.',
  ],
  privacyText: [
    '登录需要邮箱、密码、验证码及会话标识。家庭关系和昵称用于成员识别。日程、相册、聊天、账本等按功能和分享设置处理。健康数据仅供本人使用，主动发出的分享快照除外。照片可能含时间与位置。',
    'Sign-in uses email, password, verification codes and session IDs. Names and memberships identify family members. Calendar, photos, chat and ledgers follow your sharing settings. Health data is private except for snapshots you share. Photos can contain time and location.',
  ],
  termsText: [
    '面向中国大陆家庭用户。妥善保管密码和邀请码，经授权后再分享。禁止骚扰、违法、侵权或泄露他人隐私。可举报和申诉，由系统管理员复核并处理账号限制。',
    'For families in mainland China. Keep passwords and invitations private and share only with permission. Harassment, unlawful material and privacy or copyright violations are prohibited. System administrators review reports, appeals and restrictions.',
  ],
  thirdText: [
    '阿里云提供服务器与存储。网页在当前浏览器保存注销回执，原生客户端使用设备安全存储。相机、照片、通知和健康等权限按功能申请。导出文件由浏览器或你选择的应用接收。',
    'Alibaba Cloud provides hosting and storage. Receipts stay in your browser or secure device storage. Features request camera, photo, notification or health permissions as needed. Your browser or selected app receives exports.',
  ],
  impact: [
    '注销影响这个账号的所有客户端和家庭。审核前可撤回。批准后将永久删除账号、私人保险箱条目、个人健康记录及本人上传的本地照片等。家庭账本、共用日程、已发送的消息、外部存储及仍有其他引用的文件保留。接任意向 48 小时内有效。',
    'Deletion affects all clients and households. Withdraw before review. Approval permanently deletes the account, private vault entries, health records and local photo uploads. Shared ledgers, calendars, sent messages, external storage and files still in use remain. Offers last 48 hours.',
  ],
  exportHint: [
    'ZIP 含账号、家庭关系、日程、本人上传的本地原图、健康记录、个人内容和申请记录等。请妥善保管。密码、保险箱内容、家庭账本及外部存储原件不包含在内。',
    'The ZIP includes account, memberships, calendar, local photo originals, health data, personal content and requests. Keep it private. Passwords, vault contents, shared ledgers and external originals are excluded.',
  ],
  photoTotal: ['本人本地照片 {n} 张，含回收站', '{n} local photos including trash'],
  restricted: [
    '邀请儿童时选择未成年成员。对方从注册页加入家庭后，由监护人当面配对。',
    'Invite children as minors. Once they join from registration, their guardian pairs in person.',
  ],
  revoke: ['撤回家庭安全授权并退出', 'Withdraw family safety consent and sign out'],
  family: ['当前家庭', 'Current household'],
  choose: ['切换家庭', 'Switch household'],
  back: ['返回', 'Back'],
  pendingPolicy: ['暂时无法获取服务信息，可稍后刷新重试。', 'Service details are unavailable. Please refresh later.'],
  confirmGroup: [
    '选择年龄组后，系统管理员会核对申请。儿童需由监护人当面配对。',
    'A system administrator reviews age groups. Minors must pair with a guardian in person.',
  ],
  active: ['已完成确认', 'Confirmed'],
  loading: ['正在读取账号状态…', 'Loading account status…'],
}

export function privacyMessages(locale) {
  const index = locale === 'en' ? 1 : 0
  return { ...messages[locale], ...Object.fromEntries(Object.entries(general).map(([key, pair]) => [key, pair[index]])) }
}
