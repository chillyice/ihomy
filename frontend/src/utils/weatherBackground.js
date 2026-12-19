import { resolveMorningWeather } from './morningWeather'

const CONFIG_KEY = 'ihomy:weather-bg-config:v1'
const LAST_SCENE_KEY = 'ihomy:weather-bg:last-auto-scene'
const FRAMING_KEY = 'ihomy:weather-bg:framing:v1'
const DEFAULTS = { enabled: true, style: 'photo', size: '2048x2048', refreshDays: 7, sceneTheme: 'auto', scene: '', watermark: false }

const styles = {
  photo:
    '写实风景摄影。保留取景位置应有的透视和尺度；让画面中不同材质各有可信的纹理和反光。色彩接近现场，亮部有层次，暗部保留细节，避免过度锐化和夸张 HDR。',
  film: '彩色胶片摄影。高光柔和过渡，阴影带少量细颗粒，以克制的暖冷对照表现空气和距离，底片边缘裁出画面。',
  watercolor: '透明水彩写生。远景用湿画法晕开，近景以干笔收住边缘，用纸白保留高光；让颜料的沉淀和水痕自然可见。',
  oil: '写生油画。用冷暖色块组织光影，近景用短而有方向的厚笔触，远景薄涂，让空气感拉开距离。',
  illustration: '柔和的手绘插画。铅笔轮廓轻重有别，哑光色块叠出体积，保留纸张肌理，让环境光统一整幅画。',
  minimal: '极简平面插画。以少量轮廓概括近、中、远景，用三到五种协调的颜色区分空间，形状边缘干净，保留大片安静色面。',
}
export const weatherStyleIds = Object.keys(styles)
const legacyStyles = {
  写实摄影质感: 'photo',
  水彩手绘风: 'watercolor',
  油画细腻笔触: 'oil',
  温柔插画风格: 'illustration',
  极简扁平插画: 'minimal',
}

function normalizeConfig(raw) {
  let style = raw?.style
  if (!Object.hasOwn(styles, style)) style = Object.hasOwn(legacyStyles, style) ? legacyStyles[style] : DEFAULTS.style
  const scene = typeof raw?.scene === 'string' ? raw.scene.trim().slice(0, 200) : ''
  const legacyTheme = scene ? 'custom' : 'auto'
  const sceneTheme = weatherSceneThemes.includes(raw?.sceneTheme) ? raw.sceneTheme : legacyTheme
  return {
    ...DEFAULTS,
    ...raw,
    style,
    sceneTheme,
    scene,
  }
}

export function readWeatherBgConfig() {
  try {
    return normalizeConfig(JSON.parse(localStorage.getItem(CONFIG_KEY)))
  } catch {
    return { ...DEFAULTS }
  }
}

export function saveWeatherBgConfig(config) {
  localStorage.setItem(CONFIG_KEY, JSON.stringify(normalizeConfig(config)))
}

const atmosphere = {
  clear: '空气通透，远处轮廓清晰，受光面与背光面分明。',
  cloud: '层次不同的云团之间透出天空，地面明暗随云隙变化。',
  overcast: '连绵云层遮住天空，漫射光包裹景物，地面几乎没有硬阴影。',
  rain: '连续的云层遮住日轮，湿润表面映出柔和天光。用落在水面的涟漪或沿物体边缘滴落的雨珠表现正在下雨。',
  thunder: '积雨云压低天际，阵风将雨幕吹斜，远处的轮廓时隐时现，保留云底的明暗层次。',
  snow: '少量近处雪花清晰可辨，远处融入空气；积雪沿着朝上的表面堆叠，背风处略厚。',
  fog: '空气中的雾逐层吞没景物，近处仍有清晰纹理，远处轮廓与天空融为一体。',
  dust: '悬浮尘粒使远景发灰、反差减弱，天际线隐约透出，近处轮廓仍然可辨。',
  wind: '用现场能被风带动的细节表现一致的风向，区分迎风处与遮蔽处。',
  sleet: '湿雪与雨滴一同落下，近处的表面留下薄薄的融雪，边缘化作水珠。',
}

// 同一地点按景别选内容，避免高空远眺时又要求看清绳结、草叶等细节。
const subjects = (near, medium, wide) => ({ near, medium, wide })
const scenes = {
  city: {
    城市轻轨站外: subjects('轨道旁的碎石间钻出野草', '一列车正滑出弯道', '高架轨道穿过成片楼群'),
    老城骑楼街: subjects('磨圆的石阶旁倚着一辆单车', '送货三轮车驶过连拱廊', '几条窄巷汇入宽阔的街口'),
    临江商务区: subjects('石栏的缺口露出江面', '渡轮经过玻璃幕墙的倒影', '跨江大桥把两岸天际线连在一起'),
    山城住宅区: subjects('陶盆沿楼梯扶手排开', '缆车掠过层叠的屋顶', '坡道串起高低错落的街坊'),
    城市旧厂区: subjects('砖墙缝里生出攀藤', '锯齿形厂房旁停着一辆货车', '旧烟囱与新建的塔楼隔街相望'),
    城市高架桥下: subjects('桥墩旁一排单车的车轮彼此交叠', '公交车绕过粗大的桥墩', '多层匝道在街区上空分岔'),
  },
  coast: {
    潮间带礁盘: subjects('潮池里露出一簇藤壶', '碎浪翻过成排黑色礁石', '海岬把外海和内湾分开'),
    渔港防波堤: subjects('粗麻缆绳盘在系船柱上', '渔船从堤口驶回港池', '长堤围出半月形避风港'),
    海边沙丘: subjects('沙纹在一丛滨草根部拐弯', '木栈道翻过起伏的沙脊', '几道浅色沙洲分隔海湾'),
    海蚀崖岸: subjects('海水在岩缝间留下细碎泡沫', '浪头穿过天然石拱', '数座孤立的海蚀柱排入外海'),
    海滨浴场: subjects('退浪绕过一枚贝壳', '空旷沙滩上立着木质瞭望台', '长长的浪线沿着海滩弯向岬角'),
    海岛渡口: subjects('旧轮胎护舷贴着斑驳的木桩', '小渡船靠近浮桥', '岛屿之间拖出一道渡船尾迹'),
  },
  park: {
    植物园温室外: subjects('叶片贴着弧形玻璃', '小径绕过成片花圃', '几座玻璃穹顶从林间升起'),
    湖滨公园: subjects('芦苇之间露出水鸟的倒影', '一对水鸟游过拱桥', '环湖步道绕过湖心岛'),
    街心公园: subjects('木椅边落着几粒树籽', '长椅旁停着一辆童车', '树冠间散落着几块小草坪'),
    森林公园: subjects('盘曲树根越过一块青石', '木桥跨过林间溪流', '林中空地被不同高度的树冠围住'),
    公园大草坡: subjects('草叶间藏着一只松果', '慢跑者经过坡顶的孤树', '跑道环绕起伏的开阔草坪'),
    园林水榭外: subjects('檐瓦末端探出几枝细叶', '曲廊在假山旁转折', '亭台和白墙把池岸分成几进庭院'),
  },
  plaza: {
    剧院广场: subjects('石阶边缘嵌着窄铜条', '几位行人经过拱形门廊', '扇形台阶铺向弧形剧院'),
    滨水广场: subjects('花岗岩台阶没入水面', '孩子追着鸽群跑过亲水平台', '阶梯状平台沿河岸逐级展开'),
    市政广场: subjects('彩石拼花在铺地间转折', '弧形石雕旁有几位路人', '几座公共建筑围合出椭圆形广场'),
    车站前广场: subjects('旅行箱的小轮滚过地砖缝', '旅客穿过挑高雨棚', '宽阔的人行轴线通向车站穹顶'),
    老城小广场: subjects('石砌水池边沿长出苔藓', '石泉旁聚着一群鸽子', '塔楼和红瓦房围着一片石板地'),
    美术馆广场: subjects('金属雕塑表面映出变形的铺地', '镂空雕塑框住经过的人影', '几何体建筑分列下沉广场两侧'),
  },
  cyber: {
    机械城维修栈桥: subjects('机械臂的夹爪扣住合金接头', '检修机械臂悬停在涡轮旁', '栈桥网连接数座动力塔'),
    未来港区: subjects('无人吊机的吊钩绷紧钢缆', '无人吊机正移送货舱', '成排装卸塔沿着人工港湾延伸'),
    高架磁轨枢纽: subjects('磁轨护板的缝隙透出微光', '悬浮车厢刚刚离站', '数条磁轨在空中交错换层'),
    露天机械船坞: subjects('液压杆顶开一片磨损的舱甲', '维修机器人攀上船体', '巨型舰体躺在阶梯状干船坞中'),
    赛博城区冷却场: subjects('管线接头露出细密的散热片', '扇叶在防护网后缓慢转动', '成束的冷却管跨过工业城区'),
    空中货运平台: subjects('停机坪上的金属卡榫刚刚松开', '无人货艇垂直离开泊位', '多层起降平台环绕中枢塔'),
  },
  countryside: {
    山村梯田: subjects('田埂上的草根抓住碎土', '农人挑着竹筐走过田埂', '层层田面顺着等高线绕过山坳'),
    水乡村口: subjects('小船的木桨搁在石阶边', '一艘小船钻过村口石桥', '沿河的瓦屋在支流交汇处分开'),
    田野机耕道: subjects('车辙里散落几截秸秆', '拖拉机正拐入田间', '不同深浅的田块拼成大片网格'),
    乡间果园: subjects('粗糙枝杈上系着细麻绳', '木梯斜靠在一棵果树旁', '成行果树从缓坡延伸到村边'),
    村边牧场: subjects('木栅栏的结疤旁绕着草茎', '几头牛缓缓走过饮水槽', '牧草地被矮石墙分成几片'),
    农舍院外: subjects('竹筛搭在石磨边沿', '几只鸡在柴垛边觅食', '散落的院落之间穿插着农田'),
  },
  mountain: {
    高山湖畔: subjects('水纹在浅滩的卵石上晃动', '一片碎石滩探入湖面', '群峰环抱狭长的湖盆'),
    峡谷溪床: subjects('急流从两块砾石之间挤过', '溪水绕过巨石跌落成潭', '河道在两壁间连续转弯'),
    山脊步道: subjects('碎石间露出层叠岩片', '步道绕过突出的岩角', '数道山梁在垭口交汇'),
    石灰岩峰林: subjects('石缝中扎着一株矮松', '孤峰脚下露出天然岩洞', '锥形山峰从谷地拔起'),
    山间瀑布: subjects('水珠从青苔边缘弹起', '水流沿岩台分成几股', '一道白瀑悬在陡峭山壁间'),
    高原砾石坡: subjects('片岩上生着斑驳的地衣', '一小群岩羊横穿石坡', '裸露的岩层在山腰起伏成带'),
  },
}
const themeIds = Object.keys(scenes)
export const weatherSceneThemes = ['auto', ...themeIds, 'custom']

const viewpoints = {
  near: ['近景，贴近主体平视，保留周围环境', '近景，从上方斜俯看细节', '近景，用广角突出近大远小的透视', '近景，透过前景的缝隙看过去'],
  medium: ['中景，以人眼高度平视', '中景，降低机位微微仰视', '中景，从稍高处斜向下看', '中景，隔着一段距离用长焦拉近'],
  wide: ['全景，从高空斜向下俯瞰', '全景，在开阔处平视远方', '全景，用广角把近处地形和天际一同收入画面', '全景，从远处用长焦压缩空间层次'],
}
const compositions = [
  '从左向右斜看，线条从左下方伸向右侧纵深',
  '从右向左斜看，线条从右下方伸向左侧纵深',
  '正对主体，沿中轴向深处展开，两侧景物相互呼应',
  '侧看主体，让视线从左侧三分处移向右边的开阔空间',
  '侧看主体，让视线从右侧三分处移向左边的开阔空间',
  '横向取景，让景物沿水平方向铺开，形成疏密相间的节奏',
]

function pick(items, previous) {
  const choices = items.filter((item) => item !== previous)
  return choices[Math.floor(Math.random() * choices.length)]
}

function readFraming() {
  try {
    return JSON.parse(localStorage.getItem(FRAMING_KEY)) || {}
  } catch {
    return {}
  }
}

function composeScene(theme) {
  const last = readFraming()
  const places = Object.keys(scenes[theme])
  // 每个主题独立随机走完一轮，跨轮也避开刚用过的地点。
  const visited = Array.isArray(last.visited?.[theme]) ? last.visited[theme] : []
  const remaining = places.filter((place) => !visited.includes(place))
  const place = remaining.length ? pick(remaining) : pick(places, visited.at(-1))
  const distance = pick(Object.keys(viewpoints), last.distance)
  const composition = pick(compositions, last.composition)
  const subject = scenes[theme][place][distance]
  const angle = pick(viewpoints[distance])
  return {
    setting: `${place}，${subject}。${angle}。${composition}`,
    framing: {
      visited: { ...last.visited, [theme]: remaining.length ? [...visited, place] : [place] },
      distance,
      composition,
    },
  }
}

function nextAutoTheme() {
  try {
    const last = themeIds.indexOf(localStorage.getItem(LAST_SCENE_KEY))
    if (last >= 0) return themeIds[(last + 1) % themeIds.length]
  } catch {}
  return pick(themeIds)
}

// 仅在拿到新图后提交本次取景，缓存、冷却回图和失败都不消耗候选。
export function rememberWeatherArtwork({ autoTheme, framing }) {
  if (!framing) return
  try {
    if (autoTheme) localStorage.setItem(LAST_SCENE_KEY, autoTheme)
    localStorage.setItem(FRAMING_KEY, JSON.stringify(framing))
  } catch {}
}

function lightAt(hour) {
  if (hour < 6 || hour >= 19) return '夜间，保留夜色和局部微光'
  if (hour < 9) return '清晨，光线从较低处入景'
  if (hour >= 16) return '傍晚，环境光逐渐转弱'
  return '白天，按云量控制光照强弱'
}

export function weatherArtwork(weather, config, now = new Date()) {
  const { style, scene, size, watermark } = config
  const hour = now.getHours()
  const night = hour < 6 || hour >= 19
  const southern = Number(weather.locationId?.split(',')[1]) < 0
  const season = ['冬', '春', '夏', '秋'][Math.floor(((now.getMonth() + (southern ? 7 : 1)) % 12) / 3)]
  let condition = resolveMorningWeather(weather)
  if (/雨夹雪|雨雪/.test(weather.text)) condition = 'sleet'
  else if (/霾|尘|沙/.test(weather.text)) condition = 'dust'
  else if (Number(weather.iconCode) >= 200 && Number(weather.iconCode) < 300) condition = 'wind'
  let precipitation = ''
  if (['rain', 'snow', 'thunder', 'sleet'].includes(condition)) {
    if (Number(weather.precipLevel) >= 3) precipitation = '降水密集成幕，远景能见度明显下降。'
    else if (Number(weather.precipLevel) === 1) precipitation = '降水稀疏轻细，远景依然可辨。'
  }
  const fixedTheme = Object.hasOwn(scenes, config.sceneTheme) ? config.sceneTheme : null
  const customScene = config.sceneTheme === 'custom' || config.sceneTheme == null ? scene : ''
  const autoTheme = fixedTheme || customScene ? null : nextAutoTheme()
  const { setting, framing } = customScene ? { setting: customScene } : composeScene(fixedTheme || autoTheme)
  const prompt = [
    '生成一幅铺满画面的户外环境景象，像在现场亲眼看见的一个瞬间。',
    styles[style],
    `取景意向：${setting}。主要景物避开上下边缘，裁成宽幅后仍能看清，画面两侧明暗过渡柔和。`,
    `${season}季的${lightAt(hour)}。${atmosphere[condition]}${precipitation}画面中可见的景物遵循一致的光照和能见度。`,
    '整幅画只呈现景物。避开招牌、广告牌和带字物品。画面任何位置都不要出现文字、字母、数字、城市名、天气名称、温度、日期、题款、签名、标志或天气图标；不要制作海报、预报卡片、边框或界面叠层。',
  ].join('\n')
  // 昼夜、季节保留原有粒度，小时和日期不触发额外生成。城市只用于缓存和相册。
  // 旧的自动与自定义图片仍可命中；只有主动选定的主题才进入缓存键。
  const settings = [condition, style, customScene || '', size, watermark]
  if (fixedTheme) settings.push(fixedTheme)
  const key = [weather.city, weather.text, weather.iconCode, night ? 'night' : 'day', season, JSON.stringify(settings)].join('|')
  return { prompt, key, autoTheme, framing }
}
