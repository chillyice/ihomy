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
        internal bool Right = true, Walking, Lifted, Hello, Sleeping;
        internal Heading View = Heading.Side;
        internal PetMotion Motion;
        internal double MotionProgress, GazeX, GazeY, WalkTime = 1;
        internal bool Brisk;

        protected override void OnRender(DrawingContext dc)
        {
            // The raised paw pose is narrower than a walking cat. Keep the pointer
            // captured by the same window until it leaves the original bounds.
            if (Hello) dc.DrawRectangle(Pose.HoverArea, null, new Rect(RenderSize));
            dc.PushTransform(new ScaleTransform(ActualWidth / 320, ActualHeight / 320));
            new Pose(this, dc).Draw();
            dc.Pop();
        }

        private static double Clamp01(double value)
        {
            return value < 0 ? 0 : value > 1 ? 1 : value;
        }

        private static double Smooth(double t)
        {
            return t * t * (3 - 2 * t);
        }

        private sealed partial class Pose
        {
            internal static Brush HoverArea { get { return Solid("#ffffff01"); } }
            private readonly DrawingContext dc;
            private readonly bool Side, Back, End, Diagonal, Walking, mirrored, sitting;
            private readonly bool Hello, Lifted, Sleeping, Blink, ClosedEyes, Stretching, Pouncing, Brisk;
            private readonly int Coat, accessory;
            private readonly double Time, Rest, Bob, Wave, TailWave, phase;
            private readonly double ActionT, MouthOpen, GazeX, GazeY, EyeGazeX, EyeGazeY, WalkEase, StopSettle, PreSit, SitSettle;
            private readonly PetMotion Action;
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
                Action = cat.Motion;
                ActionT = Clamp01(cat.MotionProgress);
                Stretching = Action == PetMotion.Stretch && !Hello && !Lifted && !cat.Walking;
                Pouncing = Action == PetMotion.Pounce && !Hello && !Lifted && !cat.Walking;
                Walking = cat.Walking && !Hello && !Lifted && !cat.Sleeping;
                Sleeping = cat.Sleeping && !Hello && !Lifted && !Walking && !Stretching;
                sitting = Hello || Lifted || Stretching || Sleeping || (!Walking && Rest >= 2);
                Brisk = cat.Brisk;

                double blink = Time % 4.9;
                Blink = !Pouncing && !Stretching && !Sleeping
                    && ((blink > 3.95 && blink < 4.12) || (blink > 4.34 && blink < 4.46));
                MouthOpen = Action == PetMotion.Yawn
                    ? Smooth(Clamp01((ActionT - .12) / .22)) * (1 - Smooth(Clamp01((ActionT - .68) / .22))) : 0;
                ClosedEyes = Stretching || Action == PetMotion.Groom
                    || (Action == PetMotion.Yawn && MouthOpen > .12)
                    || (Action == PetMotion.EarFlick && ActionT > .22 && ActionT < .78);
                GazeX = Math.Max(-1, Math.Min(1, cat.GazeX));
                GazeY = Math.Max(-1, Math.Min(1, cat.GazeY));
                EyeGazeX = GazeX;
                EyeGazeY = GazeY;
                if (Action == PetMotion.LookAround)
                {
                    double env = Math.Sin(Math.PI * ActionT);
                    EyeGazeX = Math.Sin(ActionT * Math.PI * 2) * env * .9;
                    EyeGazeY = -.15 * env;
                }

                Heading view = Stretching ? Heading.Side : sitting ? Heading.Front : cat.View;
                // Just before sitting the cat turns toward the viewer.
                if (!Walking && !sitting && !Hello && !Lifted && Rest >= 1.75) view = Heading.Toward;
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
                TailWave = Walking
                    ? (Math.Sin(phase - .82) * .9 + .13 * Math.Sin(2 * phase - .35)) * (Brisk ? 1.25 : 1)
                    : Wave;
                WalkEase = Walking ? Smooth(Clamp01(cat.WalkTime / .28)) : 1;
                StopSettle = !Walking && !sitting ? 1 - Smooth(Clamp01(Rest / .32)) : 0;
                PreSit = !Walking && !sitting ? Smooth(Clamp01((Rest - 1.6) / .4)) : 0;
                SitSettle = sitting && !Hello && !Lifted && !Stretching
                    ? 1 - Smooth(Clamp01((Rest - 2) / .34)) : 0;
                Bob = Walking
                    ? (-2.95 * stride.Lift + 1.55 * stride.Impact) * (Brisk ? 1.12 : 1) * WalkEase
                    : 1.25 * Math.Sin(Time * 2.45);
                Mantle = Gradient(150, Side ? 92 : 62, 145, Side ? 241 : 205,
                    Fur("#ef9848"), Fur("#f4ac5a"), Fur("#f7b76b"), Fur("#ed9549"));
            }

            internal void Draw()
            {
                if (Sleeping)
                {
                    Lie();
                    return;
                }
                if (Stretching)
                {
                    Stretch();
                    return;
                }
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
                y += Bob * .73 + (Walking ? .8 * Math.Sin(2 * phase - .9) + 1.0 * stride.Impact * WalkEase : 0);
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
