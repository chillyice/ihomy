using System;
using System.Windows;

namespace Ihomy.DesktopPet
{
    internal enum Heading { Side, Away, Toward, Front, Back }

    // Positions along the spine in the 320-unit drawing. A negative clock is standing still.
    internal struct Stride
    {
        public const double Length = 102;
        public readonly double Lift, Turn, Travel, Impact;
        private readonly double shift, advance;
        private readonly bool walking, first;

        public Stride(double cycles)
        {
            walking = cycles >= 0;
            double beat = walking ? 2 * cycles : 0;
            double half = Math.Floor(beat);
            first = half % 2 == 0;
            // Each diagonal pair lands after 13/16 of a beat, then all four feet rest.
            double t = Math.Min(1, (beat - half) * 16 / 13);
            const double r = .18;
            double weight = t < r ? t * t / (2 * r * (1 - r))
                : t > 1 - r ? 1 - (1 - t) * (1 - t) / (2 * r * (1 - r))
                : (t - r / 2) / (1 - r);
            double smooth = t * t * t * (10 + t * (-15 + 6 * t));
            Lift = t < 1 ? Math.Pow(Math.Sin(Math.PI * t), 1.35) : 0;
            Turn = walking ? 1 - 2 * t : 0;
            Travel = Length * (half + weight) / 2;
            // A short weight drop as the landing pair settles on the floor.
            double landing = beat - Math.Floor(beat) - 13.0 / 16;
            if (landing < -.5) landing += 1;
            if (landing > .5) landing -= 1;
            double shock = Math.Abs(landing);
            Impact = walking && shock < .2 ? .5 * (1 + Math.Cos(Math.PI * shock / .2)) : 0;
            shift = walking ? Length * (.25 - .5 * weight) : 0;
            advance = Length * (smooth - .5);
        }

        public bool Swings(bool front, bool left) { return walking && (front == left) == first; }

        public double Foot(bool front, bool left)
        {
            return (front ? 81 : -72) + shift + (Swings(front, left) ? advance : 0);
        }

        // Keep the 1.44-second reference cycle at the default speed and size.
        public static double CyclesPerSecond(double speed, double size)
        {
            return Math.Min(2.1, (speed / 50) * (120 / size) / 1.44);
        }
    }

    // Both positions and limits refer to the upper-left corner of the pet, in DIPs.
    internal sealed class Roaming
    {
        // Screen displacement per drawing unit of forward travel, before scaling.
        private static readonly double Diagonal = Math.Sqrt(.5);
        private static readonly Vector[] Directions = {
            new Vector(1, 0), new Vector(Diagonal, Diagonal * .56),
            new Vector(0, .49), new Vector(-Diagonal, Diagonal * .56),
            new Vector(-1, 0), new Vector(-Diagonal, -Diagonal * .56),
            new Vector(0, -.49), new Vector(Diagonal, -Diagonal * .56)
        };
        private readonly Random random;
        private Point origin;
        private Point target;
        private Vector projection;
        private double startCycles, endCycles, endTravel, walkSize;
        private double restDuration;
        private int arrivals;

        public Point Position { get; private set; }
        public bool Walking { get; private set; }
        public bool FacingRight { get; private set; }
        public Heading View { get; private set; }
        public double Cycles { get; private set; }
        public double Distance { get; private set; }
        public double RestTime { get; private set; }
        public bool Brisk { get; private set; }

        public Roaming(Random random)
        {
            this.random = random;
        }

        private static Point Clamp(Point position, Rect limits)
        {
            return new Point(Math.Max(limits.Left, Math.Min(position.X, limits.Right)),
                             Math.Max(limits.Top, Math.Min(position.Y, limits.Bottom)));
        }

        public void Place(Point position, Rect limits)
        {
            Position = Clamp(position, limits);
            Rest(1.5);
        }

        public void Tick(double seconds, Rect limits, bool roam, double speed, double size = 120)
        {
            // A resized pet or a changed work area can invalidate either end of a walk.
            if (Clamp(Position, limits) != Position || (Walking && (size != walkSize || Clamp(target, limits) != target)))
                Place(Position, limits);

            if (!roam || speed <= 0 || (limits.Width == 0 && limits.Height == 0))
            {
                if (Walking) Rest(1.5);
                RestTime += Math.Max(0, seconds);
                return;
            }

            if (seconds <= 0) return;
            if (!Walking)
            {
                double wait = Math.Max(0, restDuration - RestTime);
                if (seconds <= wait)
                {
                    RestTime += seconds;
                    return;
                }

                seconds -= wait;
                BeginWalk(limits, size);
            }

            // The body advances exactly as far as the supporting feet move backwards.
            double rate = Stride.CyclesPerSecond(speed * (Brisk ? 1.18 : 1), size);
            double pending = Cycles + seconds * rate;
            Cycles = Math.Min(endCycles, pending);
            Point previous = Position;
            double travel = new Stride(Cycles).Travel - startCycles * Stride.Length;
            if (Cycles >= endCycles || travel > endTravel)
            {
                Position = target;
                ++arrivals;
                Rest(arrivals % 4 == 0 ? 12 + random.NextDouble() * 4 : 2.5 + random.NextDouble() * 3);
                RestTime = (pending - Cycles) / rate;
            }
            else Position = Clamp(origin + projection * travel, limits);
            Distance += (Position - previous).Length;
        }

        private void Rest(double duration)
        {
            Walking = false;
            Brisk = false;
            RestTime = 0;
            restDuration = duration;
        }

        private static double Room(double value, double lower, double upper, double delta)
        {
            if (delta == 0) return double.PositiveInfinity;
            return ((delta > 0 ? upper : lower) - value) / delta;
        }

        private void BeginWalk(Rect area, double size)
        {
            var limits = area;
            if (random.NextDouble() < 0.85)
                limits.Intersect(new Rect(Position.X - 260, Position.Y - 150, 520, 300));

            // Pick uniformly among directions with enough room. A tiny work area
            // may only allow part of one beat, so keep the longest ray as fallback.
            double minimum = Math.Min(60, Math.Max(limits.Width, limits.Height) / 4);
            double capacity = 0, longest = 0;
            int choices = 0;
            foreach (Vector direction in Directions)
            {
                Vector step = direction * (size / 320 * Stride.Length / 2);
                double room = Math.Min(Room(Position.X, limits.Left, limits.Right, step.X),
                                       Room(Position.Y, limits.Top, limits.Bottom, step.Y));
                if (Math.Floor(room) * step.Length >= minimum)
                {
                    if (random.Next(++choices) != 0) continue;
                }
                else if (choices != 0 || room * step.Length <= longest) continue;
                projection = direction * (size / 320);
                capacity = room;
                longest = room * step.Length;
            }

            if (projection.X != 0) FacingRight = projection.X > 0;
            View = projection.Y == 0 ? Heading.Side
                : projection.X == 0 ? (projection.Y < 0 ? Heading.Back : Heading.Front)
                : projection.Y < 0 ? Heading.Away : Heading.Toward;
            int beats = choices == 0 ? 1 : random.Next(
                (int)Math.Ceiling(minimum * 2 / (projection.Length * Stride.Length)), (int)capacity + 1);
            Cycles = startCycles = Math.Ceiling(Cycles * 2) / 2;
            endCycles = startCycles + beats * .5;
            origin = Position;
            walkSize = size;
            endTravel = Stride.Length * .5 * Math.Min(beats, capacity);
            target = Clamp(origin + projection * endTravel, area);
            Walking = true;
            Brisk = beats >= 5;
            RestTime = 0;
        }
    }
}
