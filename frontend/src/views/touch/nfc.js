import { hostSession, isHostedPage } from '@/native/hostSession'
import { readLink, tagUrl, validCode } from './model'

export function statusOf(error) {
  return (
    {
      NotAllowedError: 'permission',
      SecurityError: 'permission',
      NotSupportedError: 'unsupported',
      AbortError: 'cancelled',
      NotReadableError: 'removed',
      NetworkError: 'removed',
      InvalidStateError: 'off',
    }[error?.name] || 'failed'
  )
}
export async function availability() {
  if (isHostedPage) {
    try {
      for (const wait of [0, 350, 900, 1750]) {
        if (wait) await new Promise((resolve) => setTimeout(resolve, wait))
        const state = (await hostSession('touchAvailable'))?.status
        if (state !== 'cancelled') return state || 'unsupported'
      }
      return 'unsupported'
    } catch {
      return 'unsupported'
    }
  }
  return globalThis.isSecureContext && typeof globalThis.NDEFReader === 'function' ? 'ok' : 'unsupported'
}
export function readMessage(message, origin) {
  const records = message?.records
  if (records?.length !== 1 || records[0].recordType !== 'url') return null
  try {
    return readLink(new TextDecoder('utf-8', { fatal: true }).decode(records[0].data), origin)
  } catch {
    return null
  }
}
function browserRead(reader, signal) {
  return new Promise((resolve) => {
    const finish = (result) => {
      reader.onreading = null
      reader.onreadingerror = null
      signal.removeEventListener('abort', cancel)
      resolve(result)
    }
    const cancel = () => finish({ status: 'cancelled' })
    signal.addEventListener('abort', cancel, { once: true })
    reader.onreading = (event) => {
      const code = readMessage(event.message)
      finish(code ? { status: 'ok', code } : { status: 'invalid' })
    }
    reader.onreadingerror = () => finish({ status: 'removed' })
    reader.scan({ signal }).catch((error) => finish({ status: statusOf(error) }))
  })
}
export async function exchange({ code, overwrite = false, signal }) {
  if (signal.aborted) return { status: 'cancelled' }
  if (code != null && !validCode(code)) return { status: 'invalid' }
  try {
    if (isHostedPage) {
      const abort = () => hostSession('touchCancel').catch(() => {})
      signal.addEventListener('abort', abort, { once: true })
      try {
        const result = await hostSession(code ? 'touchWrite' : 'touchRead', '', null, { code, overwrite })
        if (signal.aborted) return { status: 'cancelled' }
        if (!code && result?.status === 'ok' && !validCode(result.code)) return { status: 'invalid' }
        return result ?? { status: 'failed' }
      } finally {
        signal.removeEventListener('abort', abort)
      }
    }
    if (!globalThis.isSecureContext || typeof globalThis.NDEFReader !== 'function') return { status: 'unsupported' }
    const reader = new globalThis.NDEFReader()
    if (!code) return await browserRead(reader, signal)
    const data = tagUrl(code)
    if (!data) return { status: 'invalid' }
    // Web NFC does not reveal the original tag in a write operation. Never retry with overwrite implicitly.
    try {
      await reader.write({ records: [{ recordType: 'url', data }] }, { signal, overwrite })
    } catch (error) {
      if (!overwrite && ['NotAllowedError', 'NetworkError'].includes(error?.name)) {
        const permission = await navigator.permissions?.query({ name: 'nfc' }).catch(() => null)
        if (permission?.state === 'granted') return { status: 'checkTag' }
      }
      throw error
    }
    return { status: signal.aborted ? 'cancelled' : 'written' }
  } catch (error) {
    return { status: statusOf(error) }
  }
}

export async function shareLink(code, title) {
  const url = tagUrl(code)
  if (!url) return 'invalid'
  try {
    if (isHostedPage) return (await hostSession('touchShare', '', null, { code }))?.status || 'failed'
    if (navigator.share) {
      await navigator.share({ title, url })
      return 'ok'
    }
    await navigator.clipboard.writeText(url)
    return 'copied'
  } catch (error) {
    return statusOf(error)
  }
}
export async function printCard(code) {
  if (!validCode(code)) return 'invalid'
  try {
    if (isHostedPage) return (await hostSession('touchPrint', '', null, { code }))?.status || 'failed'
    window.print()
    return 'ok'
  } catch {
    return 'failed'
  }
}

export async function openNativeGuide(code, id) {
  if (!isHostedPage || !validCode(code) || !/^[1-9]\d{0,18}$/.test(String(id))) return 'fallback'
  try {
    const reply = await hostSession('touchCook', '', null, { code, recipeId: String(id) })
    return reply?.status || 'fallback'
  } catch {
    return 'fallback'
  }
}
