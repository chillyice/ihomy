using System;
using System.Windows;

namespace Ihomy.DesktopPet
{
    internal enum Heading { Side, Away, Toward, Front, Back }

    // Positions along the spine in the 320-unit drawing. A negative clock is standing still.
    internal struct Stride
    {
        public const double Length = 102;
        public readonly double Travel, Impact, BodyBob, HeadBob;
        private readonly double cycles;
        private readonly bool walking;

        public Stride(double cycles)
        {
            walking = cycles >= 0;
            this.cycles = walking ? cycles : 0;
            Travel = walking ? Length * cycles : 0;
            double phase = walking ? this.cycles - Math.Floor(this.cycles) : 0;
            BodyBob = walking ? MocapGait.BodyAt(phase) : 0;
            HeadBob = walking ? MocapGait.HeadAt(phase) : 0;
            Impact = walking ? Math.Min(1, Math.Max(0, BodyBob / 1.2)) : 0;
        }

        private double Local(bool front, bool left)
        {
            double phase = MocapGait.Phase(front, left);
            double local = cycles - phase;
            return local - Math.Floor(local);
        }

        public bool Swings(bool front, bool left)
        {
            return walking && Local(front, left) >= MocapGait.Duty;
        }

        public double Foot(bool front, bool left)
        {
            double axis = front ? 81 : -72;
            if (!walking) return axis;
            // The supporting paw slides back by exactly the body travel during stance,
            // so a planted paw stays fixed on screen. During swing the mocap reach curve
            // carries it forward, with the slight toe-off drag and braking overshoot.
            double range = MocapGait.Duty * Length;
            double local = Local(front, left);
            if (local < MocapGait.Duty)
                return axis + range * (.5 - local / MocapGait.Duty);
            double u = (local - MocapGait.Duty) / (1 - MocapGait.Duty);
            return axis + range * (-.5 + MocapGait.ReachAt(u));
        }

        public double Lift(bool front, bool left)
        {
            if (!walking) return 0;
            double local = Local(front, left);
            if (local < MocapGait.Duty) return 0;
            return MocapGait.Lift(front, (local - MocapGait.Duty) / (1 - MocapGait.Duty));
        }

        public double Turn(bool front, bool left)
        {
            if (!walking) return 0;
            double local = Local(front, left);
            if (local < MocapGait.Duty) return 0;
            return 1 - 2 * (local - MocapGait.Duty) / (1 - MocapGait.Duty);
        }

        // Keep the 1.44-second reference cycle at the default speed and size.
        public static double CyclesPerSecond(double speed, double size)
        {
            return Math.Min(2.1, (speed / 50) * (120 / size) / 1.44);
        }

        public static double DogCyclesPerSecond(double speed, double size, bool brisk)
        {
            return brisk ? Math.Min(2.1, (speed / 50) * (120 / size) / .88) : CyclesPerSecond(speed, size);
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
        private const double TurnDuration = .38;
        private double turnRemaining, routeClock;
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
        public double RoutePhase { get { return Walking ? Cycles - startCycles : double.PositiveInfinity; } }
        public double CyclesLeft { get { return Walking ? endCycles - Cycles : double.PositiveInfinity; } }
        public double TurnProgress { get { return Walking ? 1 - turnRemaining / TurnDuration : 1; } }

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

        public void Tick(double seconds, Rect limits, bool roam, double speed, double size = 120, bool dog = false)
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
                BeginWalk(limits, size, dog);
            }

            // A dog turns in place before setting off. Drive both feet and position
            // from one eased distance so that acceleration never slides the paws.
            if (turnRemaining > 0)
            {
                double turn = Math.Min(turnRemaining, seconds);
                turnRemaining -= turn;
                seconds -= turn;
                if (seconds <= 0) return;
            }
            double rate = dog ? Stride.DogCyclesPerSecond(speed, size, Brisk)
                              : Stride.CyclesPerSecond(speed * (Brisk ? 1.18 : 1), size);
            double pending = Cycles + seconds * rate;
            if (dog)
            {
                routeClock += seconds * rate;
                pending = startCycles + EasedDistance(routeClock, endCycles - startCycles);
            }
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

        // The integral of smoothstep accelerates from rest to cruise over a
        // quarter cycle. Mirror it for braking. Excess time goes to RestTime.
        private static double EasedDistance(double time, double length)
        {
            double ramp = Math.Min(.25, length);
            if (time >= length + ramp) return time - ramp;
            if (time >= ramp && time < length) return time - .5 * ramp;
            double t = (time < ramp ? time : length + ramp - time) / ramp;
            double distance = ramp * t * t * t * (1 - .5 * t);
            return time < ramp ? distance : length - distance;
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

        private void BeginWalk(Rect area, double size, bool dog)
        {
            var limits = area;
            if (random.NextDouble() < 0.85)
                limits.Intersect(new Rect(Position.X - 260, Position.Y - 150, 520, 300));

            // Pick uniformly among directions with enough room. A tiny work area
            // may only allow part of one cycle, so keep the longest ray as fallback.
            double minimum = Math.Min(60, Math.Max(limits.Width, limits.Height) / 4);
            double capacity = 0, longest = 0;
            int choices = 0;
            foreach (Vector direction in Directions)
            {
                Vector step = direction * (size / 320 * Stride.Length);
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
            int cycles = choices == 0 ? 1 : random.Next(
                (int)Math.Ceiling(minimum / (projection.Length * Stride.Length)), (int)capacity + 1);
            Cycles = startCycles = Math.Ceiling(Cycles);
            endCycles = startCycles + (dog ? Math.Min(cycles, capacity) : cycles);
            turnRemaining = dog ? TurnDuration : 0;
            routeClock = 0;
            origin = Position;
            walkSize = size;
            endTravel = Stride.Length * Math.Min(cycles, capacity);
            target = Clamp(origin + projection * endTravel, area);
            Walking = true;
            Brisk = cycles >= 3;
            RestTime = 0;
        }
    }
}
