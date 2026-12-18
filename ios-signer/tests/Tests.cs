using System;
using System.IO;
using System.Linq;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace IhomySigner
{
    internal static class Tests
    {
        [STAThread]
        public static void Main()
        {
            CoreTests.Run();
            Console.WriteLine("OK  schedule, bindings, accounts and DPAPI");
            BridgeTests.Run();
            Console.WriteLine("OK  xtool parser and failure isolation");
            ReleaseTests.Run();
            Console.WriteLine("OK  release metadata fixtures");
            var path=Environment.GetEnvironmentVariable("IHOMY_TEST_IPA");
            PackageTests.Run(string.IsNullOrWhiteSpace(path)?null:path);
            Console.WriteLine("OK  IPA checks" + (string.IsNullOrWhiteSpace(path)?" (synthetic only)":" including real build"));
            var app=new Application();
            var a=new Account{Name="我的账户"};
            var s=new Settings{ AutoEnabled=true };
            Policy.AddAccount(s,a);
            Policy.Bind(s,new Phone{Name="我的 iPhone",Udid="10000000-0000000000000000",AccountId=a.Id,LastSuccess=DateTime.UtcNow.AddMinutes(-11),Auto=true});
            var window=new Manager(s);
            window.Exercise();
            app.Shutdown();
            Console.WriteLine("OK  five WPF pages");
        }
    }

    internal sealed partial class Manager
    {
        public void Exercise()
        {
            found.Add(new FoundDevice{Udid=config.Phones[0].Udid,Usb=true,Name="iPhone"});
            scanned=DateTime.UtcNow; discovery="1 台 USB  ·  0 台 Wi-Fi"; packageVersion="18.2";
            var dest=Environment.GetEnvironmentVariable("IHOMY_TEST_PREVIEW");
            var panel=(FrameworkElement)Content;
            for(int i=0;i<5;i++)
            {
                Go(i);
                panel.Measure(new Size(1000,680));
                panel.Arrange(new Rect(0,0,1000,680));
                panel.UpdateLayout();
                if (body.Children.Count<2) throw new Exception("Missing content");
                if(!string.IsNullOrEmpty(dest) && Directory.Exists(dest))
                {
                    var bmp=new RenderTargetBitmap(1000,680,96,96,PixelFormats.Pbgra32);
                    bmp.Render(panel);
                    var encoder=new PngBitmapEncoder();
                    encoder.Frames.Add(BitmapFrame.Create(bmp));
                    using (var stream=File.Create(Path.Combine(dest,"preview-"+i+".png"))) encoder.Save(stream);
                }
            }
        }
    }
}
