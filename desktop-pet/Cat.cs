using System;
using System.Windows;
using System.Windows.Media;

namespace Ihomy.DesktopPet
{
    // One vector illustration shared by the transparent window and the editor.
    internal sealed partial class Cat : FrameworkElement
    {
        internal int Coat, Accessory;
        internal double Time, Cycles, Rest;
        internal bool Right = true, Walking, Lifted, Hello;
        internal Heading View = Heading.Side;

        protected override void OnRender(DrawingContext dc)
        {
            // The raised paw pose is narrower than a walking cat. Keep the pointer
            // captured by the same window until it leaves the original bounds.
            if (Hello) dc.DrawRectangle(Pose.HoverArea, null, new Rect(RenderSize));
            dc.PushTransform(new ScaleTransform(ActualWidth / 320, ActualHeight / 320));
            new Pose(this, dc).Draw();
            dc.Pop();
        }

        private sealed partial class Pose
        {
            internal static Brush HoverArea { get { return Solid("#ffffff01"); } }
            private readonly DrawingContext dc;
            private readonly bool Side, Back, End, Diagonal, Walking, mirrored, sitting;
            private readonly bool Hello, Lifted, Sleeping, Blink;
            private readonly int Coat, accessory;
            private readonly double Time, Rest, Bob, Wave, phase;
            private readonly Brush Mantle;
            private readonly Point origin;
            private readonly double c, s, pitch, zScale;
            private readonly Stride stride;

            internal Pose(Cat cat, DrawingContext drawing)
            {
                dc = drawing;
                Coat = cat.Coat;
                accessory = cat.Accessory;
                Time = cat.Time;
                Rest = cat.Rest;
                Lifted = cat.Lifted;
                Hello = cat.Hello && !Lifted;
                Walking = cat.Walking && !Hello && !Lifted;
                sitting = Hello || Lifted || (!Walking && Rest >= 2);
                Sleeping = sitting && !Hello && !Lifted && Rest > 6.45;
                double blink = Time % 4.9;
                Blink = (blink > 3.95 && blink < 4.12) || (blink > 4.34 && blink < 4.46);

                Heading view = sitting ? Heading.Front : cat.View;
                Side = view == Heading.Side;
                Back = view == Heading.Back || view == Heading.Away;
                End = view == Heading.Front || view == Heading.Back;
                Diagonal = !Side && !End;
                mirrored = !End && !cat.Right;
                c = Side ? 1 : End ? 0 : Math.Sqrt(.5);
                s = (Back ? -1 : 1) * Math.Sqrt(1 - c * c);
                pitch = Side ? .095 : End ? .49 : .56;
                zScale = Side ? 1 : Back ? .83 : .87;
                origin = Side ? new Point(151, 248) : End ? new Point(160, Back ? 242 : 222)
                    : new Point(159, Back ? 235 : 218);

                stride = new Stride(Walking ? cat.Cycles : -1);
                phase = (cat.Cycles % 1) * 2 * Math.PI;
                Wave = Walking ? Math.Sin(phase) : .65 * Math.Sin(Time * 2.4);
                Bob = Walking ? -2.95 * stride.Lift : 1.25 * Math.Sin(Time * 2.45);
                Mantle = Gradient(150, Side ? 92 : 62, 145, Side ? 241 : 205,
                    Fur("#ef9848"), Fur("#f4ac5a"), Fur("#f7b76b"), Fur("#ed9549"));
            }

            internal void Draw()
            {
                if (sitting)
                {
                    Sit();
                    return;
                }
                if (mirrored) Layer(320, 0, 0, -1, 1);
                DrawOnPaws();
                if (mirrored) Pop();
            }

            private void Head()
            {
                double x = Side ? 255 : End ? 160 : Back ? 233 : 225;
                double y = Side ? 87 : End ? (Back ? 66 : 135) : (Back ? 65 : 117);
                x += (Walking ? 1.5 * Math.Cos(2 * phase) * c : 0) + 2 * Wave * s;
                y += Bob * .73 + (Walking ? .8 * Math.Sin(2 * phase - .9) : 0);
                if (!Back) Bell(x + (Side ? -4 : Diagonal ? -9 : 0), y + (Side ? 39 : 38), .85);
                Layer(x, y, Walking ? .023 * Math.Sin(2 * phase + .5) : .02 * Wave);
                DrawFace();
                Pop();
            }

            private void Bell(double x, double y, double scale)
            {
                if (accessory != 0) return;
                Layer(x, y, Wave * .12, scale, scale);
                Stroke("M0 -13 V-6", Solid("#766344"), 2);
                Oval(0, 0, 8, 8, Solid("#945720"));
                Oval(0, 0, 6.8, 6.8, Gradient(0, -6, 0, 7, Solid("#ffe1a0"), Solid("#d99430")));
                Stroke("M-6 -1 Q0 -3 6 -1 M0 1 V6", Solid("#895024"), 1.2);
                Oval(0, 1, 1.5, 1.5, Solid("#483022"));
                Oval(-2.7, -3.9, 1.8, 1.2, Solid("#fffae0"));
                Pop();
            }

            private void Ornament(double bx, double by, double sx, double sy, double scale)
            {
                if (accessory == 1)
                {
                    Layer(bx, by, 0, scale, scale);
                    const string bow = "M2 -4 Q-20 -24 -22 -4 Q-26 13 0 4 Q22 22 23 2 Q26 -14 2 -4 Z";
                    Fill(bow, Gradient(0, -10, 0, 12, Solid("#f39a7a"), Solid("#b34435")));
                    Stroke(bow, Solid("#863833"), 1.5);
                    Stroke("M-15 -5 L-3 0 L-14 3 M15 0 L4 1 L15 5", Solid("#823f33"), 1.5);
                    Oval(0, 0, 6, 6, Solid("#b44b40"));
                    Pop();
                }
                else if (accessory == 2)
                {
                    Layer(sx, sy, Math.Sin(Time * 3) * .12, scale, scale);
                    const string sprout = "M0 0 L0 -10 M0 -10 Q-2 -30 -22 -27 Q-24 -10 0 -10 M0 -10 Q1 -30 22 -29 Q22 -10 0 -10";
                    Fill(sprout, Solid("#8ea150"));
                    Stroke(sprout, Solid("#525735"), 1.6);
                    Stroke("M-15 -22 L0 -10 L14 -23", Solid("#ddd99f"), 1.6);
                    Pop();
                }
            }
        }
    }
}
