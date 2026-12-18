using System;
using System.Collections.Generic;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Threading.Tasks;

namespace IhomySigner
{
    internal sealed partial class Manager
    {
        static string Stamp(DateTime t) => t==DateTime.MinValue?"尚无记录":t.ToLocalTime().ToString("MM 月 dd 日  HH:mm");
        static string Tail(string id) => id.Substring(Math.Max(0,id.Length-4)).ToUpperInvariant();
        static string Link(FoundDevice d) => d==null?"未连接":d.Usb?"USB 已连接":"Wi-Fi 已连接";
        bool Ready => !diskError && !working;
        bool Active(Phone p) => p.Auto && config.AutoEnabled && !p.NeedsAction && p.LastSuccess!=DateTime.MinValue;

        void DevicesPage()
        {
            Heading("自动续签时只处理已绑定的 iPhone。",Line(
                Space(B("刷新连接",()=>Scan(false),false,Ready),0,0,0,8),B("＋  添加设备",AddDevice,true,Ready)));
            var live=config.Phones.Count(p=>Policy.Match(p,found)!=null);
            var active=config.Phones.Count(Active);
            var stat=Stack(Line(T(config.AutoEnabled?"自动续签已开启":"自动续签已暂停",17,Leaf,true)),
                Space(T("每 30 分钟检查一次，安装成功满 5 天后尝试续签。",13,"#376254"),7));
            var numbers=Line(T(live.ToString(),25,Leaf,true),Space(T("在线",13,"#376254"),0,0,5,18),
                T(active.ToString(),25,Leaf,true),Space(T("自动续签",13,"#376254"),0,0,5));
            body.Children.Add(Box(Split(stat,numbers),Mist,18));
            if(config.Phones.Count==0)
            {
                body.Children.Add(Box(Stack(T("连接第一台 iPhone",18,Ink,true),
                    Space(T("用 USB 连接并解锁手机，在 iPhone 上信任此电脑。刷新连接后选择设备和签名账户。",14,Muted),10),
                    Space(B("管理签名账户",()=>Go(1)),18)), "White",25));
            }
            foreach (var phone in config.Phones) DeviceCard(phone);
            body.Children.Add(Space(Split(T("无线连接需要在 iTunes 的「摘要」中开启「通过 Wi-Fi 与此 iPhone 同步」。",12,Muted),
                B("连接说明",()=>Go(4))),1,8));
        }

        void DeviceCard(Phone p)
        {
            var account=config.Accounts.Single(x=>x.Id==p.AccountId);
            var connected=Policy.Match(p,found);
            bool initial=p.LastSuccess==DateTime.MinValue;
            var state=p.NeedsAction?"待处理":initial?"待首次安装":Active(p)?"自动续签":"自动续签已关";
            var name=T(p.Name,18,Ink,true);
            name.MaxWidth=240;
            name.TextWrapping=TextWrapping.NoWrap;
            name.TextTrimming=TextTrimming.CharacterEllipsis;
            name.ToolTip=p.Name;
            var accountTitle=T(account.Name+"   ·   设备尾号 "+Tail(p.Udid),13,Muted);
            accountTitle.MaxWidth=275;
            accountTitle.TextTrimming=TextTrimming.CharacterEllipsis;
            accountTitle.TextWrapping=TextWrapping.NoWrap;
            var top=Split(Line(Space(IconText("\uE8EA",32,Leaf),0,0,0,14),
                Stack(name,Space(accountTitle,4))),Line(Space(Pill(Link(connected),connected==null),0,0,0,7),Pill(state,!Active(p))));
            var card=Stack(top,Space(new Border{Height=1,Background=Paint("#E7ECEA")},17,15));
            if(initial) card.Children.Add(T("首次安装须手动确认。成功后按设备设置开始计时。",14,Muted));
            else
            {
                var age=DateTime.UtcNow-p.LastSuccess;
                var expiry=p.LastSuccess.AddDays(Policy.ValidDays);
                var remaining=expiry-DateTime.UtcNow;
                string term=remaining.TotalHours<=0?"预计已到期":remaining.TotalHours<24?"预计剩余 "+Math.Ceiling(remaining.TotalHours)+" 小时":
                    "预计剩余 "+Math.Floor(remaining.TotalDays)+" 天 "+remaining.Hours+" 小时";
                var track=new Grid{Height=6,Background=Paint("#E8EEEB")};
                double part=Math.Max(.001,Math.Min(1,remaining.TotalDays/Policy.ValidDays));
                track.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(part,GridUnitType.Star)});
                track.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1-part,GridUnitType.Star)});
                track.Children.Add(new Border {Background=Paint(remaining.TotalHours<48?"#C7872D":"#31A77F")});
                card.Children.Add(Split(T(term,15,remaining.TotalHours<48?Gold:Ink,true),T("预计到期  "+Stamp(expiry),13,Muted)));
                card.Children.Add(Space(track,10,12));
                string next=age.TotalDays>=Policy.RenewDays?"下次检测时尝试":Stamp(p.LastSuccess.AddDays(Policy.RenewDays));
                if(p.LastAttempt>p.LastSuccess && p.LastAttempt.Add(Policy.RetryDelay)>DateTime.UtcNow)
                    next=Stamp(p.LastAttempt.Add(Policy.RetryDelay))+" 后";
                card.Children.Add(Split(T("上次成功  "+Stamp(p.LastSuccess),13,Muted),T(Active(p)?"续签窗口  "+next:"",13,Muted)));
            }
            if(p.LastAttempt>p.LastSuccess || p.NeedsAction) card.Children.Add(Space(T(p.LastMessage,13,Gold),12));
            var toggle=B(p.Auto?"关闭自动续签":"开启自动续签",()=>{
                p.Auto=!p.Auto;
                if(p.Auto && !config.AutoEnabled) note="请在设置页打开自动续签总开关。";
                Save(); RefreshView();
            },false,Ready);
            card.Children.Add(Space(Split(Line(toggle,Space(B("管理",()=>ManageDevice(p),false,Ready),0,0,8)),
                B(initial?"首次安装":"立即续签",()=>Manual(p),true,Ready && packageVersion!="")),19));
            body.Children.Add(Box(card));
        }

        void AddDevice()
        {
            if(config.Accounts.Count==0) { Go(1); Info("请先添加签名账户。"); return; }
            var list=found.Where(d=>!config.Phones.Any(p=>string.Equals(p.Udid,d.Udid,StringComparison.OrdinalIgnoreCase)))
                .GroupBy(d=>d.Udid,StringComparer.OrdinalIgnoreCase).Select(g=>g.OrderByDescending(x=>x.Usb).First()).ToList();
            if(list.Count==0) { Info("没有待添加的设备。请连接另一台已信任的 iPhone，再点击「刷新连接」。");return; }
            var devices=Select(list.Select(d=>d.Name+"  ·  "+Tail(d.Udid)+"  ·  "+Link(d)));
            var name=Entry("iPhone "+Tail(list[0].Udid));
            devices.SelectionChanged+=(sender,e)=>{ if(devices.SelectedIndex>=0) name.Text="iPhone "+Tail(list[devices.SelectedIndex].Udid); };
            var account=Select(config.Accounts.Select(a=>a.Name));
            var auto=new CheckBox { Content="首次手动安装成功后自动续签",IsChecked=true };
            if(!Form("添加设备",Stack(T("已连接的设备"),devices,T("设备别名"),name,T("签名账户"),account,auto),"绑定设备")) return;
            try {
                Policy.Bind(config,new Phone{Udid=list[devices.SelectedIndex].Udid,AccountId=config.Accounts[account.SelectedIndex].Id,Name=name.Text,Auto=auto.IsChecked==true});
                Save();RefreshView();
            } catch(ArgumentException ex) { Info(ex.Message); }
        }

        void ManageDevice(Phone p)
        {
            var name=Entry(p.Name);
            var account=Select(config.Accounts.Select(a=>a.Name));
            account.SelectedIndex=config.Accounts.FindIndex(a=>a.Id==p.AccountId);
            var remove=new CheckBox{Content="解除绑定，保留手机上的 App"};
            var fields=Stack(T("设备别名"),name,T("签名账户"),account,
                Space(T("更换账户后须重新手动安装。若签名团队变化，可能会新增一个 App。",13,Muted),0,17),remove);
            if(!Form("管理设备  ·  "+Tail(p.Udid),fields,"保存")) return;
            if(remove.IsChecked==true) config.Phones.Remove(p);
            else {
                if(string.IsNullOrWhiteSpace(name.Text)){ Info("请填写设备别名。");return; }
                var id=config.Accounts[account.SelectedIndex].Id;
                if(p.AccountId!=id) {
                    p.AccountId=id;
                    p.NeedsAction=false; p.LastMessage="";
                    p.LastSuccess=p.LastAttempt=DateTime.MinValue;
                }
                p.Name=name.Text.Trim();
            }
            Save();RefreshView();
        }

        void AccountsPage()
        {
            Heading("每个账户使用独立的 Docker 卷。请为不同的 Apple 账户分别添加环境。",B("＋  添加账户",AddAccount,true,Ready));
            foreach(var account in config.Accounts)
            {
                var devices=config.Phones.Where(p=>p.AccountId==account.Id).ToList();
                string login;
                if(!accounts.TryGetValue(account.Id,out login)) login="未检查";
                var label=account.Volume==Account.LegacyVolume?"原 xtool 助手":"独立签名环境";
                var card=Stack(Split(T(account.Name,18,Ink,true),Pill(login,login!="已有登录")),
                    Space(T(label+"   ·   "+devices.Count+" 台设备",14,Muted),8));
                if(devices.Count>0) card.Children.Add(Space(T(string.Join("、",devices.Select(p=>p.Name)),13,Muted),8));
                var rename=B("管理",()=>EditAccount(account,devices.Count),false,Ready);
                var check=B("检查登录",()=>Work(async ()=>{
                    Hint("正在检查本地登录状态…");
                    accounts[account.Id]=await Task.Run(()=>Program.Tool.IsLoggedIn(account.Volume))?"已有登录":"未登录";
                    note="本地状态不代表 Apple 会话仍有效。";
                }),false,Ready);
                var log=B("登录账户",()=>Login(account,devices),true,Ready);
                card.Children.Add(Space(Split(Line(rename),Line(Space(check,0,0,0,8),log)),18));
                body.Children.Add(Box(card));
            }
            body.Children.Add(T("仅在 xtool 独立终端中输入 Apple 密码和验证码。请勿清理签名数据卷，也不要让其他工具轮换同一账户的证书。",13,Muted));
        }

        void Login(Account account,List<Phone> phones)
        {
            if(!Confirm("登录「"+account.Name+"」？","第三方 xtool 将在终端中登录。仅使用此环境原来的 Apple 账户和团队。重新登录会暂停该账户的自动续签，需逐台手动续签成功后恢复。")) return;
            Work(async ()=>{
                foreach(var p in phones) { p.NeedsAction=true; p.LastMessage="登录发生变化。请核对账户并手动续签。"; }
                if(!Save()) return;
                Hint("请在 xtool 终端中完成登录…");
                bool ok=await Task.Run(()=>Program.Tool.Login(account.Volume));
                accounts[account.Id]=ok?"已有登录":"待核实";
                note=ok?"已登录。请到设备页绑定手机或手动续签。":"登录未完成，请核对网络和 Apple 账户。";
            });
        }

        bool ValidAccountName(string name,Account existing)
        {
            if(string.IsNullOrWhiteSpace(name) || config.Accounts.Any(a=>a!=existing && string.Equals(a.Name,name.Trim(),StringComparison.OrdinalIgnoreCase))) {
                Info("请填写不重复的账户别名。");return false;
            }
            return true;
        }

        void AddAccount()
        {
            var field=Entry("");
            var legacy=new CheckBox{Content="关联原 xtool 助手账户", IsEnabled=!config.Accounts.Any(a=>a.Volume==Account.LegacyVolume)};
            if(!Form("添加签名账户",Stack(T("账户别名（例如「家人的账户」）"),field,legacy,
                Space(T("只需填写本机别名。保存后点击「登录账户」，已有环境可直接检查登录。",13,Muted),13)),"添加"))return;
            if(!ValidAccountName(field.Text,null))return;
            var account=new Account { Name=field.Text };
            if(legacy.IsChecked==true)account.Volume=Account.LegacyVolume;
            try { Policy.AddAccount(config,account);Save();RefreshView(); }
            catch(ArgumentException ex){ Info(ex.Message); }
        }

        void EditAccount(Account a,int bound)
        {
            var label=Entry(a.Name);
            var remove=new CheckBox{ Content="从列表移除（保留本机登录数据）",IsEnabled=bound==0 };
            if(!Form("管理账户",Stack(T("账户别名"),label,remove,Space(T(bound==0?"移除独立环境后无法直接从列表恢复。":"先解除设备绑定后才能移除。",13,Muted),10)),"保存"))return;
            if(remove.IsChecked==true)config.Accounts.Remove(a);
            else if(ValidAccountName(label.Text,a))a.Name=label.Text.Trim();
            else return;
            Save();RefreshView();
        }
    }
}
