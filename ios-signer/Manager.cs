using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Threading;
using Forms = System.Windows.Forms;
using System.Reflection;
using System.Windows.Media.Imaging;
using System.Windows.Controls;
using System.Windows.Media;

namespace IhomySigner
{
    internal sealed partial class Manager : Window
    {
        readonly Settings config;
        readonly DispatcherTimer timer = new DispatcherTimer();
        readonly Dictionary<string,string> accounts = new Dictionary<string,string>();
        readonly Dictionary<string,DateTime> warnings = new Dictionary<string,DateTime>();
        List<FoundDevice> found = new List<FoundDevice>();
        Forms.NotifyIcon tray;
        bool quitting, working, editing, diskError;
        string progress = "", note="", discovery="尚未检测", updateNote="";
        string packageVersion="", runUrl="";
        DateTime scanned = DateTime.MinValue, checkedRelease = DateTime.MinValue;
        int view;
        StackPanel body, nav;
        TextBlock status, subStatus, banner;
        readonly System.Drawing.Icon appIcon;

        public Manager(Settings settings)
        {
            config=settings;
            Title=Program.Title;
            WindowStartupLocation=WindowStartupLocation.CenterScreen;
            Width=Math.Min(1010,SystemParameters.WorkArea.Width);
            Height=Math.Min(710,SystemParameters.WorkArea.Height);
            MinWidth=Math.Min(870,Width);
            MinHeight=Math.Min(560,Height);
            UseLayoutRounding=true;
            FontFamily=new FontFamily("Microsoft YaHei UI, Segoe UI");
            TextOptions.SetTextFormattingMode(this,TextFormattingMode.Display);
            var assembly=Assembly.GetExecutingAssembly();
            using (var stream=assembly.GetManifestResourceStream("Theme.xaml"))
                Resources=(ResourceDictionary)System.Windows.Markup.XamlReader.Load(stream);
            using (var stream=assembly.GetManifestResourceStream("ihomy.ico"))
            using (var original=new System.Drawing.Icon(stream, 48, 48))
                appIcon=(System.Drawing.Icon)original.Clone();
            Icon=System.Windows.Interop.Imaging.CreateBitmapSourceFromHIcon(appIcon.Handle,Int32Rect.Empty,BitmapSizeOptions.FromEmptyOptions());
            BuildShell();
            RefreshView();
            StateChanged += (sender,e)=> { if (WindowState==WindowState.Minimized) Hide(); };
            Closing += (sender,e)=> { if(!quitting) { e.Cancel=true; Hide(); } };
        }

        public void Start(bool hidden)
        {
            var menu=new Forms.ContextMenuStrip();
            menu.Items.Add("打开签名管理器", null, (s,e)=>Restore());
            menu.Items.Add("检查设备和续签时间",null,(s,e)=>Scan(true));
            menu.Items.Add(new Forms.ToolStripSeparator());
            menu.Items.Add("退出", null, (s,e)=>Quit());
            tray=new Forms.NotifyIcon { Icon=appIcon, Text=Program.Title, ContextMenuStrip=menu, Visible=true };
            tray.DoubleClick+=(s,e)=>Restore();
            tray.BalloonTipClicked+=(s,e)=>Restore();
            timer.Interval=TimeSpan.FromMinutes(30);
            timer.Tick+=(s,e)=>Scan(true);
            timer.Start();
            if (!hidden) Show();
            Dispatcher.BeginInvoke(new Action(()=>Scan(true)),DispatcherPriority.Background);
        }

        public void Restore()
        {
            Show();
            if (WindowState==WindowState.Minimized) WindowState=WindowState.Normal;
            Activate();
            if (DateTime.UtcNow-scanned>TimeSpan.FromMinutes(2)) Scan(false);
        }

        void Quit()
        {
            if(working || editing) { Restore(); Info("当前操作结束后再退出，以免中断签名。");return; }
            quitting=true;
            timer.Stop();
            tray.Visible=false;
            tray.ContextMenuStrip.Dispose();
            tray.Dispose();
            appIcon.Dispose();
            Application.Current.Shutdown();
        }

        void Notify(string title,string message,bool alert=false)
        {
            if(tray==null) return;
            tray.ShowBalloonTip(7000,title,message,alert?Forms.ToolTipIcon.Warning:Forms.ToolTipIcon.Info);
        }

        bool Save()
        {
            try { Program.State.Save(config); return true; }
            catch {
                diskError=true; config.AutoEnabled=false;
                note="保存失败，自动续签已暂停。请检查用户目录是否可写，再重启管理器。";
                Notify("配置未保存",note,true);
                RefreshView();
                return false;
            }
        }

        void Hint(string text)
        {
            progress=text;
            RefreshView();
        }

        async void Work(Func<Task> action)
        {
            if(working || editing || diskError) return;
            working=true; note="";
            try { await action(); }
            catch(InvalidOperationException ex) { note=ex.Message.Length<130?ex.Message:"操作失败，请检查 Docker 与设备连接。"; }
            catch(ArgumentException) { note="操作未完成，请检查名称或设备信息。"; }
            catch { note="操作未完成。请检查安装包、Docker Desktop 和 Apple 设备连接。"; }
            finally {
                working=false;
                progress="";
                RefreshView();
            }
        }

        async Task Detect()
        {
            Hint("正在检测 USB 和 Wi-Fi…");
            found=new List<FoundDevice>();
            discovery="连接检查未完成";
            found=await Task.Run(()=>Program.Tool.Discover());
            scanned=DateTime.UtcNow;
            discovery=found.Count(d=>d.Usb)+" 台 USB  ·  "+found.Count(d=>!d.Usb)+" 台 Wi-Fi";
        }

        void Scan(bool scheduled)
        {
            if (working || editing || diskError) return;
            Work(async ()=>{
                try
                {
                    if(packageVersion=="" && !string.IsNullOrEmpty(config.IpaPath)) {
                        Hint("正在校验安装包…");
                        var pkg=await ValidatePackage();
                        if(pkg!=null) packageVersion=pkg.Version;
                    }
                    await Detect();
                    if(scheduled && config.AutoEnabled)
                    {
                        foreach (var phone in config.Phones.ToList())
                        {
                            if (!Policy.Due(config,phone,DateTime.UtcNow) || diskError) continue;
                            var target=Policy.Match(phone,found);
                            if (target!=null) await Sign(phone,target);
                        }
                    }
                }
                finally
                {
                    foreach(var p in config.Phones.Where(x=>x.Auto && x.LastSuccess!=DateTime.MinValue)) {
                        DateTime last;
                        if(DateTime.UtcNow-p.LastSuccess>=TimeSpan.FromDays(6) &&
                           (!warnings.TryGetValue(p.Udid,out last) || DateTime.UtcNow-last>=TimeSpan.FromHours(12))) {
                            warnings[p.Udid]=DateTime.UtcNow;
                            Notify(p.Name+" 需要续签","预计有效期不足一天或已到期，请解锁手机并检查连接与账户。",true);
                        }
                    }
                    if(scheduled && DateTime.UtcNow-checkedRelease>=TimeSpan.FromDays(1) && packageVersion!="")
                        CheckRelease();
                }
            });
        }

        async Task<PackageInfo> ValidatePackage()
        {
            try {
                var pkg=await Task.Run(()=>PackageInfo.Read(config.IpaPath));
                if (pkg.HealthKit && pkg.Hash==config.IpaHash) return pkg;
            } catch { }
            note="安装包缺失或校验失败。请在「安装包」中重新选择可信的 ihomy IPA。";
            return null;
        }

        async Task Sign(Phone phone,FoundDevice target)
        {
            var account=config.Accounts.Single(x=>x.Id==phone.AccountId);
            Hint(phone.Name+"  ·  正在校验安装包…");
            if (await ValidatePackage()==null) {
                Notify("安装包需要检查",note,true);
                return;
            }
            // 先持久化尝试时间，异常退出后也不会立刻重复安装。
            phone.LastAttempt=DateTime.UtcNow;
            if(!Save()) return;
            Hint(phone.Name+"  ·  正在通过 "+(target.Usb?"USB":"Wi-Fi")+" 签名安装，请保持连接…");
            SignResult result;
            try {
                result=await Task.Run(()=>Program.Tool.Install(account.Volume,phone.Udid,target.Usb,config.IpaPath,config.IpaHash));
            } catch {
                result=new SignResult{Message="签名工具暂不可用，请检查 Docker 和网络。"};
            }
            Policy.Finish(config,phone,result,DateTime.UtcNow);
            if(!Save()) return;
            note=phone.Name+"  ·  "+phone.LastMessage;
            Notify(phone.Name+(result.Success?" 续签成功":" 未完成续签"),phone.LastMessage,!result.Success);
        }

        void Manual(Phone p)
        {
            Work(async ()=>{
                await Detect();
                var target=Policy.Match(p,found);
                if (target==null) { note="没有检测到这台 iPhone，请解锁并连接 USB 或启用 Wi-Fi 同步。"; return; }
                var acct=config.Accounts.Single(a=>a.Id==p.AccountId);
                if (!Confirm("给「"+p.Name+"」签名安装？","使用「"+acct.Name+"」和当前 IPA 覆盖安装。正在运行的 ihomy 可能中断。需要确认撤销证书时会拒绝，xtool 仍可能自行更新过期证书及描述文件。")) return;
                await Sign(p,target);
            });
        }

        bool checking;
        async void CheckRelease()
        {
            if(checking || packageVersion=="") return;
            string current=packageVersion;
            checking=true;
            checkedRelease=DateTime.UtcNow;
            updateNote="正在查询 GitHub…";
            RefreshView();
            try {
                var candidate=await Task.Run(()=>Releases.Check(current));
                if(current!=packageVersion) return;
                runUrl=candidate?.Url??"";
                updateNote=candidate==null?"未发现可下载的更新。":"有可下载版本 V"+candidate.Version+"，点击查看构建。";
                if(candidate!=null) Notify("发现新版 ihomy",updateNote);
            } catch { updateNote="暂时无法访问 GitHub，可稍后重试。"; }
            finally { checking=false; RefreshView(); }
        }
    }
}
