using System;
using System.Collections.Generic;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Media;

namespace IhomySigner
{
    internal sealed partial class Manager
    {
        const string Ink="#182F2B", Muted="#5C706C", Leaf="#13725C", Mist="#E4F3EB", Gold="#945719", Sand="#FFF0DB";
        static SolidColorBrush Paint(string hex) => (SolidColorBrush)new BrushConverter().ConvertFromString(hex);
        static TextBlock T(string str,double size=14,string color=Ink,bool bold=false)
        {
            return new TextBlock { Text=str, Foreground=Paint(color), FontSize=size, TextWrapping=TextWrapping.Wrap,
                FontWeight=bold?FontWeights.SemiBold:FontWeights.Normal,VerticalAlignment=VerticalAlignment.Center };
        }

        static TEl Space<TEl>(TEl el,double top=0,double bottom=0,double left=0,double right=0) where TEl:FrameworkElement
        {
            el.Margin=new Thickness(left,top,right,bottom);
            return el;
        }

        static StackPanel Stack(params UIElement[] children)
        {
            var s=new StackPanel();
            foreach(var child in children) s.Children.Add(child);
            return s;
        }

        static StackPanel Line(params UIElement[] children)
        {
            var pan=Stack(children);
            pan.Orientation=Orientation.Horizontal;
            pan.VerticalAlignment=VerticalAlignment.Center;
            return pan;
        }

        static DockPanel Split(UIElement left,UIElement right)
        {
            var pan=new DockPanel();
            DockPanel.SetDock(right,Dock.Right);
            pan.Children.Add(right);
            pan.Children.Add(left);
            return pan;
        }

        static Border Box(UIElement child,string bg="White",int padding=20)
        {
            return new Border { CornerRadius=new CornerRadius(14),Background=Paint(bg),
                Padding=new Thickness(padding),Child=child,Margin=new Thickness(0,0,0,14) };
        }

        static Border Pill(string str,bool warm=false)
        {
            var pill=Box(T(str,12,warm?Gold:Leaf,true),warm?Sand:Mist,0);
            pill.Padding=new Thickness(10,4,10,4);
            pill.Margin=new Thickness(0);
            pill.VerticalAlignment=VerticalAlignment.Center;
            pill.HorizontalAlignment=HorizontalAlignment.Left;
            return pill;
        }

        static Button B(string str,Action action,bool primary=false,bool enabled=true)
        {
            var b=new Button{Content=str,IsEnabled=enabled,VerticalAlignment=VerticalAlignment.Center};
            if(primary) { b.Background=Paint(Leaf); b.Foreground=Brushes.White; }
            b.Click+=(s,e)=>action();
            return b;
        }

        static TextBlock IconText(string glyph,int size,string color)
        {
            var t=T(glyph,size,color);
            t.FontFamily=new FontFamily("Segoe MDL2 Assets");
            return t;
        }

        readonly string[] pages={"我的设备","签名账户","安装包","续签记录","设置"};
        readonly string[] marks={"\uE8EA","\uE77B","\uE7B8","\uE81C","\uE713"};

        void BuildShell()
        {
            var shell=new DockPanel{Background=Paint("#F3F6F5")};
            var side=new DockPanel { Width=204,Background=Paint("#173D35"),LastChildFill=true };
            var brand=Line(new Image{Source=Icon, Width=40,Height=40},Space(Stack(T("ihomy",23,"White",true),T("iOS 签名管理器",12,"#BDDFD0")),0,0,11));
            DockPanel.SetDock(brand,Dock.Top);
            side.Children.Add(Space(brand,28,40,22));
            var bottom=Stack(T("Windows  ·  "+Program.Version,12,"#B2D0C4"),Space(T("关闭窗口后保留在托盘",12,"#B2D0C4"),6));
            DockPanel.SetDock(bottom,Dock.Bottom);
            side.Children.Add(Space(bottom,12,24,22));
            nav=new StackPanel{Margin=new Thickness(14,0,14,0)};
            side.Children.Add(nav);
            DockPanel.SetDock(side,Dock.Left);
            shell.Children.Add(side);
            var main=new DockPanel();
            var footer=new Grid { Background=Brushes.White,Height=43 };
            status=T("",12,Muted);
            subStatus=T("",12,Muted);
            footer.Children.Add(Space(Split(status,subStatus),0,0,26,26));
            DockPanel.SetDock(footer,Dock.Bottom);
            main.Children.Add(footer);
            body=new StackPanel { Margin=new Thickness(30,26,30,18) };
            scroll=new ScrollViewer { VerticalScrollBarVisibility=ScrollBarVisibility.Auto,Content=body,HorizontalContentAlignment=HorizontalAlignment.Stretch };
            main.Children.Add(scroll);
            shell.Children.Add(main);
            Content=shell;
        }

        ScrollViewer scroll;
        void Go(int index) { view=index; RefreshView(); scroll.ScrollToHome(); }

        void RefreshView()
        {
            nav.Children.Clear();
            body.Children.Clear();
            for(int i=0;i<pages.Length;i++) {
                int j=i;
                bool selected=i==view;
                var b=B("",()=>Go(j));
                var fg=selected?"#FFFFFF":"#C5DED6";
                b.Content=Line(IconText(marks[i],18,fg),Space(T(pages[i],15,fg,selected),0,0,14));
                b.Background=selected?Paint("#306253"):Brushes.Transparent;
                b.Padding=new Thickness(16,14,10,14);
                b.HorizontalContentAlignment=HorizontalAlignment.Left;
                nav.Children.Add(Space(b,0,6));
            }
            status.Text=working?progress:discovery;
            subStatus.Text=scanned==DateTime.MinValue?"":scanned.ToLocalTime().ToString("HH:mm")+" 已扫描";
            if(view==0) DevicesPage();
            if(view==1) AccountsPage();
            if(view==2) PackagePage();
            if(view==3) HistoryPage();
            if(view==4) PreferencesPage();
        }

        void Heading(string subtitle,UIElement actions=null)
        {
            var title=Stack(T(pages[view],26,Ink,true),Space(T(subtitle,13,Muted),6,0,0,12));
            body.Children.Add(Space(Split(title,actions??new Border()),0,21));
            if(note!="" || working) {
                banner=T(working?progress:note,13,working?Leaf:Gold);
                body.Children.Add(Box(banner,working?Mist:Sand,12));
            }
        }

        void Info(string text) => MessageBox.Show(this,text,Program.Title,MessageBoxButton.OK,MessageBoxImage.Information);
        bool Confirm(string title,string description) => MessageBox.Show(this,description,title,MessageBoxButton.YesNo,MessageBoxImage.Question,MessageBoxResult.No)==MessageBoxResult.Yes;

        bool Form(string title,Panel fields,string button)
        {
            editing=true;
            try
            {
                var dlg=new Window { Owner=this,WindowStartupLocation=WindowStartupLocation.CenterOwner,
                    SizeToContent=SizeToContent.Height, Width=446, ResizeMode=ResizeMode.NoResize, ShowInTaskbar=false,
                    Background=Paint("#F6F8F7"),FontFamily=FontFamily,Title=title,Resources=Resources };
                var ok=B(button,()=>dlg.DialogResult=true,true);
                var cancel=B("取消",()=>dlg.DialogResult=false);
                cancel.IsCancel=true;
                var row=Line(Space(cancel,0,0,0,8),ok);
                row.HorizontalAlignment=HorizontalAlignment.Right;
                dlg.Content=Space(Stack(T(title,21,Ink,true),Space(fields,18,24),row),20,22,24,24);
                return dlg.ShowDialog()==true;
            }
            finally { editing=false; }
        }

        static ComboBox Select(IEnumerable<string> names)
        {
            var c=new ComboBox { Padding=new Thickness(8,7,8,7),FontSize=14 };
            foreach(string item in names) c.Items.Add(item);
            c.SelectedIndex=0;
            return Space(c,7,16);
        }

        static TextBox Entry(string value)
        {
            var t=new TextBox { Text=value,MaxLength=26 };
            t.Loaded+=(o,e)=>{ t.Focus();t.SelectAll(); };
            return Space(t,7,16);
        }
    }
}
