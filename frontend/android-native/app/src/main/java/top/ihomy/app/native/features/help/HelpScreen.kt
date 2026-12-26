package top.ihomy.app.nativeclient.features.help

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LocalPalette

/**
 * 使用帮助页:纯文案,面向家人,1:1 移植 Web `views/Help.vue` 与 `help.*` i18n。
 * 内容改这里时同步 `frontend/src/i18n/zh-CN.js` 的 help.* 与 `utils/healthShortcut.js`。
 */
private const val SHORTCUT_BODY = """{
  "provider": "SHORTCUT",
  "timezone": "+08:00",
  "samples": [
    { "metric": "STEPS", "period": "DAY", "date": "2026-11-18", "value": 8240, "source": "APPLE" },
    { "metric": "RUNNING_SPEED", "period": "DAY", "date": "2026-11-18", "value": 10.2, "source": "APPLE" },
    { "metric": "RESTING_HR", "period": "DAY", "date": "2026-11-18", "value": 56, "source": "APPLE" },
    { "metric": "HEART_RATE", "period": "POINT", "start": "2026-11-18T09:00:00",
      "end": "2026-11-18T10:00:00", "avg": 72, "min": 60, "max": 96, "count": 58, "source": "APPLE" }
  ],
  "workouts": [
    { "type": "RUNNING", "start": "2026-11-18T07:30:00", "end": "2026-11-18T08:00:00",
      "distanceKm": 5.1, "source": "APPLE" }
  ],
  "sleep": [
    { "stage": "DEEP",  "start": "2026-11-17T23:20:00", "end": "2026-11-18T00:50:00", "source": "APPLE" },
    { "stage": "LIGHT", "start": "2026-11-18T00:50:00", "end": "2026-11-18T03:10:00", "source": "APPLE" },
    { "stage": "REM",   "start": "2026-11-18T03:10:00", "end": "2026-11-18T04:20:00", "source": "APPLE" },
    { "stage": "AWAKE", "start": "2026-11-18T04:20:00", "end": "2026-11-18T04:35:00", "source": "APPLE" }
  ]
}"""

@Composable
fun HelpScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    anchor: String? = null,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val healthRequester = remember { BringIntoViewRequester() }

    LaunchedEffect(anchor) {
        if (anchor == "health") {
            delay(120)
            runCatching { healthRequester.bringIntoView() }
            delay(400)
            runCatching { healthRequester.bringIntoView() }
        }
    }

    fun copyBody() {
        val ok = runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return@runCatching false
            cm.setPrimaryClip(ClipData.newPlainText("ihomy-shortcut", SHORTCUT_BODY))
            true
        }.getOrDefault(false)
        Toast.makeText(
            context,
            if (ok) "已复制" else "复制失败，请手动复制",
            Toast.LENGTH_SHORT,
        ).show()
    }

    EpScaffold(
        title = "帮助",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/help",
    ) {
        Text(
            text = "这一页写给第一次打开 ihomy 的家人。有哪句看不懂,问家里管这套系统的家人就行。",
            color = palette.text2,
            fontSize = 13.5.sp,
            lineHeight = 24.5.sp,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HelpSection("ihomy 是什么") {
                HelpP("ihomy 是一家人共用的一个网址。照片、日记、博客、账本、日程、提醒,都记在这里也在这里看,不用再把文件传来传去。家人住不住在一起,用的都是这一个。")
            }

            HelpSection("家里人有四种身份") {
                HelpUl(
                    listOf(
                        "家长:一家之主。能邀请人进来、改家里人的身份、管全家的设置。",
                        "成员:家里普通一员。能看、能写、能传,但动不了全家的设置。",
                        "孩童:给孩子用的。能看能动的地方少一些,不该看的会挡住。",
                        "访客:不进家门的人。只能看家里主动公开出来的那些。",
                    )
                )
                HelpP("同一个人在不同的家里,身份可以不一样。切到哪个家,就按那个家的身份来。", note = true)
            }

            HelpSection("打开之后从哪儿开始") {
                HelpUl(
                    listOf(
                        "首页是家里的当天:今天有什么事、谁最近发了什么。",
                        "左边一列列着全部功能,手机上在「更多」里,想用哪个点哪个。",
                        "想写点什么:博客写长文章,日记写每天的小事。",
                        "想留个影:先建一本相册,再把照片传进去。",
                        "有事要办:写进计划和提醒,到点会在通知里提示你。",
                        "花销记进账本,借钱还钱记进贷款,家里的长辈放进家谱。",
                        "换一个家:点侧栏底部的头像,选「切换家庭」;手机上在「我的」页里。",
                    )
                )
            }

            HelpSection("手机上怎么用") {
                HelpP("用手机浏览器打开,在浏览器菜单里选「添加到主屏幕」,桌面上就有 ihomy 的图标了,以后点图标直接进,和平时用的软件一样。想让它一直亮着当个氛围屏,打开壁纸页,同样添加一次。")
            }

            HelpSection(
                title = "把手机上的健康数据送进来",
                modifier = Modifier.bringIntoViewRequester(healthRequester),
            ) {
                HelpP("iPhone 不用装我们的软件:用手机自带的「快捷指令」,每天自动把睡眠、步数、心率这些送上来;安卓手机在 App 里点一次授权就行。第一次配置花几分钟,配好之后不用再管。")

                HelpH4("第一步:拿一串钥匙")
                HelpUl(
                    listOf(
                        "在这台手机上打开「设置 → 健康数据」,设备名随便起一个(比如「我的 iPhone」),点「生成」。",
                        "生成出来的那串 hk_ 开头的字符只显示这一次,先复制出来存到备忘录里。",
                        "同一页上方还写着「上传地址」,下一步要用;这串钥匙只够送数据,动不了别的东西。",
                    )
                )

                HelpH4("第二步:在「快捷指令」里做一条")
                HelpUl(
                    listOf(
                        "打开手机自带的「快捷指令」,点右上角的加号,新建一条,名字叫「健康上报」。",
                        "加一个「文本」动作,把下面这段照抄进去,日期和数字先换成你自己的值。",
                        "再加一个「获取 URL 内容」动作:地址填上传地址,方法选 POST。",
                        "在头部里加一行 Authorization,值是 Bearer,一个空格,再跟那串 hk_ 钥匙。",
                        "请求体那一栏选「文件」,再选刚才那段文本(没有「文件」选项就选 JSON,把整段贴进去也一样);先手动点一次运行,返回里看到成功就通了。",
                    )
                )

                Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "请求体照这个填",
                            color = palette.text2,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f),
                        )
                        EpButton(
                            text = "复制这段",
                            onClick = { copyBody() },
                            small = true,
                            kind = EpButtonKind.Primary,
                            plain = true,
                        )
                    }
                    val codeShape = RoundedCornerShape(10.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(codeShape)
                            .background(palette.bg2)
                            .border(1.dp, palette.border, codeShape)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = SHORTCUT_BODY,
                            color = palette.text,
                            fontSize = 12.sp,
                            lineHeight = 19.2.sp,
                            fontFamily = FontFamily.Monospace,
                            softWrap = false,
                        )
                    }
                    HelpP("睡眠只写起止时间,总时长这边自己算;步数、心率这类按天或按小时各写一条。", note = true)
                }

                HelpH4("睡眠的写法对照")
                HelpP("手机里的睡眠阶段是中文,填进去要换成右边这几个;只拿到起止时间、没有阶段也可以,照样能记。")
                HelpUl(
                    listOf(
                        "深度睡眠 → DEEP",
                        "核心睡眠、浅睡 → LIGHT",
                        "快速眼动睡眠 → REM",
                        "清醒 → AWAKE",
                        "在床 → INBED",
                    )
                )

                HelpH4("第三步:让它每天自己跑")
                HelpUl(
                    listOf(
                        "「快捷指令」底部切到「自动化」,新建一条,选「睡眠 → 醒来时」(也可以选时间,比如每天上午九点)。",
                        "下一步选「立即运行」,并把「运行前询问」关掉,不关它会停在问你那一步。",
                        "最后选上面做好的那条「健康上报」。",
                    )
                )

                HelpH4("怎么知道通了")
                HelpUl(
                    listOf(
                        "回到「设置 → 健康数据」点刷新,「最近一次上报」的接收数不是零,就说明收下了。",
                        "打开「健康」那一页,睡眠和步数应该已经在了。",
                        "显示拒收时,页面上会写清第几条、哪一项、为什么;显示跳过通常是那一项你还没打开同意。",
                    )
                )

                HelpH4("几点提醒")
                HelpUl(
                    listOf(
                        "一次最多送两千条,一次跨度最多三十一天;第一次补历史数据分几天送。",
                        "手机没解锁、开着低电量模式时,自动化可能不跑;两三天没看到新数据,就手动点一次那条快捷指令。",
                        "换手机或者钥匙丢了:回「设置 → 健康数据」把旧的删掉,重新生成一串,旧的立刻失效。",
                        "佳明、华为的手表要先在它们自己的 App 里打开「与 Apple 健康共享」,手机上没有的数据这边也不会有。",
                        "在「设置 → 健康数据」导入自己的 Apple 健康导出包，可以查看包内已有的单次跑步距离和用时。每日汇总不会生成训练记录，全天步数也无法反映跑步步频。",
                    )
                )
                HelpP("安卓手机不用这么麻烦:装好 ihomy 的 App,进「设置 → 健康数据」找到「手机同步」,点一次授权就每天自动同步。", note = true)

                HelpH4("华为手机的说明")
                HelpUl(
                    listOf(
                        "华为手机里没有「健康连接」,数据源是「华为运动健康」:步数、距离、卡路里、体重这些基础数据可以每天自动同步。",
                        "睡眠与心率华为暂不向个人应用开放直连;可以在手机的「设置 → 华为帐号 → 隐私中心 → 申请数据副本」勾选「运动健康」,约一周后能拿到数据导出包。",
                        "直连的「授权」入口会在 ihomy 完成华为数据服务开通后,随 App 更新自动出现;导出包上传能力也会随后提供。",
                    )
                )
            }

            HelpSection("内容谁看得见") {
                HelpUl(
                    listOf(
                        "仅自己:只有你自己看得见,家里人也不行。",
                        "家庭可见:同一家人看得见,别的家庭看不到。",
                        "公开:没登录的人也能看,适合想给朋友看的那些。",
                    )
                )
                HelpP("发之前先看一眼范围对不对。照片、相册、视频、书删掉后会先进回收站,七天内可以捞回来,过了就真找不回来了。", note = true)
            }

            HelpSection("出问题了") {
                HelpUl(
                    listOf(
                        "页面还是老样子:关掉重新打开;电脑上按 Ctrl+F5,手机上在浏览器设置里清一下这个网站的数据。",
                        "看不到别人发的东西:先看自己登录没有、现在在哪个家庭,再看是不是被设成了「仅自己」。",
                        "图片视频转不出来:刷新一次,或者等网络好点再试。",
                        "老是被登出:改过密码、或者很久没打开过,重新登一次就好。",
                        "忘了密码:没有自己找回的入口,请家里管这套系统的运维管理员帮你重置。",
                        "页面卡:到设置的个性化设置里,把阴影、毛玻璃、天气这些效果关掉几项,只是少了装饰,功能不受影响。",
                    )
                )
            }

            HelpSection("想加东西、有想法") {
                HelpP("在聊天室里说一声,或者告诉家里管这套系统的运维管理员。页面哪里别扭也一样,说就行。")
            }
        }
    }
}

@Composable
private fun HelpSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    EpCard(
        modifier = modifier.fillMaxWidth(),
        padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Text(
            text = title,
            color = palette.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        content()
    }
}

@Composable
private fun HelpH4(text: String) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
    )
}

@Composable
private fun HelpP(text: String, note: Boolean = false) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text2,
        fontSize = 13.5.sp,
        lineHeight = 25.5.sp,
        modifier = Modifier.fillMaxWidth().then(if (note) Modifier.padding(top = 8.dp) else Modifier),
    )
}

@Composable
private fun HelpUl(items: List<String>) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        items.forEach { item ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = "•",
                    color = palette.text2,
                    fontSize = 13.5.sp,
                    lineHeight = 25.5.sp,
                    modifier = Modifier.width(17.dp),
                )
                Text(
                    text = item,
                    color = palette.text2,
                    fontSize = 13.5.sp,
                    lineHeight = 25.5.sp,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
