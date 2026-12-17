using System;
using System.Collections.Generic;
using System.Windows;
using System.Windows.Media;

namespace Ihomy.DesktopPet
{
    // One 160-unit drawing for the desktop and the editor. Geometry never changes per frame.
    internal sealed partial class Cat : FrameworkElement
    {
        private static readonly Dictionary<string, Geometry> Shapes = new Dictionary<string, Geometry>();
        private static readonly Dictionary<string, Brush> Colors = new Dictionary<string, Brush>();
        private static readonly Dictionary<Tuple<Brush, double>, Pen> Pens = new Dictionary<Tuple<Brush, double>, Pen>();

        private sealed class Fur
        {
            public readonly Brush Body, Stripe, Edge, Light;
            public Fur(string top, string bottom, string stripe, string edge, string light)
            {
                Body = Gouache.Wash(top, bottom);
                Stripe = Gouache.Wash(stripe, edge);
                Edge = Paint(edge);
                Light = Paint(light);
            }
        }

        private static readonly Fur[] Coats = {
            new Fur("#F6D6A0", "#CA894D", "#C38849", "#8B5836", "#FDE9BB"),
            new Fur("#C2C8C1", "#7D8989", "#788686", "#4B5452", "#EBEADD"),
            new Fur("#FFF6E0", "#D8B990", "#CFB186", "#967555", "#FFFBED"),
            new Fur("#79685D", "#3B322D", "#43352B", "#302621", "#B59F88")
        };
        private static readonly Brush Cream = Gouache.Wash("#FFF9E6", "#EED6AF");
        private static readonly Brush Ink = Paint("#483022");
        private static readonly Brush Pink = Gouache.Wash("#F6C8A7", "#C78065");
        private static readonly Brush White = Paint("#FFFAE0");
        private static readonly Brush Scarf = Gouache.Wash("#A1AB76", "#556048");
        private static readonly Brush Ribbon = Gouache.Wash("#CE8161", "#954F3A");
        private static readonly Brush Leaf = Gouache.Wash("#B0B574", "#606A3B");
        private static readonly Brush Gold = Gouache.Wash("#FFE2A0", "#B77D39");
        private static readonly Brush Nose = Paint("#834938");

        internal int Coat, Accessory;
        internal double Time, Distance, Rest;
        internal bool Right = true, Walking, Lifted, Hello;
        internal Heading View;

        private static Brush Paint(string hex)
        {
            Brush brush;
            if (!Colors.TryGetValue(hex, out brush))
            {
                brush = new SolidColorBrush((Color)ColorConverter.ConvertFromString(hex));
                brush.Freeze();
                Colors.Add(hex, brush);
            }
            return brush;
        }

        private static Geometry Shape(string path)
        {
            Geometry shape;
            if (!Shapes.TryGetValue(path, out shape))
            {
                shape = Geometry.Parse(path);
                shape.Freeze();
                Shapes.Add(path, shape);
            }
            return shape;
        }

        private static Pen Line(Brush brush, double width)
        {
            if (brush == null) return null;
            Pen pen;
            var key = Tuple.Create(brush, width);
            if (!Pens.TryGetValue(key, out pen))
            {
                pen = new Pen(brush, width) { LineJoin = PenLineJoin.Round,
                      StartLineCap = PenLineCap.Round, EndLineCap = PenLineCap.Round };
                pen.Freeze();
                Pens.Add(key, pen);
            }
            return pen;
        }

        private static void Draw(DrawingContext dc, string path, Brush fill, Brush stroke = null, double thickness = 3)
        {
            dc.DrawGeometry(fill, Line(stroke, thickness), Shape(path));
        }

        private static void Oval(DrawingContext dc, double x, double y, double rx, double ry,
                                 Brush fill, Brush stroke = null, double thickness = 3)
        {
            dc.DrawEllipse(fill, Line(stroke, thickness), new Point(x, y), rx, ry);
        }

        protected override void OnRender(DrawingContext dc)
        {
            dc.PushTransform(new ScaleTransform(ActualWidth / 160, ActualHeight / 160));
            if (!Right) dc.PushTransform(new ScaleTransform(-1, 1, 80, 80));
            var fur = Coats[Coat];
            if (Walking && !Lifted && !Hello)
                Walk(dc, fur);
            else
                Sit(dc, fur);
            if (!Right) dc.Pop();
            dc.Pop();
        }

        private void Sit(DrawingContext dc, Fur fur)
        {
            double t = Time;
            double breath = Math.Sin(t * 2.45);
            double nap = Hello || Lifted ? 0 : Math.Min(1, Math.Max(0, Rest - 6));
            double bob = Lifted ? -4 : 0;
            if (!Lifted)
            {
                Oval(dc, 81, 144, 52, 7, Paint("#23251E2A"));
                Oval(dc, 83, 143, 40, 4.8, Paint("#34251E2A"));
            }

            // A slow tail flick continues even while the cat is dozing.
            dc.PushTransform(new TranslateTransform(0, bob));
            dc.PushTransform(new RotateTransform(11 * Math.Sin(t * 2.7) - nap * 17, 58, 126));
            Draw(dc, "M63 113 C45 124 30 117 28 99 C26 83 7 85 8 103 C10 131 33 146 66 137 Z", fur.Body, fur.Edge, 1.6);
            Draw(dc, "M13 116 Q20 109 29 110 L32 116 Q22 115 16 122 Z M24 130 Q28 122 37 121 L43 124 Q34 126 32 134 Z", fur.Stripe);
            Draw(dc, "M10 105 C6 86 24 83 26.5 100 L27 104 Q21 100 19 105 Q14 102 10 105 Z", Cream);
            dc.Pop();
            dc.Pop();

            double stretch = Lifted ? 5 : 0;
            Paw(dc, fur, 57, 136 + stretch, false);
            Paw(dc, fur, 112, 136 + stretch, false);
            dc.PushTransform(new TranslateTransform(0, bob));
            Draw(dc, "M45 124 C43 102 59 82 86 83 C113 83 127 104 122 126 Q118 141 85 141 Q48 141 45 124 Z", fur.Body, fur.Edge, 1.6);
            Draw(dc, "M47 115 Q62 118 63 123 Q56 125 47 121 Z M48 125 Q63 127 62 130 L52 132 Z", fur.Stripe);
            Oval(dc, 89, 123, 23, 16, Cream);
            dc.Pop();

            Paw(dc, fur, 77 - nap * 5, 138 + stretch, true);
            if (Hello && !Lifted)
            {
                dc.PushTransform(new RotateTransform(12 * Math.Sin(t * 7), 120, 122));
                Draw(dc, "M103 125 Q128 97 136 120 Q136 132 115 135", Cream, fur.Edge, 1.6);
                Oval(dc, 124, 124, 5, 4, Pink);
                for (int i = 0; i < 3; i++) Oval(dc, 120 + 5 * i, 117 + (i == 1 ? -2 : 0), 1.8, 2, Pink);
                dc.Pop();
            }
            else Paw(dc, fur, 101 + nap * 6, 138 + stretch, true);

            if (Accessory == 0)
            {
                dc.PushTransform(new TranslateTransform(0, bob));
                Draw(dc, "M52 96 L123 94 Q117 114 92 126 Q67 121 52 96 Z", Scarf, Paint("#565336"), 1.4);
                Draw(dc, "M70 111 L74 113 M77 115 L81 117 M84 118 L88 119 M94 119 L98 117 M101 116 L105 113 M108 111 L112 109", null, Cream, 1.2);
                Bell(dc, 91, 123);
                dc.Pop();
            }

            double tilt = Lifted ? 6 * Math.Sin(t * 6) : Hello ? -6 : nap * -7;
            dc.PushTransform(new TranslateTransform(0, bob + breath * 1.7 + nap * 11 - (Hello ? 3 : 0)));
            dc.PushTransform(new RotateTransform(tilt, 88, 85));
            Head(dc, fur, nap);
            dc.Pop();
            dc.Pop();
            if (nap > .8) Dream(dc);
        }

        private static void Paw(DrawingContext dc, Fur fur, double x, double y, bool front)
        {
            dc.PushTransform(new TranslateTransform(x, y));
            Draw(dc, "M-10 -2 C-9 -12 7 -12 10 -2 Q14 8 1 8 Q-12 9 -10 -2 Z",
                 front ? Cream : fur.Body, fur.Edge, 1.5);
            Draw(dc, "M-3 6 L-3 3 M3 6 L3 3", null, fur.Edge, 1.1);
            dc.Pop();
        }

        private static void Bell(DrawingContext dc, double x, double y)
        {
            dc.PushTransform(new TranslateTransform(x, y));
            Oval(dc, 0, 0, 6.7, 6.7, Gold, Paint("#805730"), 1.4);
            Draw(dc, "M-5 -2 Q0 -3 5 -2 M0 1 V6", null, Paint("#895024"), 1.2);
            Oval(dc, 0, 1, 1.5, 1.5, Ink);
            Oval(dc, -2.7, -3.2, 1.8, 1.2, White);
            dc.Pop();
        }

        private void Head(DrawingContext dc, Fur fur, double nap)
        {
            Draw(dc, "M37 59 Q33 41 41 19 Q43 12 50 17 Q63 23 71 33 Q81 29 99 32 L95 28 L108 33 L107 30 L114 35 Q132 15 136 21 Q144 32 139 60 Q144 66 146 77 L143 75 L147 85 L144 84 Q138 108 99 111 L104 114 L92 112 L93 114 Q51 113 35 94 L31 96 L34 89 L29 91 L32 82 L28 84 L32 75 L30 76 Q32 66 37 59 Z", fur.Body, fur.Edge, 1.5);
            Draw(dc, "M41 51 Q40 31 45 21 Q55 24 64 37 Q54 37 41 51 Z M119 39 Q134 21 135 26 Q139 35 136 53 Q128 41 119 39 Z", Pink, fur.Edge, 1);
            Draw(dc, "M41 53 L44 39 L45 44 L48 35 L49 41 L56 35 L54 41 L63 37 L58 42 Q46 46 41 53 M134 51 L131 38 L130 43 L125 38 L128 45 Z", Cream);
            Draw(dc, "M39 54 Q38 36 44 20 M44 52 Q54 41 65 39 M73 36 L81 34 M32 75 L39 59 M48 59 L52 54 M54 55 L58 50", null, fur.Light, 1.7);
            Draw(dc, "M65 36 L76 33 L79 51 L75 47 L75 53 Q68 44 65 36 M82 32 L95 32 Q95 45 89 55 L88 49 L86 52 Z M101 34 L111 36 L105 48 L104 43 L99 51 Z", fur.Stripe);
            Draw(dc, "M35 64 L47 71 L43 71 L49 76 L32 71 Z M32 78 L48 82 L44 83 L48 86 L31 84 Z M142 65 L129 74 L134 73 L129 77 L144 72 Z M145 79 L129 83 L133 84 L129 87 L145 84 Z", fur.Stripe);
            Draw(dc, "M37 91 L46 93 L43 89 Q67 93 79 79 L77 80 L86 68 L84 69 L89 57 L93 71 L94 68 Q100 88 122 90 L136 89 L132 92 L140 90 Q130 108 98 110 L101 112 L89 110 L91 113 Q55 111 37 91", Cream);
            Draw(dc, "M51 62 L58 59 M56 63 L61 60 M116 59 L122 61 M120 59 L126 63", null, fur.Light, 2.2);
            Oval(dc, 54, 86, 8.5, 4, Paint("#69D57958"));
            Oval(dc, 125, 86, 8.5, 4, Paint("#69D57958"));
            Draw(dc, "M53 88 Q40 82 22 83 M53 91 Q37 90 23 97 M57 94 L38 101 M124 87 Q139 81 153 85 M126 90 Q143 89 153 95 M120 95 L138 101", null, fur.Edge, 1.1);
            Eye(dc, 65, 73, 1, nap);
            Eye(dc, 114, 73, 1, nap);
            Draw(dc, "M85 81 Q89 79 94 81 Q96 83 90 86 Q83 84 85 81 Z", Nose);
            if (Hello || Lifted)
                Draw(dc, "M84 91 Q90 89 96 91 Q94 100 90 100 Q85 99 84 91 Z", Pink, Ink, 1.7);
            Draw(dc, "M90 86 L90 89 Q86 95 81 90 M90 89 Q94 95 99 90", null, Ink, 1.9);
            Draw(dc, "M70 87 h.5 M74 90 h.5 M77 86 h.5 M101 86 h.5 M105 90 h.5 M109 87 h.5", null, Paint("#B68D65"), 1.8);
            Ornament(dc, 120, 47, 88, 34, 1);
        }

        private void Ornament(DrawingContext dc, double bx, double by, double sx, double sy, double scale)
        {
            if (Accessory == 1)
            {
                dc.PushTransform(new TranslateTransform(bx, by));
                dc.PushTransform(new ScaleTransform(scale, scale));
                Draw(dc, "M2 -4 Q-20 -24 -22 -4 Q-26 13 0 4 Q22 22 23 2 Q26 -14 2 -4 Z", Ribbon, Ink, 1.3);
                Draw(dc, "M-15 -5 L-3 0 L-14 3 M15 0 L4 1 L15 5", null, Paint("#823F33"), 1.5);
                Oval(dc, 0, 0, 6, 6, Ribbon, Ink, 1.2);
                dc.Pop();
                dc.Pop();
            }
            else if (Accessory == 2)
            {
                dc.PushTransform(new TranslateTransform(sx, sy));
                dc.PushTransform(new ScaleTransform(scale, scale));
                dc.PushTransform(new RotateTransform(Math.Sin(Time * 3) * 7));
                Draw(dc, "M0 0 L0 -10 M0 -10 Q-2 -30 -22 -27 Q-24 -10 0 -10 M0 -10 Q1 -30 22 -29 Q22 -10 0 -10", Leaf, Paint("#525735"), 1.6);
                Draw(dc, "M-15 -22 L0 -10 L14 -23", null, Paint("#DDD99F"), 1.3);
                dc.Pop();
                dc.Pop();
                dc.Pop();
            }
        }

        private void Eye(DrawingContext dc, double x, double y, double scale, double nap)
        {
            dc.PushTransform(new TranslateTransform(x, y));
            dc.PushTransform(new ScaleTransform(scale, scale));
            double blink = Time % 4.9;
            bool shut = (blink > 3.95 && blink < 4.12) || (blink > 4.34 && blink < 4.46);
            if (Hello || shut || nap > .45)
            {
                Draw(dc, Hello ? "M-7 1 Q0 -9 7 1" : "M-7 0 Q0 7 7 0", null,
                     Coat == 3 ? Cream : Ink, 2.9);
            }
            else
            {
                Oval(dc, 0, 0, 7.5, 8.6, Ink, Coat == 3 ? Cream : null, 1);
                Oval(dc, 0, 2, 6.2, 6, Paint("#AE804B"));
                Oval(dc, .3, -1.6, 5.2, 7, Paint("#33251C"));
                Oval(dc, -2.7, -3.9, 2.4, 2.4, White);
                Oval(dc, 3.2, 3.5, 1.2, 1.2, White);
            }
            dc.Pop();
            dc.Pop();
        }

        private void Dream(DrawingContext dc)
        {
            for (int i = 0; i < 2; i++)
            {
                double phase = (Time * .46 + .5 * i) % 1;
                dc.PushOpacity(Math.Sin(phase * Math.PI));
                dc.PushTransform(new TranslateTransform(131 + phase * 14, 33 - phase * 29));
                dc.PushTransform(new ScaleTransform(.8 + phase * .5, .8 + phase * .5));
                Draw(dc, "M0 0 H8 L0 9 H8", null, Ink, 5);
                Draw(dc, "M0 0 H8 L0 9 H8", null, White, 2.6);
                dc.Pop();
                dc.Pop();
                dc.Pop();
            }
        }
    }
}
