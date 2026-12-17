using System;
using System.Windows;

namespace Ihomy.DesktopPet
{
    internal enum Heading { Side, Away, Toward }

    // Both positions and limits refer to the upper-left corner of the pet, in DIPs.
    internal sealed class Roaming
    {
        private readonly Random random;
        private Point origin;
        private Point target;
        private double progress;
        private double restDuration;
        private int arrivals;

        public Point Position { get; private set; }
        public bool Walking { get; private set; }
        public bool FacingRight { get; private set; }
        public Heading View { get; private set; }
        public double Distance { get; private set; }
        public double RestTime { get; private set; }

        public Roaming(Random random)
        {
            this.random = random;
        }

        public void Place(Point position, Rect limits)
        {
            Position = new Point(Math.Max(limits.Left, Math.Min(position.X, limits.Right)),
                                 Math.Max(limits.Top, Math.Min(position.Y, limits.Bottom)));
            Rest(1.5);
        }

        public void Tick(double seconds, Rect limits, bool roam, double speed)
        {
            // A resized pet or a changed work area can invalidate either end of a walk.
            if (!limits.Contains(Position) || (Walking && !limits.Contains(target)))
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
                origin = Position;
                target = PickTarget(limits);
                Vector direction = target - origin;
                if (direction.X != 0) FacingRight = direction.X > 0;
                // Use the entire leg so the view stays stable even at subpixel speeds.
                double slope = Math.Atan2(Math.Abs(direction.Y), Math.Abs(direction.X));
                View = slope <= 12 * Math.PI / 180 ? Heading.Side
                    : direction.Y < 0 ? Heading.Away : Heading.Toward;
                Walking = true;
                RestTime = progress = 0;
            }

            // Integrate a trapezoidal speed profile. The first and last 6 DIPs
            // accelerate and brake without exceeding the selected cruising speed.
            Vector path = target - origin;
            double length = path.Length;
            double ramp = Math.Min(12, length);
            progress += seconds * speed;
            double left = length + ramp - progress;
            Point previous = Position;
            if (left <= 0)
            {
                Position = target;
                ++arrivals;
                Rest(arrivals % 4 == 0 ? 12 + random.NextDouble() * 4 : 2.5 + random.NextDouble() * 3);
                RestTime = -left / speed;
            }
            else
            {
                double traveled = progress - ramp / 2;
                if (progress < ramp) traveled = progress * progress / (2 * ramp);
                if (left < ramp) traveled = length - left * left / (2 * ramp);
                Position = origin + path * (traveled / length);
            }
            Distance += (Position - previous).Length;
        }

        private void Rest(double duration)
        {
            Walking = false;
            RestTime = 0;
            restDuration = duration;
        }

        private Point PickTarget(Rect limits)
        {
            if (random.NextDouble() < 0.85)
                limits.Intersect(new Rect(Position.X - 260, Position.Y - 150, 520, 300));

            // Avoid tiny shuffles even on a narrow screen, without retrying forever.
            double minimum = Math.Min(60, Math.Max(limits.Width, limits.Height) / 4);
            // Sometimes stroll straight across, provided there is room for a full leg.
            if (limits.Width >= 2 * minimum && random.NextDouble() < 0.25)
                limits = new Rect(limits.Left, Position.Y, limits.Width, 0);

            for (int i = 0; i < 5; i++)
            {
                Point point = new Point(limits.Left + random.NextDouble() * limits.Width,
                                        limits.Top + random.NextDouble() * limits.Height);
                if ((point - Position).Length >= minimum) return point;
            }
            return new Point(Position.X < limits.Left + limits.Width / 2 ? limits.Right : limits.Left,
                             Position.Y < limits.Top + limits.Height / 2 ? limits.Bottom : limits.Top);
        }
    }
}
