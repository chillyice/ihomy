import SwiftUI
import UIKit

/// 使用帮助页(对应 Web `views/Help.vue`):面向家人的纯文案说明 + 健康快捷指令请求体示例。
struct HelpView: View {
    @Environment(AppEnvironment.self) private var env
    var scrollToHealth: Bool = false

    @State private var didScroll = false

    private let shortcutBody = """
{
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
}
"""

    var body: some View {
        let palette = env.theme.palette
        ScrollViewReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    toolbar(palette: palette)
                    Text("这一页写给第一次打开 ihomy 的家人。有哪句看不懂,问家里管这套系统的家人就行。")
                        .font(.system(size: 13.5))
                        .lineSpacing(6)
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.top, 16)
                        .padding(.bottom, 16)

                    VStack(alignment: .leading, spacing: 14) {
                        aboutSection(palette: palette)
                        rolesSection(palette: palette)
                        startSection(palette: palette)
                        phoneSection(palette: palette)
                        healthSection(palette: palette).id("health")
                        visibleSection(palette: palette)
                        troubleSection(palette: palette)
                        askSection(palette: palette)
                    }
                }
                .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
                .padding(.vertical, 14)
                .frame(maxWidth: 980, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .background { pageBackground(palette) }
            .onAppear {
                guard scrollToHealth, !didScroll else { return }
                didScroll = true
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                    withAnimation(.easeInOut(duration: 0.25)) {
                        proxy.scrollTo("health", anchor: .top)
                    }
                }
            }
        }
        .navigationTitle("帮助")
        .navigationBarTitleDisplayMode(.inline)
    }

    @ViewBuilder
    private func pageBackground(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            if env.layout.isMobileLayout {
                WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
            } else {
                WarmPaperBackground(palette: palette)
            }
        } else {
            palette.background.ignoresSafeArea()
        }
    }

    private func toolbar(palette: ThemePalette) -> some View {
        HStack {
            Text("帮助")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 14)
        .frame(height: 42)
        .background(palette.isWarm ? AnyView(WarmClothBackground(palette: palette)) : AnyView(palette.card))
        .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 10 : 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 10 : 12, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func sectionCard<Content: View>(_ title: String, palette: ThemePalette, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(palette.text)
            content()
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 16 : 20)
        .padding(.vertical, 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(cardBackground(palette))
        .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 12 : 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 12 : 14, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    @ViewBuilder
    private func cardBackground(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            WarmPaperSurfaceBackground(palette: palette)
        } else {
            palette.card
        }
    }

    private func paragraph(_ text: String, palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 13.5))
            .lineSpacing(6)
            .foregroundStyle(palette.textSecondary)
            .fixedSize(horizontal: false, vertical: true)
    }

    private func bullets(_ items: [String], palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                HStack(alignment: .top, spacing: 7) {
                    Text("•")
                        .font(.system(size: 13.5))
                        .foregroundStyle(palette.textSecondary)
                    paragraph(item, palette: palette)
                }
            }
        }
    }

    private func subheading(_ text: String, palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 13.5, weight: .semibold))
            .foregroundStyle(palette.text)
            .padding(.top, 14)
            .padding(.bottom, 4)
            .fixedSize(horizontal: false, vertical: true)
    }

    private func aboutSection(palette: ThemePalette) -> some View {
        sectionCard("ihomy 是什么", palette: palette) {
            paragraph("ihomy 是一家人共用的一个网址。照片、日记、博客、账本、日程、提醒,都记在这里也在这里看,不用再把文件传来传去。家人住不住在一起,用的都是这一个。", palette: palette)
        }
    }

    private func rolesSection(palette: ThemePalette) -> some View {
        sectionCard("家里人有四种身份", palette: palette) {
            bullets([
                "家长:一家之主。能邀请人进来、改家里人的身份、管全家的设置。",
                "成员:家里普通一员。能看、能写、能传,但动不了全家的设置。",
                "孩童:给孩子用的。能看能动的地方少一些,不该看的会挡住。",
                "访客:不进家门的人。只能看家里主动公开出来的那些。"
            ], palette: palette)
            paragraph("同一个人在不同的家里,身份可以不一样。切到哪个家,就按那个家的身份来。", palette: palette)
                .padding(.top, 8)
        }
    }

    private func startSection(palette: ThemePalette) -> some View {
        sectionCard("打开之后从哪儿开始", palette: palette) {
            bullets([
                "首页是家里的当天:今天有什么事、谁最近发了什么。",
                "左边一列列着全部功能,手机上在「更多」里,想用哪个点哪个。",
                "想写点什么:博客写长文章,日记写每天的小事。",
                "想留个影:先建一本相册,再把照片传进去。",
                "有事要办:写进计划和提醒,到点会在通知里提示你。",
                "花销记进账本,借钱还钱记进贷款,家里的长辈放进家谱。",
                "换一个家:点侧栏底部的头像,选「切换家庭」;手机上在「我的」页里。"
            ], palette: palette)
        }
    }

    private func phoneSection(palette: ThemePalette) -> some View {
        sectionCard("手机上怎么用", palette: palette) {
            paragraph("用手机浏览器打开,在浏览器菜单里选「添加到主屏幕」,桌面上就有 ihomy 的图标了,以后点图标直接进,和平时用的软件一样。想让它一直亮着当个氛围屏,打开壁纸页,同样添加一次。", palette: palette)
        }
    }

    private func healthSection(palette: ThemePalette) -> some View {
        sectionCard("把手机上的健康数据送进来", palette: palette) {
            paragraph("iPhone 不用装我们的软件:用手机自带的「快捷指令」,每天自动把睡眠、步数、心率这些送上来;安卓手机在 App 里点一次授权就行。第一次配置花几分钟,配好之后不用再管。", palette: palette)

            subheading("第一步:拿一串钥匙", palette: palette)
            bullets([
                "在这台手机上打开「设置 → 健康数据」,设备名随便起一个(比如「我的 iPhone」),点「生成」。",
                "生成出来的那串 hk_ 开头的字符只显示这一次,先复制出来存到备忘录里。",
                "同一页上方还写着「上传地址」,下一步要用;这串钥匙只够送数据,动不了别的东西。"
            ], palette: palette)

            subheading("第二步:在「快捷指令」里做一条", palette: palette)
            bullets([
                "打开手机自带的「快捷指令」,点右上角的加号,新建一条,名字叫「健康上报」。",
                "加一个「文本」动作,把下面这段照抄进去,日期和数字先换成你自己的值。",
                "再加一个「获取 URL 内容」动作:地址填上传地址,方法选 POST。",
                "在头部里加一行 Authorization,值是 Bearer,一个空格,再跟那串 hk_ 钥匙。",
                "请求体那一栏选「文件」,再选刚才那段文本(没有「文件」选项就选 JSON,把整段贴进去也一样);先手动点一次运行,返回里看到成功就通了。"
            ], palette: palette)

            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("请求体照这个填")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                    Spacer(minLength: 0)
                    Button {
                        UIPasteboard.general.string = shortcutBody
                        env.showMobileToast("已复制", style: .success)
                    } label: {
                        Text("复制这段")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.brand)
                            .padding(.horizontal, 10)
                            .frame(height: 30)
                            .background(palette.brand.opacity(0.10), in: RoundedRectangle(cornerRadius: palette.isWarm ? 6 : 8, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: palette.isWarm ? 6 : 8, style: .continuous)
                                    .strokeBorder(palette.brand.opacity(0.4), lineWidth: 1)
                            )
                            .frame(minHeight: 36)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
                ScrollView(.horizontal, showsIndicators: true) {
                    Text(shortcutBody)
                        .font(.system(size: 12, design: .monospaced))
                        .lineSpacing(4)
                        .foregroundStyle(palette.text)
                        .textSelection(.enabled)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 10)
                        .fixedSize(horizontal: true, vertical: true)
                }
                .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.5 : 1))
                .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 8 : 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: palette.isWarm ? 8 : 10, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
            }
            .padding(.top, 10)

            paragraph("睡眠只写起止时间,总时长这边自己算;步数、心率这类按天或按小时各写一条。", palette: palette)
                .padding(.top, 8)

            subheading("睡眠的写法对照", palette: palette)
            paragraph("手机里的睡眠阶段是中文,填进去要换成右边这几个;只拿到起止时间、没有阶段也可以,照样能记。", palette: palette)
            bullets([
                "深度睡眠 → DEEP",
                "核心睡眠、浅睡 → LIGHT",
                "快速眼动睡眠 → REM",
                "清醒 → AWAKE",
                "在床 → INBED"
            ], palette: palette)

            subheading("第三步:让它每天自己跑", palette: palette)
            bullets([
                "「快捷指令」底部切到「自动化」,新建一条,选「睡眠 → 醒来时」(也可以选时间,比如每天上午九点)。",
                "下一步选「立即运行」,并把「运行前询问」关掉,不关它会停在问你那一步。",
                "最后选上面做好的那条「健康上报」。"
            ], palette: palette)

            subheading("怎么知道通了", palette: palette)
            bullets([
                "回到「设置 → 健康数据」点刷新,「最近一次上报」的接收数不是零,就说明收下了。",
                "打开「健康」那一页,睡眠和步数应该已经在了。",
                "显示拒收时,页面上会写清第几条、哪一项、为什么;显示跳过通常是那一项你还没打开同意。"
            ], palette: palette)

            subheading("几点提醒", palette: palette)
            bullets([
                "一次最多送两千条,一次跨度最多三十一天;第一次补历史数据分几天送。",
                "手机没解锁、开着低电量模式时,自动化可能不跑;两三天没看到新数据,就手动点一次那条快捷指令。",
                "换手机或者钥匙丢了:回「设置 → 健康数据」把旧的删掉,重新生成一串,旧的立刻失效。",
                "佳明、华为的手表要先在它们自己的 App 里打开「与 Apple 健康共享」,手机上没有的数据这边也不会有。",
                "在「设置 → 健康数据」导入自己的 Apple 健康导出包，可以查看包内已有的单次跑步距离和用时。每日汇总不会生成训练记录，全天步数也无法反映跑步步频。"
            ], palette: palette)
            paragraph("安卓手机不用这么麻烦:装好 ihomy 的 App,进「设置 → 健康数据」找到「手机同步」,点一次授权就每天自动同步。", palette: palette)
                .padding(.top, 8)

            subheading("华为手机的说明", palette: palette)
            bullets([
                "华为手机里没有「健康连接」,数据源是「华为运动健康」:步数、距离、卡路里、体重这些基础数据可以每天自动同步。",
                "睡眠与心率华为暂不向个人应用开放直连;可以在手机的「设置 → 华为帐号 → 隐私中心 → 申请数据副本」勾选「运动健康」,约一周后能拿到数据导出包。",
                "直连的「授权」入口会在 ihomy 完成华为数据服务开通后,随 App 更新自动出现;导出包上传能力也会随后提供。"
            ], palette: palette)
        }
    }

    private func visibleSection(palette: ThemePalette) -> some View {
        sectionCard("内容谁看得见", palette: palette) {
            bullets([
                "仅自己:只有你自己看得见,家里人也不行。",
                "家庭可见:同一家人看得见,别的家庭看不到。",
                "公开:没登录的人也能看,适合想给朋友看的那些。"
            ], palette: palette)
            paragraph("发之前先看一眼范围对不对。照片、相册、视频、书删掉后会先进回收站,七天内可以捞回来,过了就真找不回来了。", palette: palette)
                .padding(.top, 8)
        }
    }

    private func troubleSection(palette: ThemePalette) -> some View {
        sectionCard("出问题了", palette: palette) {
            bullets([
                "页面还是老样子:关掉重新打开;电脑上按 Ctrl+F5,手机上在浏览器设置里清一下这个网站的数据。",
                "看不到别人发的东西:先看自己登录没有、现在在哪个家庭,再看是不是被设成了「仅自己」。",
                "图片视频转不出来:刷新一次,或者等网络好点再试。",
                "老是被登出:改过密码、或者很久没打开过,重新登一次就好。",
                "忘了密码:没有自己找回的入口,请家里管这套系统的运维管理员帮你重置。",
                "页面卡:到设置的个性化设置里,把阴影、毛玻璃、天气这些效果关掉几项,只是少了装饰,功能不受影响。"
            ], palette: palette)
        }
    }

    private func askSection(palette: ThemePalette) -> some View {
        sectionCard("想加东西、有想法", palette: palette) {
            paragraph("在聊天室里说一声,或者告诉家里管这套系统的运维管理员。页面哪里别扭也一样,说就行。", palette: palette)
        }
    }
}
