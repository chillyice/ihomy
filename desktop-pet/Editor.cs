using System;
using System.Collections.Generic;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Shapes;

namespace Ihomy.DesktopPet
{
    internal sealed class Editor
    {
        private readonly Preferences draft;
        private readonly Func<Preferences, bool> save;
        private readonly List<string> selected;
        private readonly TextBox name = new TextBox { MaxLength = Preferences.MaxNameLength };
        private readonly TextBlock count = Ui.Text("", 13, "Dim");
        private readonly TextBlock error = Ui.Text("", 12, "Alert");
        private PetView preview;
        private Grid stage;
        private RadioButton coatFirst;
        private static readonly Heading[] Views = {
            Heading.Side, Heading.Away, Heading.Back, Heading.Away,
            Heading.Side, Heading.Toward, Heading.Front, Heading.Toward
        };
        private readonly Slider size = new Slider { Minimum = 80, Maximum = 200, TickFrequency = 5 };
        private readonly Slider speed = new Slider { Minimum = 20, Maximum = 100, TickFrequency = 5 };
        private readonly ToggleButton roam = new ToggleButton();
        private readonly string title = Ui.T("编辑宠物", "Edit pet");
        internal readonly Border View;
        internal Action Close;

        internal Editor(Preferences prefs, Func<Preferences, bool> onSave, double maxHeight)
        {
            draft = prefs.Copy();
            selected = new List<string>(draft.Shortcuts);
            save = onSave;
            var content = new StackPanel();
            content.Children.Add(Appearance());
            content.Children.Add(Motion());
            content.Children.Add(Shortcuts());
            var scroll = new ScrollViewer { VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
                HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled, Content = content,
                MaxHeight = Math.Max(90, maxHeight - 166), Focusable = false };
            var header = Ui.Pair(Ui.Text(title, 20, "Ink", true),
                Ui.Action(Ui.T("关闭", "Close"), Ui.Icon("close", 19, "Dim"), () => Close()));
            header.Background = Brushes.Transparent;
            header.Margin = new Thickness(0, 0, 0, 14);
            header.Cursor = Cursors.SizeAll;
            var panel = new StackPanel();
            panel.Children.Add(header);
            panel.Children.Add(scroll);
            panel.Children.Add(Footer());
            View = Ui.Sheet(panel, 20);
            Ui.DragWindow(header);
            Ui.DragWindow(View);
        }

        private DockPanel Appearance()
        {
            var backdrop = (Grid)Ui.Resource("Backdrop.xaml");
            backdrop.Margin = new Thickness(0, 0, 17, 0);
            stage = (Grid)backdrop.FindName("Stage");
            var fields = new StackPanel();
            string label = Ui.T("名字", "Name");
            fields.Children.Add(Ui.Text(label, 13, "Dim"));
            name.Text = draft.Name;
            AutomationProperties.SetName(name, label);
            name.Margin = new Thickness(0, 4, 0, 0);
            fields.Children.Add(name);
            fields.Children.Add(SpeciesChoices());
            fields.Children.Add(Choices(Ui.T("毛色", "Coat"), new[] { Ui.T("焦糖", "Caramel"), Ui.T("雾蓝", "Blue"),
                Ui.T("奶油", "Cream"), Ui.T("夜色", "Midnight") }, draft.Coat, true));
            fields.Children.Add(Choices(Ui.T("配饰", "Accessory"), new[] { Ui.T("铃铛", "Bell"), Ui.T("蝴蝶结", "Bow"),
                Ui.T("小芽", "Leaf"), Ui.T("无", "None") }, draft.Accessory, false));
            UpdatePreview();
            var row = new DockPanel();
            row.Children.Add(backdrop);
            row.Children.Add(fields);
            return row;
        }

        private StackPanel SpeciesChoices()
        {
            var group = new StackPanel { Margin = new Thickness(0, 8, 0, 0) };
            string title = Ui.T("物种", "Species");
            group.Children.Add(Ui.Text(title, 13, "Dim"));
            var choices = new UniformGrid { Columns = 2, Margin = new Thickness(-2, 4, -2, 0) };
            string[] options = { Ui.T("小狗", "Dog"), Ui.T("小猫", "Cat") };
            for (int i = 0; i < options.Length; i++)
            {
                int choice = i;
                var button = new RadioButton { GroupName = "Species", IsChecked = draft.Species == i,
                    Margin = new Thickness(2, 0, 2, 0), Height = 33, Padding = new Thickness(0),
                    Background = Ui.ColorOf("Pad"), Content = options[i] };
                AutomationProperties.SetName(button, title + " " + options[i]);
                button.Checked += delegate {
                    draft.Species = choice;
                    UpdatePreview();
                };
                choices.Children.Add(button);
            }
            group.Children.Add(choices);
            return group;
        }

        private StackPanel Choices(string title, string[] options, int index, bool fur)
        {
            var group = new StackPanel { Margin = new Thickness(0, 8, 0, 0) };
            group.Children.Add(Ui.Text(title, 13, "Dim"));
            var choices = new UniformGrid { Columns = 4, Margin = new Thickness(-2, 4, -2, 0) };
            var colors = new[] { "#F4AC5A", "#92A1A8", "#F6DCB4", "#584842" };
            for (int i = 0; i < options.Length; i++)
            {
                int choice = i;
                var button = new RadioButton { GroupName = title, IsChecked = index == i,
                    Margin = new Thickness(2, 0, 2, 0), Height = 33, Padding = new Thickness(0),
                    Background = Ui.ColorOf("Pad"), Content = options[i] };
                AutomationProperties.SetName(button, title + " " + options[i]);
                if (fur)
                {
                    button.ToolTip = options[i];
                    if (i == 0) coatFirst = button;
                    button.Content = new Ellipse { Width = 21, Height = 21, Stroke = Ui.ColorOf("Line"),
                        Fill = new SolidColorBrush((Color)ColorConverter.ConvertFromString(colors[i])) };
                }
                button.Checked += delegate {
                    if (fur) draft.Coat = choice;
                    else draft.Accessory = choice;
                    UpdatePreview();
                };
                choices.Children.Add(button);
            }
            group.Children.Add(choices);
            return group;
        }

        private void UpdatePreview()
        {
            bool cat = draft.Species == Preferences.CatSpecies;
            if (preview == null || (preview is Cat) != cat)
            {
                PetView next;
                if (cat)
                {
                    var kitten = new Cat { Rest = 3 };
                    next = kitten;
                }
                else
                {
                    var puppy = new Dog { Rest = 3 };
                    next = puppy;
                }
                if (preview != null && stage != null) stage.Children.Remove(preview);
                preview = next;
                if (stage != null) stage.Children.Add(preview);
            }
            if (coatFirst != null)
                coatFirst.ToolTip = cat ? Ui.T("橘糖", "Ginger") : Ui.T("焦糖", "Caramel");
            preview.Coat = draft.Coat;
            preview.Accessory = draft.Accessory;
            preview.Height = preview.Width = 58 + draft.Size * .47;
            preview.InvalidateVisual();
        }

        internal void Animate(double seconds)
        {
            preview.Time += seconds;
            // First show the outfit seated, then turn through all eight headings.
            int pose = (int)(preview.Time / 3) % (Views.Length + 1);
            preview.Walking = pose > 0 && roam.IsChecked == true;
            preview.Rest = preview.Walking ? 0 : 3;
            if (preview.Walking)
            {
                preview.View = Views[pose - 1];
                preview.Right = pose <= 2 || pose >= 7;
                preview.Cycles += seconds * Stride.CyclesPerSecond(speed.Value, draft.Size);
            }
            preview.InvalidateVisual();
        }

        private StackPanel Motion()
        {
            var panel = new StackPanel { Margin = new Thickness(0, 15, 0, 0) };
            string label = Ui.T("自由行走", "Roam");
            roam.IsChecked = draft.Roam;
            roam.Padding = new Thickness(9, 4, 9, 4);
            roam.Background = Ui.ColorOf("Pad");
            AutomationProperties.SetName(roam, label);
            Action update = delegate {
                speed.IsEnabled = roam.IsChecked == true;
                roam.Content = Ui.Caption(speed.IsEnabled ? "check" : "pause", label, speed.IsEnabled ? "Accent" : "Dim");
            };
            roam.Click += delegate { update(); };
            update();
            panel.Children.Add(Ui.Pair(Ui.Text(Ui.T("活动", "Movement"), 15, "Ink", true), roam));
            var scales = new UniformGrid { Columns = 2, Margin = new Thickness(-10, 7, -10, 0) };
            size.Value = draft.Size;
            speed.Value = draft.Speed;
            size.ValueChanged += delegate { draft.Size = (int)size.Value; UpdatePreview(); };
            scales.Children.Add(Scale(Ui.T("大小", "Size"), size));
            scales.Children.Add(Scale(Ui.T("步速", "Speed"), speed));
            panel.Children.Add(scales);
            return panel;
        }

        private static StackPanel Scale(string title, Slider slider)
        {
            AutomationProperties.SetName(slider, title);
            var panel = new StackPanel { Margin = new Thickness(10, 0, 10, 0) };
            var value = Ui.Text(slider.Value.ToString("0"), 13, "Accent", true);
            slider.ValueChanged += delegate { value.Text = slider.Value.ToString("0"); };
            panel.Children.Add(Ui.Pair(Ui.Text(title, 13, "Dim"), value));
            panel.Children.Add(slider);
            return panel;
        }

        private StackPanel Shortcuts()
        {
            var panel = new StackPanel { Margin = new Thickness(0, 10, 0, 0) };
            panel.Children.Add(Ui.Pair(Ui.Text(Ui.T("快捷菜单", "Shortcuts"), 15, "Ink", true), count));
            var grid = new UniformGrid { Columns = 4, Margin = new Thickness(-3, 5, -3, -3) };
            count.Text = selected.Count + " / 6";
            foreach (var item in Preferences.Catalog)
            {
                string label = Ui.T(item.Label, item.English);
                var button = new ToggleButton { Content = Ui.Caption(item.Path, label, "Ink"),
                    Margin = new Thickness(3), Padding = new Thickness(0, 6, 0, 6),
                    Background = Ui.ColorOf("Pad"), IsChecked = selected.Contains(item.Path) };
                AutomationProperties.SetName(button, label);
                button.Click += delegate {
                    error.Text = "";
                    if (button.IsChecked == true && selected.Count == 6)
                    {
                        button.IsChecked = false;
                        error.Text = Ui.T("最多选 6 个，请先取消一项。", "Remove a shortcut to add another.");
                    }
                    else if (button.IsChecked == true) selected.Add(item.Path);
                    else selected.Remove(item.Path);
                    count.Text = selected.Count + " / 6";
                };
                grid.Children.Add(button);
            }
            panel.Children.Add(grid);
            return panel;
        }

        private DockPanel Footer()
        {
            var buttons = Ui.Row();
            string cancel = Ui.T("取消", "Cancel"), ok = Ui.T("保存", "Save");
            var saveButton = Ui.Action(ok, ok, Apply);
            saveButton.Background = Ui.ColorOf("Accent");
            saveButton.Foreground = Ui.ColorOf("Paper");
            saveButton.IsDefault = true;
            saveButton.Width = 85;
            saveButton.Margin = new Thickness(8, 0, 0, 0);
            buttons.Children.Add(Ui.Action(cancel, cancel, () => Close()));
            buttons.Children.Add(saveButton);
            error.TextWrapping = TextWrapping.Wrap;
            var footer = Ui.Pair(error, buttons);
            footer.Margin = new Thickness(0, 15, 0, 0);
            return footer;
        }

        private void Apply()
        {
            draft.Name = name.Text.Trim();
            draft.Speed = (int)speed.Value;
            draft.Roam = roam.IsChecked == true;
            draft.Shortcuts = selected.ToArray();
            string invalid;
            if (!draft.TryValidate(out invalid))
            {
                if (invalid == "Name")
                {
                    error.Text = Ui.T("请填写宠物名字。", "Enter a name.");
                    name.Focus();
                }
                else if (invalid == "Shortcuts")
                    error.Text = Ui.T("请选择 1 至 6 个快捷入口。", "Choose 1 to 6 shortcuts.");
                else
                    error.Text = Ui.T("当前设置无效，请重试。", "These settings are invalid.");
                return;
            }
            if (save(draft)) Close();
        }
    }
}
