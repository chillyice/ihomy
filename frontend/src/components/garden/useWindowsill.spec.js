import { createRenderer, nextTick, ref } from 'vue'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { gardenApi } from '@/api'
import { useWindowsill } from './useWindowsill'

vi.mock('@/api', () => ({
  gardenApi: {
    panorama: vi.fn(),
    entry: vi.fn(),
    openMail: vi.fn(),
    prepare: vi.fn(),
    water: vi.fn(),
    sun: vi.fn(),
    harvest: vi.fn(),
    sow: vi.fn(),
    sell: vi.fn(),
    buySeed: vi.fn(),
  },
}))
const renderer = createRenderer({ createComment: () => ({}), insert() {}, remove() {}, parentNode: () => null, nextSibling: () => null })
let app
let plot
function snapshot() {
  return {
    plots: [{ ...plot, mine: false, id: 33 }, { ...plot }],
    letters: [],
    unlockedCrops: [{ code: 'CATGRASS', name: 'Cat grass', packCount: 1 }],
  }
}
function mount(preview = false, inside = ref(true)) {
  let garden
  app = renderer.createApp({
    setup() {
      garden = useWindowsill({ preview, member: 1, family: 2 }, inside)
      return () => null
    },
  })
  app.mount({})
  return garden
}
beforeEach(() => {
  vi.resetAllMocks()
  vi.stubGlobal('window', new EventTarget())
  vi.stubGlobal('document', new EventTarget())
  const values = new Map()
  vi.stubGlobal('localStorage', {
    getItem: (k) => values.get(k) ?? null,
    setItem: (k, v) => values.set(k, v),
    removeItem: (k) => values.delete(k),
  })
  plot = { id: 7, mine: true, venue: 'WINDOWSILL', slotNo: 0, cropCode: 'CATGRASS', plantedAt: '2026-11-28', lastWateredAt: null, stage: 0 }
  gardenApi.panorama.mockImplementation(async () => snapshot())
})
afterEach(() => {
  app.unmount()
  vi.unstubAllGlobals()
})

it('keeps the art review independent of the member garden', async () => {
  const garden = mount(true)
  await garden.refresh()
  expect(gardenApi.panorama).not.toHaveBeenCalled()
  expect(gardenApi.entry).not.toHaveBeenCalled()
})

it('plants directly in the first pot and restores the dug seed holes after a reload', async () => {
  Object.assign(plot, { cropCode: null, plantedAt: null, prepared: false })
  let firstLetter = true
  gardenApi.panorama.mockImplementation(async () => ({
    ...snapshot(),
    letters: firstLetter ? [{ date: 'first', claimable: true }] : [],
  }))
  gardenApi.openMail.mockImplementation(async () => {
    firstLetter = false
    return { letters: [{ type: 'FIRST', seed: { cropCode: 'CATGRASS' } }] }
  })
  gardenApi.prepare.mockImplementation(async () => ({ plot: { ...Object.assign(plot, { prepared: true }) } }))
  gardenApi.sow.mockImplementation(async () => ({ plot: { ...Object.assign(plot, { cropCode: 'CATGRASS', plantedAt: 'test-cycle' }) } }))
  gardenApi.water.mockImplementation(async () => ({ plot: { ...Object.assign(plot, { lastWateredAt: 'watered' }) } }))
  let garden = mount()
  await garden.refresh()
  expect(garden.step.value).toBe(-1)
  await garden.applyAtBench('soil')
  expect(gardenApi.prepare).not.toHaveBeenCalled()
  await garden.applyAtBench('pebbles')
  expect(garden.step.value).toBe(1)
  await garden.applyAtBench('soil')
  expect(garden.step.value).toBe(2)
  await garden.applyAtBench('dig')
  app.unmount()
  garden = mount()
  await garden.refresh()
  expect(garden.step.value).toBe(5)
  await garden.applyAtBench('seed')
  expect(garden.step.value).toBe(6)
  await garden.applyAtBench('seed')
  await garden.applyAtBench('water')
  expect(garden.step.value).toBe(7)
  await garden.applyAtBench('water')
  for (const action of ['openMail', 'prepare', 'sow', 'water']) expect(gardenApi[action]).toHaveBeenCalledTimes(1)
})

it('waits for the new visit before offering care, even when an older panorama arrives late', async () => {
  const inside = ref(true)
  const garden = mount(false, inside)
  await garden.refresh()
  const oldSnapshot = snapshot()
  let finishOldRead
  gardenApi.panorama.mockReturnValueOnce(new Promise((resolve) => (finishOldRead = resolve)))
  const oldRead = garden.refresh()
  inside.value = false
  await nextTick()
  gardenApi.panorama.mockRejectedValueOnce(Error('offline'))
  inside.value = true
  await nextTick()
  await garden.water()
  expect(garden.world.value).toBeNull()
  expect(garden.failed.value).toBe(true)
  expect(gardenApi.water).not.toHaveBeenCalled()
  Object.assign(plot, { cropCode: null, plantedAt: null })
  await garden.refresh()
  finishOldRead(oldSnapshot)
  await oldRead
  expect(garden.plot.value.cropCode).toBeNull()
  expect(garden.failed.value).toBe(false)
})

it('finishes an in-flight harvest across visits and keeps its receipt for the refreshed bed', async () => {
  const inside = ref(true)
  Object.assign(plot, { prepared: true, stage: 5, harvestable: true })
  const garden = mount(false, inside)
  await garden.refresh()
  let finishHarvest
  gardenApi.harvest.mockReturnValueOnce(new Promise((resolve) => (finishHarvest = resolve)))
  const harvesting = garden.harvest()
  inside.value = false
  await nextTick()
  inside.value = true
  await nextTick()
  expect(garden.plot.value).toBeUndefined()
  emptyPot()
  finishHarvest({ plot: { ...plot }, yieldQty: 3, coinsGranted: 2 })
  await harvesting
  expect(garden.plot.value.cropCode).toBeNull()
  expect(garden.receipt.value).toMatchObject({ cropCode: 'CATGRASS', quantity: 3 })
})

it('keeps the newest care state when two reads within a visit finish out of order', async () => {
  const garden = mount()
  await garden.refresh()
  const stale = snapshot()
  let finishOldRead
  gardenApi.panorama.mockReturnValueOnce(new Promise((resolve) => (finishOldRead = resolve)))
  const first = garden.refresh()
  Object.assign(plot, { lastWateredAt: '2026-11-28T15:00:00', waterCooldownSec: 43200 })
  await garden.refresh()
  finishOldRead(stale)
  await first
  expect(garden.canWater.value).toBe(false)
  expect(garden.plot.value.waterCooldownSec).toBe(43200)
})
it('reads the family again once after transient server contention without repeating a write', async () => {
  const garden = mount()
  await garden.refresh()
  gardenApi.panorama.mockClear().mockRejectedValueOnce({ code: 500 })
  await garden.refresh()
  expect(gardenApi.panorama).toHaveBeenCalledTimes(2)
  expect(garden.failed.value).toBe(false)
  expect(gardenApi.harvest).not.toHaveBeenCalled()
})
it('reconciles an accepted watering after the reply was lost', async () => {
  const garden = mount()
  await garden.refresh()
  gardenApi.water.mockImplementation(async () => {
    plot.lastWateredAt = '2026-11-28T15:00:00'
    throw Error('offline')
  })
  await garden.advance(6)
  expect(garden.step.value).toBe(7)
  expect(garden.failed.value).toBe(false)
  await garden.advance(6)
  expect(gardenApi.water).toHaveBeenCalledTimes(1)
  expect(gardenApi.water.mock.calls[0][0]).toBe(7)
})
it('retries an unconfirmed action with the same key and ignores an older panorama', async () => {
  const garden = mount()
  await garden.refresh()
  let finish
  const stale = snapshot()
  gardenApi.panorama.mockImplementationOnce(
    () =>
      new Promise((resolve) => {
        finish = resolve
      }),
  )
  const read = garden.refresh()
  gardenApi.water.mockRejectedValueOnce(Error('offline')).mockImplementationOnce(async () => {
    plot.lastWateredAt = '2026-11-28T15:00:00'
    return { plot: { ...plot } }
  })
  await garden.advance(6)
  expect(garden.failed.value).toBe(true)
  await garden.advance(6)
  finish(stale)
  await read
  expect(garden.step.value).toBe(7)
  expect(gardenApi.water.mock.calls[1]).toEqual(gardenApi.water.mock.calls[0])
})

function emptyPot() {
  Object.assign(plot, { prepared: true, cropCode: null, plantedAt: null, stage: null, harvestable: false, lastWateredAt: null })
}

it('keeps one purchase intent through a lost reply and a reload, then reads before replaying', async () => {
  const mint = { code: 'MINT', name: 'Mint', seedPrice: 10, packCount: 0 }
  let coins = 20
  gardenApi.panorama.mockImplementation(async () => ({
    ...snapshot(),
    unlockedCrops: [{ ...mint }],
    player: { coins },
    inventoryUsed: mint.packCount,
  }))
  let garden = mount()
  await garden.refresh()
  gardenApi.buySeed.mockImplementationOnce(async () => {
    mint.packCount++
    coins -= 10
    throw Error('reply lost')
  })
  await Promise.all([garden.exchange('buy', 'MINT', 1), garden.exchange('buy', 'MINT', 1)])
  expect(garden.trade.checked).toBe(true)
  expect(garden.world.value.player.coins).toBe(10)
  app.unmount()
  garden = mount()
  await garden.refresh()
  expect(garden.trade.receipt).toBeNull()
  gardenApi.panorama.mockRejectedValueOnce(Error('offline'))
  await garden.resumeTrade()
  expect(gardenApi.buySeed).toHaveBeenCalledTimes(1)
  const confirmation = { alreadyDone: true, itemCode: 'SEED_MINT', qty: 1, coinsSpent: 10, walletCoins: 10, inventoryUsed: 1 }
  gardenApi.buySeed.mockResolvedValueOnce(confirmation)
  await garden.resumeTrade()
  expect(gardenApi.buySeed.mock.calls[1]).toEqual(gardenApi.buySeed.mock.calls[0])
  expect(garden.trade.receipt).toMatchObject(confirmation)
  expect(garden.trade.pending).toBeNull()
  gardenApi.buySeed.mockRejectedValueOnce({ code: 1008 })
  await garden.exchange('buy', 'MINT', 1)
  expect(garden.trade.error).toBe('funds')
  expect(gardenApi.buySeed.mock.calls[2][2]).not.toBe(gardenApi.buySeed.mock.calls[0][2])
})

it('sells fruit from a full store and uses the chosen pack in the second pot', async () => {
  const fruit = { itemCode: 'CATGRASS', cropCode: 'CATGRASS', itemType: 'FRUIT', qty: 10 }
  const mint = { code: 'MINT', name: 'Mint', packCount: 1 }
  const pot = { ...plot, id: 8, slotNo: 1, prepared: true, cropCode: null, plantedAt: null }
  gardenApi.panorama.mockImplementation(async () => ({
    ...snapshot(),
    plots: [...snapshot().plots, { ...pot }],
    player: { coins: 10 - fruit.qty },
    fruits: [{ ...fruit }],
    inventoryUsed: fruit.qty + 2,
    inventoryCap: 12,
    unlockedCrops: [...snapshot().unlockedCrops, { ...mint }],
  }))
  const garden = mount()
  await garden.refresh()
  gardenApi.sell.mockImplementationOnce(async () => {
    fruit.qty -= 3
    return { qty: 3, coinsGranted: 3, walletCoins: 3, inventoryUsed: 9 }
  })
  await garden.exchange('sell', 'CATGRASS', 11)
  await garden.exchange('sell', 'CATGRASS', 3)
  expect(gardenApi.sell).toHaveBeenCalledTimes(1)
  expect(garden.world.value).toMatchObject({ player: { coins: 3 }, inventoryUsed: 9, fruits: [{ qty: 7 }] })
  garden.selectPlot(8)
  garden.selectSeed('MINT')
  garden.selectPlot(null)
  garden.selectPlot(8)
  expect(garden.crop.value.code).toBe('MINT')
  for (const step of [8, 2, 3, 4, 5]) await garden.advance(step)
  expect(gardenApi.sow).toHaveBeenCalledWith(1, 'MINT', expect.any(String), 'WINDOWSILL')
})

it('slides only a watered personal sill pot and reuses its pending sun key until the server confirms', async () => {
  const garden = mount()
  Object.assign(plot, { sunCooldownSec: 0 })
  await garden.refresh()
  await garden.sun()
  plot.lastWateredAt = 'first-pour'
  await garden.refresh()
  garden.selectPlot(33)
  await garden.sun()
  expect(gardenApi.sun).not.toHaveBeenCalled()
  garden.selectPlot(null)
  gardenApi.sun.mockRejectedValueOnce(Error('offline')).mockImplementationOnce(async () => {
    Object.assign(plot, { lastSunAt: 'after-sun', sunCooldownSec: 43200 })
    throw Error('reply lost')
  })
  await garden.sun()
  expect(garden.retrySun.value).toBe(true)
  await garden.sun()
  expect(gardenApi.sun.mock.calls[1]).toEqual(gardenApi.sun.mock.calls[0])
  expect(garden.failed.value).toBe(false)
  expect(garden.canSun.value).toBe(false)
  expect(garden.retrySun.value).toBe(false)
  await garden.sun()
  expect(gardenApi.sun).toHaveBeenCalledTimes(2)
})

it('opens a family windowsill for observation and never routes an action to the owner’s pot', async () => {
  Object.assign(plot, { prepared: true, stage: 5, harvestable: true, thirsty: true })
  const garden = mount()
  await garden.refresh()
  expect(garden.selectPlot(33)).toBe(true)
  expect(garden.plot.value.id).toBe(33)
  expect(garden.canWater.value).toBe(false)
  await garden.advance(7)
  await garden.harvest()
  await garden.water()
  expect(gardenApi.harvest).not.toHaveBeenCalled()
  expect(gardenApi.water).not.toHaveBeenCalled()
  gardenApi.panorama.mockResolvedValueOnce({ plots: [{ ...plot }] })
  await garden.refresh()
  expect(garden.plot.value).toBeUndefined()
  await garden.harvest()
  expect(gardenApi.harvest).not.toHaveBeenCalled()
  garden.selectPlot(null)
  expect(garden.plot.value.id).toBe(7)
})

it('sows into the selected shared bed and restores unfinished seeds only for that bed', async () => {
  const bed = { ...plot, id: 47, venue: 'BACKYARD', ownerUid: '', slotNo: 3, cropCode: null, plantedAt: null, prepared: false }
  gardenApi.panorama.mockImplementation(async () => ({ ...snapshot(), plots: [{ ...plot }, { ...bed }] }))
  const garden = mount()
  await garden.refresh()
  garden.selectPlot(47)
  expect(garden.step.value).toBe(8)
  await garden.advance(8)
  await garden.advance(2)
  garden.selectPlot(null)
  expect(garden.step.value).toBe(6)
  garden.selectPlot(47)
  expect(garden.step.value).toBe(3)
  await garden.advance(3)
  await garden.advance(4)
  gardenApi.sow.mockImplementationOnce(async () => {
    Object.assign(bed, { cropCode: 'CATGRASS', plantedAt: '2026-11-29', stage: 0 })
    return { plot: { ...bed } }
  })
  await garden.advance(5)
  expect(gardenApi.sow).toHaveBeenCalledWith(3, 'CATGRASS', expect.any(String), 'BACKYARD')
  expect(garden.plot.value.id).toBe(47)
  expect(garden.step.value).toBe(6)
})

it('accepts one pour per cooldown and reuses the pending key after a failed revisit', async () => {
  Object.assign(plot, { stage: 2, lastWateredAt: '2026-11-27T10:00:00', thirsty: true, waterCooldownSec: 50 })
  const garden = mount()
  await garden.refresh()
  await garden.water()
  expect(gardenApi.water).not.toHaveBeenCalled()
  plot.waterCooldownSec = 0
  await garden.refresh()
  gardenApi.water.mockRejectedValueOnce(Error('offline')).mockImplementationOnce(async () => {
    Object.assign(plot, { lastWateredAt: '2026-11-28T10:00:00', thirsty: false, waterCooldownSec: 43200 })
    throw Error('reply lost')
  })
  await garden.water()
  expect(garden.failed.value).toBe(true)
  expect(garden.plot.value.thirsty).toBe(true)
  expect(garden.retryWater.value).toBe(true)
  await Promise.all([garden.water(), garden.water()])
  expect(gardenApi.water.mock.calls[1]).toEqual(gardenApi.water.mock.calls[0])
  expect(garden.canWater.value).toBe(false)
  expect(garden.failed.value).toBe(false)
  expect(garden.plot.value.stage).toBe(2)
  expect(garden.retryWater.value).toBe(false)
  await garden.water()
  expect(gardenApi.water).toHaveBeenCalledTimes(2)
  plot.waterCooldownSec = 0
  await garden.refresh()
  gardenApi.water.mockResolvedValueOnce({ plot: { ...plot, waterCooldownSec: 43200 } })
  await garden.water()
  expect(gardenApi.water.mock.calls[2][1]).not.toBe(gardenApi.water.mock.calls[0][1])
})

it('uses the current plot from a replayed watering receipt', async () => {
  Object.assign(plot, { stage: 2, lastWateredAt: '2026-11-27', thirsty: true, waterCooldownSec: 0 })
  const garden = mount()
  await garden.refresh()
  gardenApi.water.mockImplementationOnce(async () => {
    Object.assign(plot, { lastWateredAt: '2026-11-28', thirsty: false, waterCooldownSec: 43200 })
    return { alreadyDone: true, plot: { ...plot } }
  })
  await garden.water()
  expect(garden.alreadyWatered.value).toBe(true)
  expect(garden.canWater.value).toBe(false)
  emptyPot()
  await garden.refresh()
  expect(garden.alreadyWatered.value).toBe(false)
})

it('retains the ripe plant after a full store and sows another crop in the same soil after a confirmed harvest', async () => {
  plot.stage = 5
  const garden = mount()
  await garden.refresh()
  await garden.harvest()
  expect(gardenApi.harvest).not.toHaveBeenCalled()
  plot.harvestable = true
  await garden.refresh()
  expect(garden.step.value).toBe(7)
  gardenApi.harvest.mockRejectedValueOnce({ code: 409, message: 'Store full' }).mockImplementationOnce(async () => {
    emptyPot()
    return { plot: { ...plot }, yieldQty: 3, coinsGranted: 0 }
  })
  await garden.harvest()
  expect(garden.harvestError.value).toBe('Store full')
  expect(garden.plot.value.harvestable).toBe(true)
  await Promise.all([garden.harvest(), garden.harvest()])
  expect(gardenApi.harvest.mock.calls[1]).toEqual(gardenApi.harvest.mock.calls[0])
  expect(garden.receipt.value).toMatchObject({ name: 'Cat grass', quantity: 3, coins: 0 })
  expect(garden.step.value).toBe(8)
  await garden.harvest()
  expect(gardenApi.harvest).toHaveBeenCalledTimes(2)
  await garden.advance(8)
  await garden.refresh()
  expect(garden.step.value).toBe(2)
  expect(garden.receipt.value).toBe(null)
  for (const n of [2, 3, 4]) await garden.advance(n)
  gardenApi.sow.mockImplementationOnce(async () => {
    Object.assign(plot, { cropCode: 'CATGRASS', plantedAt: '2026-11-29', stage: 0 })
    return { plot: { ...plot } }
  })
  await garden.advance(5)
  expect(gardenApi.sow).toHaveBeenCalledOnce()
  expect(garden.step.value).toBe(6)
})

it('recovers the empty soil from the panorama after a lost harvest reply without guessing the yield', async () => {
  plot.harvestable = true
  const garden = mount()
  await garden.refresh()
  gardenApi.harvest.mockImplementationOnce(async () => {
    emptyPot()
    throw Error('offline')
  })
  await garden.harvest()
  expect(garden.step.value).toBe(8)
  expect(garden.receipt.value).toBe(null)
  expect(garden.failed.value).toBe(false)
  await garden.harvest()
  expect(gardenApi.harvest).toHaveBeenCalledOnce()
})

it('restores the last confirmed cut on a return visit and retires it when the server shows a new crop', async () => {
  Object.assign(plot, { prepared: true, stage: 5, harvestable: true })
  let garden = mount()
  await garden.refresh()
  gardenApi.harvest.mockImplementationOnce(async () => {
    emptyPot()
    return { plot: { ...plot }, yieldQty: 2, coinsGranted: 12 }
  })
  await garden.harvest()
  app.unmount()
  garden = mount()
  await garden.refresh()
  expect(garden.receipt.value).toMatchObject({ cropCode: 'CATGRASS', quantity: 2, coins: 12 })
  expect(garden.step.value).toBe(8)
  expect(garden.selectPlot(33)).toBe(true)
  expect(garden.receipt.value).toBeNull()
  garden.selectPlot(null)
  Object.assign(plot, { cropCode: 'MINT', plantedAt: '2026-11-29' })
  await garden.refresh()
  expect(garden.receipt.value).toBeNull()
  emptyPot()
  await garden.refresh()
  expect(garden.receipt.value).toBeNull()
  expect(gardenApi.harvest).toHaveBeenCalledTimes(1)
})

it('keeps the next planting when another visit has already replaced the harvested crop', async () => {
  plot.harvestable = true
  const garden = mount()
  await garden.refresh()
  gardenApi.harvest.mockImplementationOnce(async () => {
    Object.assign(plot, { plantedAt: '2026-11-29', harvestable: false, stage: 0 })
    throw Error('offline')
  })
  await garden.harvest()
  expect(garden.step.value).toBe(6)
  expect(garden.receipt.value).toBe(null)
  expect(garden.failed.value).toBe(false)
})
