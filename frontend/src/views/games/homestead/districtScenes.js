// 每一行是一处可步入的实景。题字与实物轮廓都使用原画百分比坐标，横竖屏共用同一落点。
export const districts = {
  town: [
    [16, 33, 'wood', 'CRAFT', '3,18 13,9 30,16 36,36 27,46 12,45 4,35'],
    [46, 22, 'dye', 'SEWING', '32,11 48,4 62,11 60,24 43,31 34,24'],
    [43, 46, 'kitchens', null, '28,52 35,41 46,36 59,44 60,51 44,46 32,57'],
    [81, 39, 'foundry', null, '58,29 73,20 91,25 97,46 86,55 64,46'],
    [18, 68, 'craftFair', 'stall:CRAFT', '2,57 13,50 26,61 39,69 39,85 16,91 5,82'],
    [72, 70, 'pier', null, '52,82 70,59 80,59 96,73 91,82 56,93'],
  ],
  kitchens: [
    [19, 53, 'stove', 'COOKING', '0,12 36,21 41,38 38,61 14,77 0,68'],
    [57, 27, 'alchemy', 'ALCHEMY', '45,3 72,2 70,29 51,36 44,31'],
    [84, 48, 'wine', 'BREWING', '69,28 100,10 100,66 86,70 68,56'],
    [57, 67, 'town', null, '38,72 53,59 65,58 83,72 79,81 61,66 40,81'],
  ],
  foundry: [
    [22, 49, 'forge', 'SMITH', '0,12 16,12 39,34 41,68 14,75 0,66'],
    [56, 56, 'quench', 'ENHANCE', '35,29 42,20 62,20 68,64 61,78 44,66 45,39'],
    [84, 47, 'salvage', 'SALVAGE', '67,35 92,18 100,26 100,68 72,65'],
  ],
  estate: [
    [18, 36, 'store', 'site:GRANARY', '0,16 8,8 32,20 29,57 0,55'],
    [43, 59, 'wellSite', 'site:WELL', '32,48 50,47 54,68 40,75 32,67'],
    [83, 53, 'drySite', 'site:DRYING_YARD', '72,38 100,39 100,71 74,67'],
    [16, 73, 'notice', 'site:TASK_DESK', '3,64 16,54 28,64 21,96 8,91'],
    [56, 32, 'school', null, '44,23 57,15 68,23 65,48 49,49'],
    [66, 74, 'build', 'YARD', '54,59 65,59 77,81 59,89 52,72'],
  ],
  green: [
    [22, 39, 'timber', 'site:LUMBER_YARD', '2,31 14,14 34,23 45,42 41,56 8,54'],
    [80, 31, 'herbs', 'site:HERB_SHED', '63,25 70,15 98,16 99,42 72,46 64,38'],
    [60, 48, 'grain', 'stall:GRAIN', '54,45 61,39 66,50 60,61 55,55'],
    [81, 66, 'barn', 'site:BARN', '65,59 72,49 92,44 100,60 97,89 71,83'],
    [40, 69, 'thresh', 'site:THRESHING_FLOOR', '24,76 37,60 55,63 65,80 52,94 27,90'],
    [48, 24, 'hillPath', 'trip:HILL_PATH', '36,6 49,12 60,30 58,39 49,33 44,21'],
    [66, 14, 'groveTrip', 'trip:BAMBOO_HOLLOW', '57,4 79,1 74,12 63,25 57,22'],
  ],
  fisher: [
    [25, 53, 'pondSite', 'site:FISH_POND', '0,46 13,34 35,46 47,34 57,56 3,72'],
    [81, 54, 'harvest', 'stall:HARVEST', '63,65 66,48 76,36 100,40 100,80 77,73'],
    [51, 73, 'waters', null, '30,86 37,76 46,77 54,58 67,85 60,95 39,92'],
    [53, 28, 'creek', 'trip:CREEK_VALLEY', '43,20 52,16 63,38 59,49 49,40'],
    [72, 21, 'mistTrip', 'trip:MIST_CLIFF', '60,4 90,3 96,20 88,27 67,28'],
  ],
  mine: [
    [21, 50, 'quarry', 'site:STONE_SHOP', '1,50 9,24 29,12 31,41 44,56 25,73 1,70'],
    [52, 74, 'mountain', 'stall:MOUNTAIN', '39,68 48,61 68,69 69,92 44,97 36,89'],
    [80, 52, 'forge', 'SMITH', '62,51 78,31 90,25 100,40 95,73 65,66'],
    [48, 36, 'mineTrip', 'trip:OLD_MINE', '44,26 55,24 58,42 54,49 44,44'],
    [68, 25, 'pineTrip', 'trip:PINE_RIDGE', '58,9 83,5 84,20 68,38 61,45 64,29'],
  ],
  pass: [
    [23, 62, 'quench', 'ENHANCE', '0,32 8,26 32,43 38,83 17,91 0,81'],
    [83, 58, 'salvage', 'SALVAGE', '66,57 76,42 98,29 100,93 66,81'],
    [45, 46, 'trade', 'TRADE', '26,18 50,14 59,46 55,63 36,68 34,41'],
    [67, 32, 'secret', 'trip:SECRET_REALM', '60,32 79,23 85,28 68,44 59,41'],
    [88, 18, 'skyTrip', 'trip:SKY_PEAK', '81,4 99,4 100,24 83,24'],
  ],
  sanctuary: [
    [20, 47, 'alchemy', 'ALCHEMY', '0,35 8,21 37,36 41,63 12,70 0,63'],
    [54, 23, 'dojo', null, '43,8 53,2 65,12 59,32 50,43 45,36'],
    [83, 46, 'forge', 'SMITH', '67,46 80,30 96,23 100,62 85,68 68,62'],
    [46, 61, 'snowTrip', 'trip:SNOW_RIDGE', '29,81 41,59 52,41 61,58 48,68 42,88'],
    [72, 73, 'iceTrip', 'trip:FROST_CAVE', '61,78 69,67 83,69 83,92 65,90'],
  ],
  pier: [
    [57, 42, 'embark', 'dock:voyage', '42,46 52,34 59,4 67,31 76,44 70,57 49,59'],
    [33, 69, 'waters', null, '18,61 46,68 54,85 24,93 12,78'],
    [15, 42, 'trade', 'TRADE', '0,17 30,35 26,60 2,72'],
    [83, 63, 'freight', 'dock:cargo', '77,26 97,20 100,88 77,92'],
  ],
}

export const districtParents = {
  estate: 'home',
  green: 'field',
  fisher: 'sheaf',
  mine: 'cliff',
  dojo: 'river',
  pass: 'citadel',
  sanctuary: 'snow',
  school: 'river',
  kitchens: 'town',
  foundry: 'town',
  pier: 'town',
  waters: 'pier',
}

export function paintedEdge(id, key) {
  const polygon = districts[id]?.find((p) => p[2] === key)?.[4]
  if (!polygon) return ''
  return (
    'M' +
    polygon
      .split(' ')
      .map((pair) => {
        const [x, y] = pair.split(',').map(Number)
        return x * 4 + ' ' + y * 2.25
      })
      .join('L') +
    'Z'
  )
}
