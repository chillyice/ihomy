import { describe, expect, it } from 'vitest'
import { scheduleStep, scores } from './homesteadScore'

function recordingContext() {
  const events = []
  const samples = []
  const output = {}
  const param = () => ({
    setValueAtTime(value, at) {
      this.value = value
      this.time = at
    },
    linearRampToValueAtTime(value, at) {
      this.setValueAtTime(value, at)
    },
  })
  const connect = function (node) {
    this.next = node
  }
  const ctx = {
    createBuffer(channels, frames, rate) {
      const data = new Float32Array(frames)
      samples.push(data)
      return { duration: frames / rate, getChannelData: () => data }
    },
    createBufferSource() {
      const source = {
        playbackRate: param(),
        detune: param(),
        connect,
        start(time) {
          this.startAt = time
        },
        stop(time) {
          this.stopAt = time
        },
      }
      events.push(source)
      return source
    },
    createGain: () => ({ connect, gain: param() }),
    createStereoPanner: () => ({ connect, pan: param() }),
  }
  return { ctx, output, events, samples }
}

describe('homestead scores', () => {
  it('covers all seven scenes with a contrasting second half and room to breathe', () => {
    expect(Object.keys(scores).sort()).toEqual(['battle', 'boss', 'field', 'home', 'night', 'voyage', 'workshop'])
    const { ctx, output, events, samples } = recordingContext()
    for (const [scene, { bars, bpm }] of Object.entries(scores)) {
      expect(bars).toBe(32)
      expect(bpm).toBeGreaterThan(0)
      const rhythm = []
      for (let tick = 0; tick < bars * 16; tick++) {
        const first = events.length
        scheduleStep(ctx, output, scene, tick, (tick * 15) / bpm)
        rhythm.push(events.slice(first).map((e) => e.playbackRate.value))
      }
      expect(rhythm.some((step) => !step.length)).toBe(true)
      expect(rhythm.slice(0, bars * 8)).not.toEqual(rhythm.slice(bars * 8))
      expect(Math.max(...rhythm.map((step) => step.length))).toBeLessThanOrEqual(4)
    }
    expect(samples.length).toBeLessThanOrEqual(10)
    for (const sample of samples) {
      expect(sample.every(Number.isFinite)).toBe(true)
      expect(sample.some((value) => Math.abs(value) > 0.1)).toBe(true)
    }
  })

  it('schedules absolute times, releases every voice and keeps the loop boundary within the polyphony budget', () => {
    const { ctx, output, events } = recordingContext()
    for (const [scene, { bars, bpm }] of Object.entries(scores)) {
      const ticks = bars * 16
      const edges = []
      for (let i = 0; i < ticks + 32; i++) {
        const at = 5 + (i * 15) / bpm
        events.length = 0
        scheduleStep(ctx, output, scene, i % ticks, at)
        for (const voice of events) {
          const gain = voice.next
          if ((gain.next.next ?? gain.next) !== output) throw new Error('Bypassed the music bus')
          if (gain.gain.value !== 0 || gain.gain.time > voice.stopAt) throw new Error('Missing release')
          if (!(voice.startAt >= at && voice.startAt < at + 15 / bpm)) throw new Error('Invalid onset')
          if (!(voice.stopAt > voice.startAt && voice.stopAt - voice.startAt < 5)) throw new Error('Invalid duration')
          if (!(voice.playbackRate.value > 0 && voice.buffer.duration > 0)) throw new Error('Invalid sample')
          edges.push([voice.startAt, 1], [voice.stopAt, -1])
        }
      }
      let active = 0
      let peak = 0
      for (const [, delta] of edges.sort((a, b) => a[0] - b[0])) {
        active += delta
        peak = Math.max(peak, active)
      }
      expect(active).toBe(0)
      expect(peak).toBeGreaterThan(0)
      expect(peak).toBeLessThanOrEqual(10)
    }
  })

  it('reuses samples only inside their own context and also works without a panner', () => {
    const first = recordingContext()
    const second = recordingContext()
    delete second.ctx.createStereoPanner
    for (const bus of [first, second]) {
      scheduleStep(bus.ctx, bus.output, 'home', 0, 0)
      const count = bus.samples.length
      scheduleStep(bus.ctx, bus.output, 'home', 0, 12)
      expect(bus.samples).toHaveLength(count)
    }
    expect(first.events[0].buffer).not.toBe(second.events[0].buffer)
    expect(second.events.every((source) => source.next.next === second.output)).toBe(true)
  })
})
