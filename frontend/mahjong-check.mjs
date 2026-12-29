import { canMahjongWin, mahjongCounts, MAHJONG_PAIR_258 } from './src/utils/games/mahjong.js'

// 副露 1 个(456万/345条都行),暗手 11 张:2条×2 3条×2 4条×2 5条×2 7条 8条 9条
const hand = [19, 19, 20, 20, 21, 21, 22, 22, 24, 25, 26]
const counts = mahjongCounts(hand)
console.log(
  'total',
  counts.reduce((a, b) => a + b, 0),
)
console.log('melds=1, 258:', canMahjongWin(counts, 1, { pairConstraint: MAHJONG_PAIR_258 }))
console.log('melds=1, any:', canMahjongWin(counts, 1, { pairConstraint: 'any' }))
console.log('melds=1, null:', canMahjongWin(counts, 1))
