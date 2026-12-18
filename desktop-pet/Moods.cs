using System;

namespace Ihomy.DesktopPet
{
    internal enum PetMotion { None, LookAround, EarFlick, Yawn, Groom, Knead, Stretch, Pounce }

    // Picks the small things the cat does while it sits still. Walking, hovering,
    // dragging and menus arrive here as busy or unseated, so those states cancel
    // the current motion. All timing lives here and is covered by the unit tests.
    internal sealed class Moods
    {
        private readonly Random random;
        private PetMotion last;
        private double motionTime, idleWait, sleepTime, pounceCooldown;
        private bool nappedOut;

        public PetMotion Motion { get; private set; }
        public double Progress { get; private set; }
        public bool Sleeping { get; private set; }

        public Moods(Random random)
        {
            this.random = random;
            idleWait = 2.5 + random.NextDouble() * 2.5;
        }

        public static double DurationOf(PetMotion motion)
        {
            switch (motion)
            {
                case PetMotion.LookAround: return 2.4;
                case PetMotion.EarFlick: return .55;
                case PetMotion.Yawn: return 1.5;
                case PetMotion.Groom: return 2.7;
                case PetMotion.Knead: return 2.0;
                case PetMotion.Stretch: return 1.6;
                case PetMotion.Pounce: return .8;
                default: return 0;
            }
        }

        public static double Clamp01(double value)
        {
            return value < 0 ? 0 : value > 1 ? 1 : value;
        }

        public static double PounceCrouch(double t)
        {
            t = Clamp01(t);
            return t < .29 ? Math.Sin(Math.PI * t / .29) : 0;
        }

        public static double PounceAir(double t)
        {
            t = Clamp01(t);
            return t > .25 && t < .75 ? Math.Sin(Math.PI * (t - .25) / .5) : 0;
        }

        public static double PounceLand(double t)
        {
            t = Clamp01(t);
            return t > .75 ? Math.Sin(Math.PI * (t - .75) / .25) : 0;
        }

        public static double PounceMove(double t)
        {
            double u = Clamp01((t - .25) / .5);
            return u * u * (3 - 2 * u);
        }

        public bool TryPounce()
        {
            if (Sleeping || pounceCooldown > 0) return false;
            if (Motion == PetMotion.Stretch || Motion == PetMotion.Pounce) return false;
            Start(PetMotion.Pounce);
            return true;
        }

        public void Cancel()
        {
            Sleeping = false;
            Motion = PetMotion.None;
            Progress = 0;
            motionTime = 0;
            sleepTime = 0;
            nappedOut = false;
            idleWait = 2.2 + random.NextDouble() * 2.5;
        }

        public void Update(double seconds, bool seated, bool busy, double rest)
        {
            if (seconds < 0) seconds = 0;
            if (pounceCooldown > 0) pounceCooldown = Math.Max(0, pounceCooldown - seconds);
            if (busy || !seated)
            {
                Sleeping = false;
                Motion = PetMotion.None;
                Progress = 0;
                motionTime = 0;
                sleepTime = 0;
                nappedOut = false;
                idleWait = 2.2 + random.NextDouble() * 2.5;
                return;
            }
            if (rest < 6.45)
            {
                nappedOut = false;
                if (Sleeping)
                {
                    Sleeping = false;
                    sleepTime = 0;
                }
            }

            if (Motion == PetMotion.Pounce)
            {
                Advance(seconds);
                return;
            }

            if (rest > 6.45 && !nappedOut)
            {
                if (Motion != PetMotion.None && Motion != PetMotion.Stretch)
                {
                    Advance(seconds);
                    if (Motion != PetMotion.None) return;
                }
                if (!Sleeping)
                {
                    Sleeping = true;
                    sleepTime = 0;
                    Motion = PetMotion.None;
                    Progress = 0;
                }
                sleepTime += seconds;
                // A long rest wakes into one stretch, then the cat sits awake.
                if (sleepTime >= 3.8)
                {
                    Sleeping = false;
                    nappedOut = true;
                    Start(PetMotion.Stretch);
                }
                return;
            }

            Sleeping = false;
            if (Motion != PetMotion.None)
            {
                Advance(seconds);
                return;
            }
            idleWait -= seconds;
            if (idleWait <= 0) Start(PickIdle());
        }

        private void Start(PetMotion motion)
        {
            Motion = motion;
            motionTime = 0;
            Progress = 0;
        }

        private void Advance(double seconds)
        {
            motionTime += seconds;
            double duration = DurationOf(Motion);
            Progress = duration <= 0 ? 1 : Math.Min(1, motionTime / duration);
            if (motionTime < duration) return;
            PetMotion done = Motion;
            Motion = PetMotion.None;
            Progress = 0;
            if (done == PetMotion.Pounce)
            {
                pounceCooldown = 5 + random.NextDouble() * 4;
                idleWait = 1.2 + random.NextDouble() * 1.6;
                return;
            }
            last = done;
            idleWait = done == PetMotion.Stretch ? 1.6 + random.NextDouble() * 2.0 : 3.2 + random.NextDouble() * 5.0;
        }

        private PetMotion PickIdle()
        {
            double roll = random.NextDouble();
            PetMotion pick = roll < .28 ? PetMotion.LookAround
                : roll < .52 ? PetMotion.Groom
                : roll < .70 ? PetMotion.Yawn
                : roll < .88 ? PetMotion.Knead
                : PetMotion.EarFlick;
            if (pick != last) return pick;
            switch (pick)
            {
                case PetMotion.LookAround: return PetMotion.Yawn;
                case PetMotion.Yawn: return PetMotion.Groom;
                case PetMotion.Groom: return PetMotion.Knead;
                case PetMotion.Knead: return PetMotion.LookAround;
                default: return PetMotion.LookAround;
            }
        }
    }
}
