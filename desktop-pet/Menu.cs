using System;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;

namespace Ihomy.DesktopPet
{
    internal static class Menu
    {
        internal static Border Build(Preferences prefs, bool loggedIn, Action login, Action<string> open,
                                     Action edit, Action toggle, Action exit, Action close)
        {
            var body = new StackPanel();
            var name = Ui.Text(prefs.Name, 16, "Ink", true);
            name.TextTrimming = TextTrimming.CharacterEllipsis;
            name.ToolTip = prefs.Name;
            var brand = Ui.Text("ihomy", 14, "Accent", true);
            brand.Margin = new Thickness(0, 0, 9, 0);
            var dismiss = Ui.Action(Ui.T("关闭", "Close"), Ui.Icon("close", 18, "Dim"), close);
            var left = new DockPanel();
            left.Children.Add(brand);
            left.Children.Add(name);
            var title = Ui.Pair(left, dismiss);
            title.Margin = new Thickness(6, 0, 0, 4);
            body.Children.Add(title);

            if (!loggedIn)
            {
                string loginLabel = Ui.T("登录", "Sign in");
                var caption = new StackPanel();
                caption.Children.Add(Ui.Icon("login", 22, "Accent"));
                var text = Ui.Text(loginLabel, 13);
                text.Margin = new Thickness(0, 5, 0, 0);
                text.HorizontalAlignment = HorizontalAlignment.Center;
                caption.Children.Add(text);
                var button = Ui.Action(loginLabel, caption, login);
                button.Padding = new Thickness(1, 12, 1, 12);
                button.Margin = new Thickness(3);
                button.Background = Ui.ColorOf("Pad");
                body.Children.Add(button);
            }
            else
            {
                int columns = prefs.Shortcuts.Length == 4 ? 2 : prefs.Shortcuts.Length;
                var items = new UniformGrid { Columns = columns };
                foreach (var route in prefs.Shortcuts)
                {
                    var shortcut = Preferences.Catalog.First(item => item.Path == route);
                    string label = Ui.T(shortcut.Label, shortcut.English);
                    var caption = new StackPanel();
                    caption.Children.Add(Ui.Icon(route, 22, "Accent"));
                    var text = Ui.Text(label, 13);
                    text.Margin = new Thickness(0, 5, 0, 0);
                    text.HorizontalAlignment = HorizontalAlignment.Center;
                    caption.Children.Add(text);
                    var button = Ui.Action(label, caption, () => open(route));
                    button.Padding = new Thickness(1, 8, 1, 8);
                    button.Margin = new Thickness(3);
                    button.Background = Ui.ColorOf("Pad");
                    items.Children.Add(button);
                }
                body.Children.Add(items);
            }
            body.Children.Add(new Border { Background = Ui.ColorOf("Line"), Height = 1, Margin = new Thickness(4, 10, 4, 4) });
            var actions = new DockPanel();
            string editLabel = Ui.T("编辑宠物", "Edit pet");
            string roam = prefs.Roam ? Ui.T("停在这里", "Stay here") : Ui.T("自由行走", "Roam");
            var quit = Ui.Action(Ui.T("退出桌宠", "Quit pet"), Ui.Icon("exit", 17, "Dim"), exit);
            quit.ToolTip = Ui.T("退出桌宠", "Quit pet");
            DockPanel.SetDock(quit, Dock.Right);
            actions.Children.Add(quit);
            actions.Children.Add(Ui.Action(editLabel, Ui.Caption("edit", editLabel, "Accent"), edit));
            actions.Children.Add(Ui.Action(roam, Ui.Caption(prefs.Roam ? "pause" : "go", roam, "Dim"), toggle));
            body.Children.Add(actions);
            return Ui.Sheet(body, 11);
        }

        // Try above, then below, then to either side in unusually short work areas.
        internal static Point Anchor(Rect desk, Rect pet, Size panel)
        {
            double x = pet.Left + (pet.Width - panel.Width) / 2;
            double y = pet.Top - panel.Height + 9;
            if (y < desk.Top)
            {
                y = pet.Bottom - 9;
                if (y + panel.Height > desk.Bottom)
                {
                    x = pet.Right + panel.Width <= desk.Right ? pet.Right : pet.Left - panel.Width;
                    y = pet.Top + (pet.Height - panel.Height) / 2;
                }
            }
            return new Point(Math.Max(desk.Left, Math.Min(x, desk.Right - panel.Width)),
                             Math.Max(desk.Top, Math.Min(y, desk.Bottom - panel.Height)));
        }
    }
}
