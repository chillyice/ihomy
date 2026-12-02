import { App } from '@capacitor/app'
import router from '@/router'
import { navigateBack } from '@/utils/appBack'
import { isIOSApp } from '@/utils/platform'

export async function initBackButton() {
  const back = () => navigateBack(router)
  if (isIOSApp()) window.addEventListener('ihomy:edge-back', back)
  else await App.addListener('backButton', back)
}
