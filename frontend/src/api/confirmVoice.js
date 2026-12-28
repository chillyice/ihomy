import { ElMessageBox } from 'element-plus'
import i18n from '@/i18n'
import { messages } from '../../store/messages'

export async function confirmVoice() {
  const copy = messages[i18n.global.locale.value] || messages['zh-CN']
  await ElMessageBox.confirm(copy.voiceNotice, copy.voiceTitle, {
    confirmButtonText: copy.voiceAgree,
    cancelButtonText: copy.voiceCancel,
    closeOnClickModal: false,
  })
}
