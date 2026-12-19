using System;
using System.Windows;
using System.Windows.Media;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Dog : PetView
    {
        internal double RoutePhase = double.PositiveInfinity, CyclesLeft = double.PositiveInfinity;
        internal double TurnProgress = 1;
        internal bool Transitioning { get; private set; }

        private bool live;
        private double yaw, fromYaw, toYaw, turning, seat, nap, greet, carried, drive;
        private double lastCycle, lastTravel, lastRemaining;
        private bool lastBrisk;

        private static double Ease(double t) { return DogRig.Ease(t); }
        private static double Mix(double a, double b, double t) { return a + (b - a) * t; }
        private static double Move(double value, bool target, double delta)
        {
            return target ? Math.Min(1, value + delta) : Math.Max(0, value - delta);
        }

        private bool OnMove { get { return Walking && !Sleeping && !Lifted && !Hello; } }
        private bool ShouldSit { get { return Hello || Lifted || (!OnMove && Rest > 1.89); } }
        private double Direction()
        {
            if (Sleeping || Motion == PetMotion.Stretch) return 0;
            if (ShouldSit || (!OnMove && Rest >= 1.53)) return Math.PI / 2;
            if (View == Heading.Front) return Math.PI / 2;
            if (View == Heading.Back) return -Math.PI / 2;
            double a = View == Heading.Toward ? Math.PI / 4 : View == Heading.Away ? -Math.PI / 4 : 0;
            return Right ? a : Math.PI - a;
        }

        // Keep transitions on the same clock as the pet window. Static gallery
        // frames can also be rendered directly without any animation history.
        internal void Animate(double dt)
        {
            double target = Direction();
            if (!live)
            {
                live = true;
                yaw = toYaw = target;
                turning = 1;
                seat = ShouldSit ? 1 : 0;
                nap = Sleeping ? 1 : 0;
                drive = OnMove ? 1 : 0;
            }
            if (target != toYaw)
            {
                fromYaw = yaw;
                toYaw = target;
                turning = 0;
            }
            turning = Math.Min(1, turning + dt / .36);
            double diff = toYaw - fromYaw;
            yaw = turning == 1 ? toYaw : fromYaw + Math.Atan2(Math.Sin(diff), Math.Cos(diff)) * Ease(turning);
            seat = Move(seat, ShouldSit && !Sleeping && Motion != PetMotion.Stretch, dt / .32);
            nap = Move(nap, Sleeping, dt / .46);
            greet = Move(greet, Hello && !Lifted, dt / .24);
            carried = Move(carried, Lifted, dt / .22);
            drive = Move(drive, OnMove, dt / .26);
            if (OnMove)
            {
                lastCycle = Cycles;
                lastTravel = RoutePhase;
                lastRemaining = CyclesLeft;
                lastBrisk = Brisk;
            }
            Transitioning = turning < 1 || Moving(seat) || Moving(nap) ||
                Moving(greet) || Moving(carried) || Moving(drive) || (!Walking && Rest > 1.46 && Rest < 2.24);
        }

        private static bool Moving(double k) { return k > 0 && k < 1; }

        protected override void OnRender(DrawingContext dc)
        {
            if (Hello) dc.DrawRectangle(Pose.HoverArea, null, new Rect(RenderSize));
            dc.PushTransform(new ScaleTransform(ActualWidth / 320, ActualHeight / 320));
            new Pose(this, dc).Draw();
            dc.Pop();
        }

        private sealed partial class Pose
        {
            internal static Brush HoverArea { get { return Solid("#ffffff01"); } }
            private readonly DrawingContext dc;
            private readonly int Coat, accessory;
            private readonly bool mirror, brisk;
            private readonly double Time, cycle, travelled, remaining, phase, move, sitting, sleep, stretch, turnAmount;
            private readonly double c, s, pitch, vertical, center, floor, rear;
            private readonly double bob, hips, shoulders, sway, headTilt, earSwing, wag, Wave;
            private readonly double gazeX, gazeY, blink, yawn, groom, flick, knead, hello, carry, jump, crouch;
            private readonly Point rump, chest, head;
            private readonly double headSize;

            internal Pose(Dog dog, DrawingContext drawing)
            {
                dc = drawing;
                Coat = dog.Coat;
                accessory = dog.Accessory;
                Time = dog.Time;
                cycle = dog.live ? dog.lastCycle : dog.Cycles;
                travelled = dog.live ? dog.lastTravel : dog.RoutePhase;
                remaining = dog.live ? dog.lastRemaining : dog.CyclesLeft;
                phase = (cycle - Math.Floor(cycle)) * Math.PI * 2;
                brisk = dog.live ? dog.lastBrisk : dog.Brisk;
                turnAmount = dog.live && dog.OnMove ? dog.TurnProgress : 1;
                move = dog.live ? Ease(dog.drive) * Ease(dog.TurnProgress) : dog.OnMove ? 1 : 0;
                sitting = dog.live ? Ease(dog.seat) : dog.ShouldSit && !dog.Sleeping && dog.Motion != PetMotion.Stretch ? 1 : 0;
                sleep = dog.live ? Ease(dog.nap) : dog.Sleeping ? 1 : 0;
                hello = dog.live ? Ease(dog.greet) : dog.Hello ? 1 : 0;
                carry = dog.live ? Ease(dog.carried) : dog.Lifted ? 1 : 0;
                double t = dog.MotionProgress;
                double pulse = Math.Pow(Math.Sin(t * Math.PI), 2);
                var action = dog.Motion;
                stretch = action == PetMotion.Stretch ? Ease(t / .34) * Ease((1 - t) / .31) : 0;
                jump = action == PetMotion.Pounce ? Moods.PounceAir(t) : 0;
                crouch = action == PetMotion.Pounce ? Moods.PounceCrouch(t) + Moods.PounceLand(t) : 0;
                yawn = action == PetMotion.Yawn ? Ease((t - .12) / .22) * Ease((.9 - t) / .23) : 0;
                groom = action == PetMotion.Groom ? pulse : 0;
                flick = action == PetMotion.EarFlick ? pulse * Math.Sin(t * 3 * Math.PI) : 0;
                knead = action == PetMotion.Knead ? Math.Sin(t * Math.PI * 6) * pulse : 0;
                double look = action == PetMotion.LookAround ? Math.Sin(2 * t * Math.PI) * Math.Sin(t * Math.PI) : 0;
                gazeX = Mix(dog.GazeX, look, action == PetMotion.LookAround ? Ease(4 * pulse) : 0) * (1 - move);
                gazeY = dog.GazeY * (1 - move);
                double eyeTime = Time % 4.65;
                blink = Math.Max(Math.Max(sleep, yawn), Math.Max(groom, Ease(1 - Math.Abs(eyeTime - 4.12) / .106)));
                double angle = dog.live ? dog.yaw : dog.Direction();
                mirror = Math.Cos(angle) < -1e-6;
                c = Math.Abs(Math.Cos(angle));
                s = Math.Sin(angle);
                rear = Ease((-s - .03) / .68);
                double end = Ease((Math.Abs(s) - .70710678) / .29289322);
                pitch = Mix(.095, .56, Ease(Math.Abs(s) / .70710678)) - .07 * end;
                pitch *= (1 - .75 * sitting);
                vertical = 1 - .13 * Math.Abs(s) - .05 * rear + .125 * sitting;
                center = 160 - 12 * c;
                floor = 248 - 21 * Math.Max(0, s) - 7 * Math.Max(0, -s) + 32 * sitting;
                double step = 2 * phase;
                Wave = Mix(Math.Sin(Time * 2.65), Math.Sin(phase), move);
                sway = move * (brisk ? 1.35 : 3.2) * Math.Sin(phase - .3);
                double breathing = Mix(Math.Sin(Time * 2.8), Math.Sin(Time * 2), sleep);
                bob = Mix(breathing * 1.5, (brisk ? 3.2 : 1.7) * Math.Cos(step - .22), move);
                double settle = 12 * crouch - 35 * jump - 10 * carry;
                hips = Mix(116 - settle + bob + 1.6 * Math.Sin(step) * move, 38 - settle + bob * .3, sitting);
                hips = Mix(hips, 40 + bob * .6, sleep) + 4 * stretch;
                shoulders = Mix(109 - settle + bob - 1.8 * Math.Sin(step) * move, 108 - settle + bob, sitting);
                shoulders = Mix(shoulders, 34 + bob, sleep) - 68 * stretch;
                double nod = (brisk ? 4.4 : 2.4) * Math.Cos(step - .84) * move;
                earSwing = (brisk ? .18 : .11) * Math.Sin(step - 1.34) * move + .22 * jump - .12 * crouch;
                headTilt = .034 * Math.Sin(step - .64) * move + .016 * Wave * (1 - move)
                    + sitting * (.14 * look + .065 * gazeX - .18 * groom) + .13 * sleep + .19 * stretch;
                wag = Mix(.68 * Math.Sin(Time * 4.1) + .18 * Math.Sin(Time * 7.4),
                    Math.Sin(phase - .68) * (brisk ? 1.1 : .82), move);
                rump = Project(-59 + 15 * sitting, -sway, hips);
                chest = Project(56 - 29 * sitting, sway, shoulders);
                double headU = 92 - 58 * sitting + 1.9 * Math.Cos(step) * move - 21 * sleep - 2 * stretch;
                double height = shoulders + 59 + nod - 7 * move + 4 * sitting + 8 * yawn - 10 * groom
                    - 42 * sleep - 31 * stretch - 5 * gazeY - 7 * rear;
                headSize = .91 + .21 * Math.Abs(s) + .22 * sitting - .04 * sleep;
                var skull = Project(headU, sway * .62 + 5 * gazeX * sitting, height);
                // Give a jumping puppy and its head ornament enough clearance.
                double top = (accessory == 2 ? 63 : 52) * headSize + 6;
                head = new Point(Math.Min(skull.X, 312 - (63 + 6 * c) * headSize), Math.Max(top, skull.Y));
            }

            private Point Project(double u, double v, double z)
            {
                return new Point(center + u * c + v * s, floor + pitch * (s * u - c * v) - vertical * z);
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
