using System;
using System.Windows;

namespace Ihomy.DesktopPet
{
    internal static class MoodsTests
    {
        public static void Run()
        {
            IdleActions();
            BusyCancels();
            SleepAndStretch();
            PounceCycle();
            PouncePhases();
            PounceTarget();
        }

        private static void Check(bool condition, string message)
        {
            if (!condition) throw new InvalidOperationException("Moods: " + message);
        }

        private static bool IsIdle(PetMotion motion)
        {
            return motion == PetMotion.LookAround || motion == PetMotion.EarFlick
                || motion == PetMotion.Yawn || motion == PetMotion.Groom || motion == PetMotion.Knead;
        }

        private static void IdleActions()
        {
            var moods = new Moods(new Random(7));
            const double dt = 1.0 / 60;
            var starts = new int[8];
            var durations = new double[8];
            PetMotion running = PetMotion.None, lastStarted = PetMotion.None;
            int repeats = 0;
            double current = 0;
            for (int i = 0; i < 60 * 240; i++)
            {
                moods.Update(dt, true, false, 3);
                Check(!moods.Sleeping, "No sleep before long rest");
                Check(moods.Progress >= 0 && moods.Progress <= 1, "Progress range");
                if (moods.Motion != PetMotion.None)
                {
                    Check(IsIdle(moods.Motion), "Only idle actions while seated");
                    if (moods.Motion != running)
                    {
                        Check(running == PetMotion.None, "Motion switched before finishing");
                        if (moods.Motion == lastStarted) ++repeats;
                        lastStarted = moods.Motion;
                        ++starts[(int)moods.Motion];
                        running = moods.Motion;
                        current = 0;
                    }
                    durations[(int)moods.Motion] += dt;
                    current += dt;
                }
                else if (running != PetMotion.None)
                {
                    Check(Math.Abs(current - Moods.DurationOf(running)) < .25
                        && current >= Moods.DurationOf(running) - dt,
                        "Motion lasts its duration: " + running + " " + current + " vs " + Moods.DurationOf(running));
                    running = PetMotion.None;
                }
            }
            Check(repeats == 0, "Avoid immediate repeats");
            int present = 0;
            for (int m = 1; m <= 5; ++m)
            {
                if (starts[m] > 0) ++present;
                Check(Math.Abs(durations[m] / starts[m] - Moods.DurationOf((PetMotion)m)) < .25, "Average duration");
            }
            Check(present == 5 && starts[1] >= 2, "All idle actions occur");
        }

        private static void BusyCancels()
        {
            var moods = new Moods(new Random(3));
            for (int i = 0; i < 2000 && moods.Motion == PetMotion.None; ++i) moods.Update(.05, true, false, 3);
            Check(moods.Motion != PetMotion.None, "Idle action starts");
            moods.Update(.05, true, true, 3);
            Check(moods.Motion == PetMotion.None && moods.Progress == 0 && !moods.Sleeping, "Busy cancels motion");

            var sleepy = new Moods(new Random(4));
            for (int i = 0; i < 400 && !sleepy.Sleeping; ++i) sleepy.Update(.05, true, false, 7);
            Check(sleepy.Sleeping, "Sleeps on long rest");
            sleepy.Update(.05, true, false, 3);
            Check(!sleepy.Sleeping && sleepy.Motion == PetMotion.None, "Short rest wakes");
            sleepy.Cancel();
            Check(!sleepy.Sleeping && sleepy.Motion == PetMotion.None && sleepy.Progress == 0, "Cancel resets");
        }

        private static void SleepAndStretch()
        {
            var moods = new Moods(new Random(5));
            double t = 0;
            while (!moods.Sleeping && t < 10)
            {
                moods.Update(.05, true, false, 6.5);
                t += .05;
            }
            Check(moods.Sleeping && moods.Motion == PetMotion.None, "Long rest starts a nap");
            Check(!moods.TryPounce(), "No pounce while sleeping");

            double sleep = 0;
            while (moods.Sleeping && sleep < 6)
            {
                moods.Update(.05, true, false, 6.5);
                sleep += .05;
            }
            Check(!moods.Sleeping && moods.Motion == PetMotion.Stretch, "Wakes into a stretch");
            Check(sleep >= 3.5 && sleep <= 4.1, "Nap length");
            Check(!moods.TryPounce(), "No pounce during stretch");

            double stretch = 0;
            while (moods.Motion == PetMotion.Stretch && stretch < 3)
            {
                moods.Update(.05, true, false, 6.5);
                stretch += .05;
            }
            Check(moods.Motion == PetMotion.None && stretch >= 1.5 && stretch <= 1.8, "Stretch finishes");

            bool sleptAgain = false;
            for (int i = 0; i < 5 * 20; ++i)
            {
                moods.Update(.05, true, false, 6.5);
                if (moods.Sleeping) sleptAgain = true;
            }
            Check(!sleptAgain, "One nap per long rest");

            moods.Update(.05, true, false, 1);
            bool sleptAfterReset = false;
            double next = 0;
            while (!sleptAfterReset && next < 10)
            {
                moods.Update(.05, true, false, 6.5);
                next += .05;
                if (moods.Sleeping) sleptAfterReset = true;
            }
            Check(sleptAfterReset, "Next long rest naps again");
        }

        private static void PounceCycle()
        {
            var moods = new Moods(new Random(9));
            moods.Update(.05, true, false, 3);
            Check(moods.TryPounce() && moods.Motion == PetMotion.Pounce, "Pounce from seated idle");
            double t = 0;
            while (moods.Motion == PetMotion.Pounce && t < 2)
            {
                moods.Update(.05, true, false, 3);
                t += .05;
            }
            Check(moods.Motion == PetMotion.None && Math.Abs(t - .8) <= .12, "Pounce lasts .8s");
            Check(!moods.TryPounce(), "Pounce cools down");
            for (int i = 0; i < 200; ++i) moods.Update(.05, true, false, 3);
            Check(!moods.Sleeping, "Awake after pounce");
            Check(moods.TryPounce(), "Pounce available after cooldown");
        }

        private static void PouncePhases()
        {
            Check(Moods.PounceCrouch(0) == 0 && Moods.PounceCrouch(1) == 0 && Moods.PounceCrouch(.145) > .99,
                "Crouch arc");
            Check(Moods.PounceAir(.25) == 0 && Moods.PounceAir(.75) == 0 && Moods.PounceAir(.5) > .99,
                "Air arc");
            Check(Moods.PounceLand(.75) == 0 && Moods.PounceLand(.875) > .99 && Math.Abs(Moods.PounceLand(1)) < 1e-9,
                "Landing arc");
            Check(Moods.PounceMove(0) == 0 && Moods.PounceMove(.25) == 0
                && Moods.PounceMove(.75) == 1 && Moods.PounceMove(1) == 1, "Move window");
            double previous = -1;
            for (int i = 0; i <= 50; ++i)
            {
                double value = Moods.PounceMove(i / 50.0);
                Check(value >= previous && value >= 0 && value <= 1, "Monotonic move");
                previous = value;
            }
        }

        private static void PounceTarget()
        {
            var limits = new Rect(0, 0, 1000, 600);
            double size = 120;
            Point start = new Point(400, 300);
            Point center = new Point(460, 360);

            Point far = PetWindow.PounceTarget(start, new Point(center.X + 500, center.Y), size, limits);
            Check(Math.Abs(far.X + size / 2 - (center.X + 46)) < 1e-9 && Math.Abs(far.Y - start.Y) < 1e-9,
                "Hop capped at 46 DIP");

            Point near = PetWindow.PounceTarget(start, new Point(center.X + 130, center.Y), size, limits);
            Check(Math.Abs(near.X + size / 2 - (center.X + 22)) < 1e-9, "Stops 108 DIP short of pointer");

            Point close = PetWindow.PounceTarget(start, new Point(center.X + 90, center.Y), size, limits);
            Check(close == start, "No hop when pointer is close");

            Point edge = PetWindow.PounceTarget(new Point(880, 300), new Point(1200, 360), size, new Rect(0, 0, 880, 480));
            Check(edge.X <= 880 && edge.Y <= 480 && edge.X >= 0 && edge.Y >= 0, "Clamped to work area");
        }
    }
}
