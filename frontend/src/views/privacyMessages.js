import { messages } from '../../store/messages'

// Only the deployment-specific promises differ. Case, guardian and handover terms stay shared.
const general = {
  accountIntro: ['查看当前协议，管理家庭授权与个人数据。', 'View the current agreement and manage family permissions and personal data.'],
  familyHint: ['开启后可按年龄组建立监护关系、处理家庭成员的安全申请。', 'Enable guardian pairing and safety requests for this household.'],
  scope: [
    '屏蔽后，在当前家庭的日程、任务列表和相册中隐藏这位家人的内容。其他页面和聊天不受影响。',
    'Hides their items in this household’s calendar, task list and albums. Other pages and chat are unaffected.',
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
  aiTitle: ['AI 数据授权', 'AI data permissions'],
  aiAbout: ['AI 数据授权说明', 'About AI data permissions'],
  aiShortMain: ['主用', 'Main'],
  aiShortBackup: ['备用', 'Backup'],
  aiPending: ['未授权', 'Pending'],
  aiChanged: ['已变更', 'Changed'],
  aiUnavailable: ['不可用', 'Unavailable'],
  aiIntro: [
    '家庭自行配置模型。只有你同意后，ihomy 才会把相应用途的数据发往所示地址。备用模型也需授权。',
    'Your household configures its models. ihomy sends data to the address shown only with your permission for that purpose. Backup models also require permission.',
  ],
  aiEffects: [
    '撤回会停止后续发送，保留历史记录，已发出的内容无法收回。',
    'Withdrawal stops future sharing. Your history stays available. It cannot recall data already sent.',
  ],
  aiView: ['查看授权', 'View permissions'],
  aiMain: ['主模型', 'Primary model'],
  aiBackup: ['备用模型', 'Backup model'],
  aiEmpty: ['当前家庭没有绑定外部模型。', 'No external model is linked to this household.'],
  aiRetry: ['暂时无法确认授权状态，请刷新后核对。', 'Permission status is unavailable. Refresh to check again.'],
  aiAll: ['同意全部', 'Allow all'],
  aiAllCount: ['同意全部 ({count})', 'Allow all ({count})'],
  aiRevokeAllCount: ['全部撤回 ({count})', 'Withdraw all ({count})'],
  aiRevokeAllTitle: ['撤回以下全部授权？', 'Withdraw all listed permissions?'],
  aiConfirmRevokeAll: ['确认撤回', 'Withdraw'],
  aiAllTitle: ['同意以下全部用途？', 'Allow all listed uses?'],
  aiAllHint: ['助手敏感上下文需单独授权', 'Sensitive context requires separate permission'],
  aiAllRegrant: ['已撤回项将重新授权。', 'Withdrawn items will be enabled again.'],
  aiAllow: ['同意发送', 'Allow sharing'],
  aiRevoke: ['撤回授权', 'Withdraw permission'],
  aiConfirm: ['同意发送给此模型？', 'Allow sharing with this model?'],
  aiWithdraw: ['撤回此项授权？', 'Withdraw this permission?'],
  aiStatusASK: ['未授权', 'Not authorized'],
  aiStatusREVOKED: ['已撤回', 'Withdrawn'],
  aiStatusALLOWED: ['已同意', 'Allowed'],
  aiStatusCHANGED: ['配置或说明已变更，请重新确认', 'Configuration or disclosure changed. Review it again.'],
  aiStatusUNAVAILABLE: ['当前不可用', 'Currently unavailable'],
}

export function privacyMessages(locale) {
  const index = locale === 'en' ? 1 : 0
  return { ...messages[locale], ...Object.fromEntries(Object.entries(general).map(([key, pair]) => [key, pair[index]])) }
}
