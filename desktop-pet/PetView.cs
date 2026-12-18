using System.Windows;

namespace Ihomy.DesktopPet
{
    // Shared animation state for the selectable species. Each species owns its
    // own illustration and pose logic.
    internal abstract class PetView : FrameworkElement
    {
        internal int Coat, Accessory;
        internal double Time, Cycles, Rest;
        internal bool Right = true, Walking, Lifted, Hello, Sleeping;
        internal Heading View = Heading.Side;
        internal PetMotion Motion;
        internal double MotionProgress, GazeX, GazeY, WalkTime = 1;
        internal bool Brisk;

        internal void CopyStateFrom(PetView other)
        {
            Coat = other.Coat;
            Accessory = other.Accessory;
            Time = other.Time;
            Cycles = other.Cycles;
            Rest = other.Rest;
            Right = other.Right;
            Walking = other.Walking;
            Lifted = other.Lifted;
            Hello = other.Hello;
            Sleeping = other.Sleeping;
            View = other.View;
            Motion = other.Motion;
            MotionProgress = other.MotionProgress;
            GazeX = other.GazeX;
            GazeY = other.GazeY;
            WalkTime = other.WalkTime;
            Brisk = other.Brisk;
        }
    }
}
