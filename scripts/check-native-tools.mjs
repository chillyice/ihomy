// Read the actual Web catalog and both native definitions. No generated mirror to update.
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { CATEGORY_IDS, unitsOf, convert } from '../frontend/src/utils/tools/unitTool.js'
import { WORLD_CITIES, WORLD_REGIONS } from '../frontend/src/utils/tools/worldTime.js'

const read = (file) => readFileSync(new URL('../frontend/' + file, import.meta.url), 'utf8')
const android = 'android-native/app/src/main/java/top/ihomy/app/native/features/tools/'
const apple = 'ios-native/Ihomy/Features/Tools/'
const kotlin = read(android + 'UnitToolScreen.kt')
const swift = read(apple + 'UnitToolView.swift')
const kotlinClock = read(android + 'WorldTimeScreen.kt')
const swiftClock = read(apple + 'WorldTimeToolView.swift')
const ids = (source, pattern) => [...source.matchAll(pattern)].map((hit) => hit[1])
const quoted = (s) => ids(s, /"(\w+)"/g)

// Support numeric literals and the km/h fraction, never evaluate source code.
function factor(expression) {
  const values = expression.split('/').map((part) => Number(part.trim().replaceAll('_', '')))
  assert.ok(values.length <= 2 && values.every((n) => Number.isFinite(n) && n > 0), expression)
  return values[0] / (values[1] ?? 1)
}

const groups = {
  Android: [...kotlin.matchAll(/"(\w+)" to LinearGroup\(\s*"\w+",\s*listOf\(([\s\S]+?)\n\s*\),\s*\),/g)].map(([, category, body]) =>
    [category, [...body.matchAll(/UnitDef\("(\w+)",\s*([^)]+)\)/g)].map(([, unit, literal]) => [unit, factor(literal)])],
  ),
  Apple: [...swift.matchAll(/"(\w+)":\s*\[("[^\]]+)\]/g)].map(([, category, body]) =>
    [category, [...body.matchAll(/"(\w+)":\s*([^,\]]+)/g)].map(([, unit, literal]) => [unit, factor(literal)])],
  ),
}
const swiftMenu = [...swift.matchAll(/ToolsUnitCategory\(id: "(\w+)", title: "[^"]+", units: units\(\[([\s\S]+?)\]\)/g)]
assert.deepEqual(swiftMenu.map((m) => m[1]), CATEGORY_IDS, 'Apple category selector')
for (const [, category, text] of swiftMenu) {
  assert.deepEqual(ids(text, /\("(\w+)",/g), unitsOf(category), 'Apple menu ' + category)
}
assert.deepEqual(ids(kotlin.match(/val CATEGORY_LABELS = linkedMapOf\(([^)]+)\)/)[1], /"(\w+)" to /g), CATEGORY_IDS)
assert.deepEqual(quoted(kotlin.match(/val TEMP_UNITS = listOf\(([^)]+)\)/)[1]), unitsOf('temperature'))
let conversions = 0
for (const [platform, categories] of Object.entries(groups)) {
  assert.deepEqual(categories.map(([id]) => id), CATEGORY_IDS.filter((id) => id !== 'temperature'), platform)
  for (const [category, rows] of categories) {
    assert.deepEqual(rows.map(([id]) => id), unitsOf(category), platform + ' ' + category)
    for (const [from, a] of rows) {
      for (const [to, b] of rows) {
        assert.equal(a / b, convert(1, category, from, to), [platform, category, from, to].join(' '))
        conversions++
      }
    }
  }
}

const cities = {
  Android: [...kotlinClock.matchAll(/City\("(\w+)", "[^"]+", "([^"]+)", "(\w+)"\)/g)].map(([, id, zone, region]) => ({ id, zone, region })),
  Apple: [...swiftClock.matchAll(/region\("(\w+)", "[^"]+", \[([^\]]+)\]/g)].flatMap(([, region, entries]) =>
    [...entries.matchAll(/\("(\w+)", "[^"]+", "([^"]+)"\)/g)].map(([, id, zone]) => ({ id, zone, region })),
  ),
}
for (const [platform, rows] of Object.entries(cities)) {
  assert.deepEqual([...new Set(rows.map((city) => city.region))], WORLD_REGIONS, platform + ' regions')
  assert.deepEqual(rows, WORLD_CITIES, platform + ' cities')
}
// 天气码与字体码位并不相同。逐项核对，避免少一段映射后整组天气图标对错位。
const symbols = JSON.parse(read('node_modules/qweather-icons/font/qweather-icons.json'))
const expected = Object.fromEntries(Object.entries(symbols).filter(([id]) => /^\d+$/.test(id)))
const catalogs = {
  Android: read(android + '../weather/WeatherModels.kt').matchAll(/QWeatherRun\((\d+), (\d+), (\d+)\)/g),
  Apple: read(apple + '../Weather/WeatherGlyph.swift').matchAll(/\((\d+), (\d+), (\d+)\),/g),
}
for (const [platform, ranges] of Object.entries(catalogs)) {
  const values = {}
  for (const [, first, last, scalar] of ranges) {
    for (let id = Number(first); id <= Number(last); id++) {
      assert.equal(values[id], undefined, platform + ' duplicate forecast symbol ' + id)
      values[id] = Number(scalar) + id - Number(first)
    }
  }
  assert.deepEqual(values, expected, platform + ' forecast symbols')
}
const bytes = (file) => readFileSync(new URL('../frontend/' + file, import.meta.url))
const font = 'android-native/app/src/main/res/font/qweather_icons.ttf'
assert.deepEqual(bytes(font), bytes('node_modules/qweather-icons/font/fonts/qweather-icons.ttf'), 'shared weather font')
assert.ok(read('ios-native/project.yml').includes('- path: ../' + font), 'iOS font resource')
assert.match(read('ios-native/Ihomy/Resources/Info.plist'), /<key>UIAppFonts<\/key>\s*<array>\s*<string>qweather_icons\.ttf<\/string>/)
console.log(
  'Native catalog OK — ' + conversions + ' conversions, ' + WORLD_CITIES.length + ' time zones and ' +
    Object.keys(expected).length + ' weather symbols on each platform',
)
