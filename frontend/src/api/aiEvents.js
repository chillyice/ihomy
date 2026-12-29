import request, { ensureFreshToken } from './request'
import { useUserStore } from '@/stores/user'

export async function watchReply(id, signal, apply) {
  const user = useUserStore()
  await ensureFreshToken()
  if (signal.aborted || !user.token) return
  const res = await fetch(request.getUri({ url: '/ai/workspace/runs/' + id + '/events' }), {
    headers: { Authorization: 'Bearer ' + user.token, Accept: 'text/event-stream' },
    cache: 'no-store',
    signal,
  })
  if (!res.ok || !res.headers.get('content-type')?.includes('text/event-stream')) return
  const reader = res.body.getReader()
  const decoder = new TextDecoder()
  let pending = ''
  try {
    while (!signal.aborted) {
      const { done, value } = await reader.read()
      if (done) break
      const lines = (pending + decoder.decode(value, { stream: true })).split('\n')
      pending = lines.pop()
      for (const line of lines) {
        if (!line.startsWith('data:')) continue
        const turn = JSON.parse(line.slice(5))
        if (turn.id !== id || signal.aborted) return
        apply(turn)
        if (turn.status !== 'RUNNING') return
      }
    }
  } finally {
    await reader.cancel()
  }
}

// Reconnect by reading the existing run only. Never replay a billable POST.
export async function pollReply(read, active, apply, onRetry) {
  let failures = 0
  while (active()) {
    await new Promise((resolve) => setTimeout(resolve, Math.min(1300 * 2 ** failures, 10000)))
    if (!active()) return
    let row
    try {
      row = await read()
    } catch (e) {
      if (!active()) return
      const status = e?.response?.status
      const transient = status ? [408, 429, 502, 503, 504].includes(status) : ['ERR_NETWORK', 'ECONNABORTED', 'ETIMEDOUT'].includes(e?.code)
      if (!transient || ++failures > 8) throw e
      onRetry()
      continue
    }
    if (!active()) return
    failures = 0
    apply(row)
  }
}
