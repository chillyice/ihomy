import { ElMessageBox } from 'element-plus'
import 'element-plus/es/components/message-box/style/css'
export async function confirmAction(t, title, body = t('store.check')) {
  try {
    await ElMessageBox.confirm(body, title, {
      type: 'warning',
      confirmButtonText: t('store.confirm'),
      cancelButtonText: t('store.cancel'),
      closeOnClickModal: false,
    })
    return true
  } catch {
    return false
  }
}
