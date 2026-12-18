using System;
using System.Diagnostics;
using System.Windows;
using System.Windows.Controls;
using System.Threading.Tasks;
using System.IO;
using Microsoft.Win32;

namespace IhomySigner
{
    internal sealed partial class Manager
    {
        void PackagePage()
        {
            Heading("所有设备使用同一份经确认的安装包，各自签名。",B("选择 IPA",Import,true,Ready));
            var card=Stack(Split(T("ihomy"+(packageVersion!=""?"   V"+packageVersion:""),20,Ink,true),
                Pill(packageVersion!=""?"含 HealthKit 声明":"待校验",packageVersion=="")));
            if(config.IpaHash!="")
            {
                card.Children.Add(Space(T("SHA-256",12,Muted),20,6));
                card.Children.Add(new TextBox {
                    Text=config.IpaHash, IsReadOnly=true,TextWrapping=TextWrapping.Wrap,
                    FontFamily=new System.Windows.Media.FontFamily("Consolas"),FontSize=14 });
                card.Children.Add(Space(T("签名前会复查文件哈希。原始 IPA 的临时签名不能证明发布者身份。",13,Muted),10));
            }
            else card.Children.Add(Space(T("请从可信的个人版构建导入原始 IPA。",14,Muted),12));
            body.Children.Add(Box(card));
            var controls=Line(B("检查新版",CheckRelease,false,!checking && packageVersion!=""));
            if(runUrl!="")controls.Children.Add(Space(B("打开构建页",()=>OpenUrl(runUrl),true),0,0,9));
            body.Children.Add(Box(Stack(T("安装包更新",17,Ink,true),
                Space(T("每天匿名查询一次 GitHub 的公开构建信息。新版由你下载并确认导入，网页热更新仍由 App 独立完成。",14,Muted),9,15),
                controls, Space(T(updateNote,13,Leaf),10))));
            body.Children.Add(Box(Split(Stack(T("检查手机上的 HealthKit 权限",16,Ink,true),
                Space(T("仅连接一台 iPhone，用 USB 检查已安装版本。",13,Muted),6)),B("运行检查",HealthCheck,false,Ready))));
        }

        void OpenUrl(string url)
        {
            try { Process.Start(new ProcessStartInfo(url){ UseShellExecute=true }); }
            catch { Info("无法打开链接，请检查默认浏览器。"); }
        }

        void HealthCheck()
        {
            var script=Path.Combine(AppDomain.CurrentDomain.BaseDirectory,"check-ihomy-healthkit.py");
            if(!File.Exists(script) || !File.Exists(@"C:\Python314\python.exe")) {
                Info("未找到本机配套的 HealthKit 检查工具。");return;
            }
            Work(async ()=>{
                Hint("正在检查 iPhone 上的签名权限…");
                note=await Task.Run(()=>{
                    using(var sha=System.Security.Cryptography.SHA256.Create())
                    using(var file=File.OpenRead(script))
                        if(BitConverter.ToString(sha.ComputeHash(file)).Replace("-","")!="D5109222E5CDFFB8E07786F8DD280F0E7F42561CABCE44306C8BD4FD7D7C498A")
                            return "权限检查工具的内容已变化，请重新安装管理器。";
                    var start=new ProcessStartInfo(@"C:\Python314\python.exe","-I -X utf8 \""+script+"\"") {
                        CreateNoWindow=true,UseShellExecute=false,RedirectStandardOutput=true,RedirectStandardError=true,
                        StandardOutputEncoding=System.Text.Encoding.UTF8
                    };
                    using(var proc=Process.Start(start)){
                        var result=proc.StandardOutput.ReadToEndAsync();
                        var errors=proc.StandardError.ReadToEndAsync();
                        if(!proc.WaitForExit(30000)){ try{proc.Kill();}catch{} return "设备检查超时，请解锁手机。"; }
                        if(proc.ExitCode!=0 || result.Result.Length>600)return "请连接并解锁一台受信任的 iPhone。";
                        return result.Result.Trim().Replace("\r","");
                    }
                });
            });
        }

        void Import()
        {
            var picker=new OpenFileDialog{Title="导入 ihomy iOS 安装包", Filter="iPhone 安装包 (*.ipa)|*.ipa"};
            editing=true;
            try { if(picker.ShowDialog(this)!=true)return; } finally { editing=false; }
            Work(async ()=>{
                Hint("正在核对 IPA 结构和 HealthKit 声明…");
                PackageInfo pkg;
                try { pkg=await Task.Run(()=>PackageInfo.Read(picker.FileName)); }
                catch { note="无法使用该文件，请选择包含 HealthKit 声明的可信 ihomy 个人版 IPA。"; return; }
                if (!Confirm("使用 ihomy V"+pkg.Version+"？",
                    "请确认安装包来自你信任的构建。所有已绑定设备下次续签都会使用这份 IPA。不会立刻安装。\n\nSHA-256\n"+pkg.Hash)) return;
                var copy=await Task.Run(()=>Program.KeepPackage(picker.FileName,pkg));
                config.IpaPath=copy;
                config.IpaHash=pkg.Hash;
                packageVersion=pkg.Version;
                runUrl=updateNote="";
                if(Save())note="已导入 V"+pkg.Version+"。";
            });
        }

        void HistoryPage()
        {
            Heading("仅在本机保留最近 50 条签名结果。");
            if(config.History.Count==0)
                body.Children.Add(Box(Stack(T("还没有续签记录",17,Ink,true),Space(T("成功或失败后，这里会显示时间、设备与处理结果。",14,Muted),10))));
            foreach(var r in config.History)
                body.Children.Add(Box(Stack(Split(Line(Pill(r.Success?"成功":"未完成",!r.Success),Space(T(r.Name,15,Ink,true),0,0,12)),
                    T(Stamp(r.At),13,Muted)),Space(T(r.Message,14,Muted),9)), "White",15));
        }

        void PreferencesPage()
        {
            Heading("这些设置仅对当前 Windows 用户生效。");
            var auto=new CheckBox{Content="自动续签",IsChecked=config.AutoEnabled,IsEnabled=Ready};
            auto.Click+=(s,e)=>{ config.AutoEnabled=auto.IsChecked==true; Save();RefreshView(); };
            var boot=new CheckBox{Content="登录 Windows 时启动并最小化到托盘",IsChecked=Program.AutoStart};
            boot.Click+=(s,e)=>{
                try { Program.AutoStart=boot.IsChecked==true; }
                catch { Info("无法更新此用户的启动项。"); }
                RefreshView();
            };
            body.Children.Add(Box(Stack(boot,Space(T("关闭或最小化窗口后，管理器在托盘中运行。右击托盘图标可完全退出。",13,Muted),8,19),
                auto,Space(T("满 5 天后每半小时检查已绑定设备。暂时失败至少等一小时，登录或证书问题会暂停。时间按 7 天有效期估算。",13,Muted),8))));
            body.Children.Add(Box(Stack(T("在家使用 Wi-Fi 续签",17,Ink,true),
                Space(T("1. 用 USB 连接并信任电脑。在 iTunes 中打开设备的「摘要」，勾选「通过 Wi-Fi 与此 iPhone 同步」并应用。",14,Muted),13),
                Space(T("2. 手机与电脑接入同一局域网，保持电脑唤醒并运行 Docker Desktop。拔线后，在「我的设备」点「刷新连接」。",14,Muted),10),
                Space(T("3. 未发现手机时，请解锁并接上 USB。两种连接同时存在时优先使用线缆。",14,Muted),10,16),
                B("查看 Apple 设置说明",()=>OpenUrl("https://support.apple.com/zh-cn/108347")))));
            body.Children.Add(T("每次续签会重新签名并覆盖安装，可能中断正在使用的 App。管理器会拒绝弹出的撤证确认。",13,Muted));
        }
    }
}
