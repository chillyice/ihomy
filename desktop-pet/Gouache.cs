using System;
using System.Collections.Generic;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Cat
    {
        // Only constant paths and palette entries are shared. Articulated limbs
        // and their moving gradients live for one frame.
        private sealed partial class Pose
        {
            private static readonly Dictionary<string, Geometry> Shapes = new Dictionary<string, Geometry>();
            private static readonly Dictionary<string, SolidColorBrush> Colors = new Dictionary<string, SolidColorBrush>();
            private static readonly Dictionary<Tuple<Brush, double>, Pen> Pens = new Dictionary<Tuple<Brush, double>, Pen>();
            private static readonly Brush Paper = CreatePaper();

            private static Brush CreatePaper()
            {
                const int size = 192;
                byte[] pixels = new byte[size * size * 4];
                var rng = new Random(71);
                for (int i = 0; i < 6200; i++)
                {
                    int offset = rng.Next(size * size) * 4;
                    bool fleck = rng.NextDouble() > .48;
                    pixels[offset] = (byte)(fleck ? 28 : 196);
                    pixels[offset + 1] = (byte)(fleck ? 63 : 242);
                    pixels[offset + 2] = (byte)(fleck ? 124 : 255);
                    pixels[offset + 3] = (byte)(fleck ? 19 : 38);
                }
                var source = BitmapSource.Create(size, size, 96, 96, PixelFormats.Bgra32, null, pixels, size * 4);
                source.Freeze();
                var brush = new ImageBrush(source) {
                    TileMode = TileMode.Tile, Viewport = new Rect(0, 0, size, size),
                    ViewportUnits = BrushMappingMode.Absolute
                };
                brush.Freeze();
                return brush;
            }

            // The illustration uses CSS RGBA order. WPF expects ARGB.
            private static Brush Solid(string hex)
            {
                SolidColorBrush brush;
                if (!Colors.TryGetValue(hex, out brush))
                {
                    string argb = hex.Length == 9 ? "#" + hex.Substring(7) + hex.Substring(1, 6) : hex;
                    brush = new SolidColorBrush((Color)ColorConverter.ConvertFromString(argb));
                    brush.Freeze();
                    Colors.Add(hex, brush);
                }
                return brush;
            }

            // Preserve the artist's individual stripe, highlight and shadow
            // values when shifting the ginger washes to another coat.
            private static readonly Color[,] Palettes = {
                { Color.FromRgb(61, 77, 89), Color.FromRgb(146, 161, 168), Color.FromRgb(236, 237, 220) },
                { Color.FromRgb(161, 116, 75), Color.FromRgb(246, 220, 180), Color.FromRgb(255, 249, 222) },
                { Color.FromRgb(41, 32, 33), Color.FromRgb(88, 72, 66), Color.FromRgb(197, 161, 133) }
            };
            private static readonly Dictionary<Tuple<int, string>, Brush> Tints = new Dictionary<Tuple<int, string>, Brush>();

            private Brush Fur(string hex)
            {
                if (Coat == 0) return Solid(hex);
                var key = Tuple.Create(Coat, hex);
                Brush brush;
                if (!Tints.TryGetValue(key, out brush))
                {
                    var color = ((SolidColorBrush)Solid(hex)).Color;
                    double v = Math.Max(0, Math.Min(2, (color.G - 79) / 86.0));
                    int step = v >= 1 ? 1 : 0;
                    var a = Palettes[Coat - 1, step];
                    var b = Palettes[Coat - 1, step + 1];
                    double w = v - step;
                    brush = new SolidColorBrush(Color.FromArgb(color.A,
                        (byte)(a.R + (b.R - a.R) * w), (byte)(a.G + (b.G - a.G) * w),
                        (byte)(a.B + (b.B - a.B) * w)));
                    brush.Freeze();
                    Tints.Add(key, brush);
                }
                return brush;
            }

            private static Brush Gradient(double x, double y, double xx, double yy, params Brush[] stops)
            {
                var gradient = new LinearGradientBrush {
                    MappingMode = BrushMappingMode.Absolute, StartPoint = new Point(x, y), EndPoint = new Point(xx, yy)
                };
                for (int i = 0; i < stops.Length; ++i)
                    gradient.GradientStops.Add(new GradientStop(((SolidColorBrush)stops[i]).Color, i / (stops.Length - 1.0)));
                gradient.Freeze();
                return gradient;
            }

            private static Geometry Shape(string path)
            {
                Geometry shape;
                if (!Shapes.TryGetValue(path, out shape))
                {
                    shape = Geometry.Parse("F1 " + path);
                    shape.Freeze();
                    Shapes.Add(path, shape);
                }
                return shape;
            }

            private void Layer(double x, double y, double radians = 0, double sx = 1, double sy = 1)
            {
                double c = Math.Cos(radians), s = Math.Sin(radians);
                dc.PushTransform(new MatrixTransform(c * sx, s * sx, -s * sy, c * sy, x, y));
            }

            private void ScaleAbout(double x, double y, double sx, double sy)
            {
                dc.PushTransform(new MatrixTransform(sx, 0, 0, sy, x * (1 - sx), y * (1 - sy)));
            }

            private void RotateAbout(double x, double y, double radians)
            {
                double c = Math.Cos(radians), s = Math.Sin(radians);
                dc.PushTransform(new MatrixTransform(c, s, -s, c, x - c * x + s * y, y - s * x - c * y));
            }

            private void Pop() { dc.Pop(); }
            private void Clip(string path) { dc.PushClip(Shape(path)); }
            private void Fill(string path, Brush color) { dc.DrawGeometry(color, null, Shape(path)); }
            private void Grain(string path) { Fill(path, Paper); }

            private void Stroke(string path, Brush color, double width = 1)
            {
                Pen pen;
                var key = Tuple.Create(color, width);
                if (!Pens.TryGetValue(key, out pen))
                {
                    pen = new Pen(color, width) { LineJoin = PenLineJoin.Round, StartLineCap = PenLineCap.Round,
                        EndLineCap = PenLineCap.Round };
                    pen.Freeze();
                    if (color is SolidColorBrush) Pens.Add(key, pen);
                }
                dc.DrawGeometry(null, pen, Shape(path));
            }

            private void Oval(double x, double y, double rx, double ry, Brush color, double angle = 0)
            {
                if (angle != 0) Layer(x, y, angle);
                dc.DrawEllipse(color, null, angle == 0 ? new Point(x, y) : new Point(), rx, ry);
                if (angle != 0) Pop();
            }
        }
    }
}
