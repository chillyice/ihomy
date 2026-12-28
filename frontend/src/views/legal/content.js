export { pages } from '../../router/legalPages'

// The source has no section IDs. Fail closed if its bilingual headings change.
export function agreementPage(policy, lang, page) {
  const sections = policy?.agreement?.sections?.[lang] || []
  const terms = sections.filter((s) => s.title === (lang === 'en' ? 'Terms of use' : '用户协议'))
  if (terms.length !== 1) return null
  return {
    ...policy,
    agreement: { ...policy.agreement, sections: { [lang]: page === 'terms' ? terms : sections.filter((s) => s !== terms[0]) } },
  }
}

export const messages = {
  'zh-CN': {
    hub: '隐私与支持',
    privacy: '隐私政策',
    terms: '用户协议',
    services: '第三方服务与 SDK',
    support: '技术支持',
    read: '在浏览器中阅读，无需登录。查看本页不会代替你的同意。',
    scope: '以下按功能列出涉及的服务。请先核对家庭配置的服务商，再决定是否发送内容。',
    system: '设备与系统服务',
    systemBody: '选图、相机、日历和通知使用设备系统接口。面容或指纹验证由系统完成，应用获取验证结果。授权可在系统设置中调整。',
    health: 'Apple 健康与 Android Health Connect',
    healthBody: '开启健康同步后，客户端可以读取获准的健康与运动数据并上传到 ihomy。关闭授权不会自动删除已经上传的记录。',
    cloud: '阿里云 · 托管与存储',
    weather: '和风天气 · 天气查询',
    weatherBody: '使用和风天气数据源时，服务器将查询地点的坐标发送给和风天气，获取预报和生活指数。查询地点可能来自手动选择或 IP 推算。',
    speech: '百度语音识别',
    speechBody: '使用百度语音识别服务时，待转写的语音会发送给百度。你可以改用文字输入，或在设备设置中关闭麦克风权限。',
    cloudBody: '访问服务时，请求和你提交的家庭内容由 ihomy 在云服务器上处理或保存。存储与保留信息见隐私政策。',
    external: '网盘与 AI 服务',
    externalBody:
      '使用百度网盘授权或家庭配置的语音、模型服务时，相应服务商可能处理授权信息、录音、图片或输入的文字。请勿提交未经他人同意的私人资料。',
    help: '需要帮助？',
    contact: '来信请说明设备型号、系统版本、ihomy 版本和问题发生时间。请勿发送密码、验证码、证件或家庭私密内容。',
    login: '登录和家庭切换',
    loginBody: '请核对注册邮箱。忘记密码时使用登录页的找回入口。看不到家庭内容时，请检查当前家庭和成员身份。',
    rights: '数据导出、注销和申诉',
    rightsBody: '登录后在设置中的隐私与数据区域办理。注销前请先导出所需资料并安排家庭移交。已取得回执时，可在登录页的隐私协议中查询进度。',
    issue: '举报和隐私问题',
    issueBody: '可在账号安全守护中举报或申诉，也可以通过下方邮箱联系主办者。请提供内容位置和时间，避免转发私人原件。',
  },
  en: {
    hub: 'Privacy & support',
    privacy: 'Privacy policy',
    terms: 'Terms of use',
    services: 'Third-party services and SDKs',
    support: 'Support',
    read: 'No sign-in required. Reading this page does not record consent.',
    scope: 'Services depend on the features you use. Check the provider configured for your family before sending content.',
    system: 'Device services',
    systemBody:
      'The photo picker, camera, calendar and notifications use system interfaces. The system handles biometric authentication and returns the result. Manage permissions in device settings.',
    health: 'Apple Health and Android Health Connect',
    healthBody:
      'When sync is enabled, authorized health and fitness records can be uploaded to ihomy. Revoking access does not erase existing uploads.',
    cloud: 'Alibaba Cloud hosting and storage',
    weather: 'QWeather forecasts',
    weatherBody:
      'When QWeather is used, the server sends coordinates of the selected or IP-estimated location to QWeather for forecasts and daily indices.',
    speech: 'Baidu speech recognition',
    speechBody:
      'When you use Baidu speech recognition, the audio for transcription is sent to Baidu. Use text instead or disable microphone access in device settings.',
    cloudBody:
      'ihomy processes requests and stores submitted family content on cloud servers. See the privacy policy for storage and retention details.',
    external: 'Cloud drives and AI',
    externalBody:
      'When you authorize Baidu Netdisk or use configured speech or AI services, the provider may process authorization details, recordings, images or text. Do not send private information without permission.',
    help: 'Need help?',
    contact:
      'Include the device, OS, ihomy version and time of the issue. Never send passwords, verification codes, identity documents or private family content.',
    login: 'Sign-in and households',
    loginBody:
      'Check the email used to register. Use password recovery on the sign-in page. If content is missing, check your current household and membership.',
    rights: 'Export, deletion and appeals',
    rightsBody:
      'Open privacy and data in Settings. Export your data and arrange household ownership before deletion. Use your receipt in the privacy panel on the sign-in page to check progress.',
    issue: 'Reporting and privacy concerns',
    issueBody:
      'Report or appeal through account safety or email the operator below. Include where and when the issue happened without forwarding private files.',
  },
}
