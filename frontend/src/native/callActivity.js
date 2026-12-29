import { syncCallActivity } from './call'
import { watchCallDisplay } from './callDisplay'

export function installCallActivity() {
  return watchCallDisplay(syncCallActivity)
}
