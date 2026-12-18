using System.Windows.Media;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Cat
    {
        private sealed partial class Pose
        {
            // Head-local coordinates. The caller mirrors the entire pose for leftward views.
            private void DrawFace()
            {
                string outline = Side
                    ? "M-29 1 Q-30 -10 -20 -20 L-21 -36 Q-21 -42 -17 -40 L-4 -28 Q2 -30 11 -26 L20 -40 Q24 -42 23 -34 L22 -19 Q27 -14 30 -6 Q31 -2 38 3 Q42 6 36 12 Q31 23 14 26 C-8 29 -28 19 -29 1Z"
                    : Diagonal && !Back
                    ? "M-32 4 Q-34 -11 -25 -18 L-26 -34 Q-25 -40 -21 -37 L-7 -26 Q4 -29 15 -24 L28 -35 Q32 -37 32 -31 L31 -12 Q35 -5 34 3 Q37 10 34 15 Q24 31 5 31 Q-24 30 -32 4Z"
                    : Diagonal
                    ? "M-33 0 Q-34 -9 -28 -15 L-29 -34 Q-29 -39 -25 -37 L-9 -25 Q-1 -27 13 -25 L23 -38 Q27 -41 27 -35 L28 -16 Q34 -8 34 1 L38 5 Q40 8 34 11 Q30 28 1 31 Q-34 28 -33 0Z"
                    : "M-34 2 Q-34 -9 -29 -15 L-29 -35 Q-29 -40 -24 -37 L-10 -25 Q0 -28 11 -25 L25 -37 Q30 -40 30 -34 L29 -15 Q34 -7 34 3 Q34 27 1 31 Q-34 28 -34 2Z";
                Fill(outline, Fur("#e8994f"));
                Clip(outline);
                Fill(outline, Gradient(-6, -28, 6, 33, Fur("#f3a75c"), Fur("#ef9750"), Fur("#dc783c")));
                Brush stripe = Fur("#bf5b2b");
                if (Back) RearFace(stripe);
                else if (Side) ProfileFace(stripe);
                else FrontFace(stripe);
                Pop();

                // Chin and whiskers extend past the cheek silhouette.
                if (Back)
                {
                    if (Diagonal)
                        Stroke("M30 7 Q44 3 52 10 M31 10 Q44 9 49 17", Solid("#a66637a1"), .9);
                }
                else
                {
                    Stroke(Side ? "M37 10 Q28 26 15 26" : Diagonal
                        ? "M32 17 Q22 32 6 31 Q-12 30 -21 22"
                        : "M-31 13 Q-20 31 1 31 Q23 30 31 14", Solid("#b36a3b80"), .91);
                    if (Side) Whisk(21, 8, -.98);
                    else
                    {
                        Whisk(Diagonal ? 8 : -7, 13, Diagonal ? -1.26 : -1);
                        Whisk(Diagonal ? 23 : 7, 13, Diagonal ? .69 : 1);
                    }
                }
                Grain(outline);
                Ornament(Side ? -13 : Diagonal ? -17 : 18, -20, Diagonal ? 2 : 0, Side ? -26 : -24, .56);
            }

            private void ProfileFace(Brush stripe)
            {
                Fill("M-13 18 Q2 13 10 5 Q14 3 18 2 Q24 4 28 -3 L46 2 L42 23 L21 36 L-9 27Z", Solid("#fff0d5"));
                Fill("M-35 -1 Q-15 2 6 -5 Q-3 1 -11 3 L-7 4 Q-14 6 -35 5 Z M-24 13 Q-15 11 4 4 Q-5 11 -16 15Z M0 -32 Q12 -24 11 -12 L7 -16 L7 -14 L-5 -29 Z M10 -30 Q24 -24 24 -14 L17 -20 L19 -15 L6 -27Z", stripe);
                Fill("M-21 -38 Q-10 -34 -3 -20 L-17 -12Z", Fur("#ffd39c"));
                Fill("M-19 -34 Q-12 -30 -6 -21 L-16 -17Z", Solid("#e1816e"));
                Fill("M12 -26 L22 -40 L21 -20Z", Fur("#cd7142"));
                Stroke("M-15 -18 L-15 -26 M-12 -19 L-13 -23 M-10 -17 L-11 -21", Solid("#ffdeac"), 1.35);
                Stroke("M10 -10 Q13 -14 17 -13 M-18 7 L-5 4", Fur("#ffcb87"), 1.6);
                Fill("M26 -9 Q29 -2 39 2 L31 6Z", Solid("#ffe3b6"));
                Eye(18.5, -3, .82, .99, .14);
                Fill("M32 2 Q35 .3 40 2 L37 8 Q33 7 32 2", Solid("#774233"));
                Fill("M33.5 2 L40 2 L37 5Z", Solid("#e58b71"));
                Stroke("M37 7 Q35 14 29 11", Solid("#774233"), 1.05);
                Oval(6, 7, 5.4, 2.4, Solid("#e57c5577"));
            }

            private void RearFace(Brush stripe)
            {
                Fill("M-34 -11 L-31 -40 L-8 -22 Q-25 -22 -34 -11 M11 -23 L30 -40 L31 -11 Q27 -21 11 -23", Fur("#d3763c"));
                Fill("M-25 -28 Q-16 -22 -14 -9 L-23 -17 L-20 -13 L-31 -21Z M-11 -31 Q-7 -26 -6 -13 L-12 -17 L-17 -28Z M0 -28 Q8 -22 5 -11 L0 -16 L-4 -28Z M10 -27 L21 -30 Q17 -20 12 -16Z", stripe);
                Stroke("M-25 -33 L-13 -23 M25 -33 L16 -24", Fur("#fdbd75"), 1.45);
                Fill("M-35 7 Q-26 7 -17 14 Q-27 12 -36 12 M32 6 Q25 8 18 14 Q26 12 35 12", stripe);
            }

            private void FrontFace(Brush stripe)
            {
                Fill(Diagonal
                    ? "M-27 16 Q-9 16 6 8 C12 5 13 -2 16 -5 Q17 1 24 7 Q33 8 39 1 L40 28 L9 36 L-27 25Z"
                    : "M-34 11 Q-18 16 -8 6 Q-2 1 0 -7 Q3 2 10 7 Q19 13 33 11 L30 28 L0 35 L-30 28Z",
                    Solid("#fff0d5"));
                Fill("M-37 -2 Q-25 2 -12 1 Q-20 6 -37 5Z M-36 7 Q-25 9 -15 7 Q-22 13 -33 13Z M37 -3 Q30 1 23 0 Q28 5 37 4Z M36 5 Q30 8 25 7 L35 11Z", stripe);
                Layer(Diagonal ? 12 : 0, 0, Diagonal ? -.18 : 0);
                Fill("M-21 -29 Q-14 -23 -10 -11 L-14 -15 L-15 -12 L-25 -24Z M-12 -30 Q-5 -22 -5 -11 L-9 -16 L-10 -14 L-17 -27Z M-4 -29 Q-1 -24 0 -11 L-3 -13 L-2 -8 Q-9 -18 -8 -29Z M4 -29 L11 -26 Q8 -16 4 -12 L4 -16 L1 -12Z M15 -26 L20 -23 Q17 -18 13 -13Z", stripe);
                Pop();
                for (int k = -1; k <= 1; k += 2)
                {
                    Layer(Diagonal ? 3 : 0, 0, 0, k, 1);
                    Fill("M13 -22 L27 -35 Q28 -24 26 -15 Q20 -21 13 -22", Fur("#ffd09b"));
                    Fill("M16 -23 L25 -31 L25 -19Z", Solid("#e1816e"));
                    Stroke("M20 -21 L22 -25 M23 -20 L23 -23", Solid("#ffdeac"), 1);
                    Pop();
                }
                Stroke(Diagonal ? "M-6 -6 L-1 -8 M22 -7 L25 -6" : "M-17 -7 L-12 -9 M12 -9 L17 -7", Fur("#ffcf8e"), 2.2);
                Oval(Diagonal ? -8 : -18, 10, 5.3, 2.5, Solid("#df775580"), .1);
                Oval(Diagonal ? 30 : 18, 10, 4.7, 2.35, Solid("#df775580"), -.1);
                Eye(Diagonal ? .5 : -13, 1, 1, 1, -.12);
                Eye(Diagonal ? 25 : 13, 1, Diagonal ? .77 : 1, 1, .12);
                Layer(Diagonal ? 16 : 0, 12);
                Fill("M-4 -1 Q0 -3 4 -1 Q4 1 0 3 Q-4 1 -4 -1", Solid("#774233"));
                Fill("M-3 -1 Q0 -2 3 -1 L0 1Z", Solid("#ec9781"));
                if (MouthOpen > .06)
                {
                    double o = MouthOpen;
                    Stroke("M-4 3.2 Q0 5 4 3.2", Solid("#774233"), 1.05);
                    Oval(0, 4.8 + 5.4 * o, 3.2 + 3.3 * o, 1.4 + 7.2 * o, Solid("#6b352c"));
                    Oval(0, 4.2 + 9.4 * o, 1.0 + 2.0 * o, .5 + 3.2 * o, Solid("#e58a80"));
                    if (o > .45)
                        Fill("M-3 4.4 L-1.6 7.2 L-.3 4.8 Z M3 4.4 L1.6 7.2 L.3 4.8 Z", Solid("#fff7e6"));
                }
                else
                {
                    Stroke("M0 2 L0 4 Q-3 8 -6 5 M0 4 Q3 7 6 5", Solid("#774233"), 1.1);
                }
                Pop();
            }

            private void Eye(double x, double y, double sx, double sy, double angle)
            {
                Layer(x, y, angle, sx, sy);
                if (Sleeping || Blink || Hello || ClosedEyes)
                {
                    bool happy = Hello || ClosedEyes;
                    Stroke(happy ? "M-7 1 Q0 -8 7 1" : "M-7 0 Q0 7 7 0",
                        Solid(Coat == 3 ? "#fff0d5" : "#583222"), 2.2);
                }
                else
                {
                    double gx = EyeGazeX * 1.6, gy = EyeGazeY * 1.4;
                    Fill("M-8 -3 Q-3 -10 3 -6 Q8 -3 7 3 Q2 9 -4 5 Q-7 3 -8 -3Z", Solid("#583222"));
                    Oval(.1 + gx, .2 + gy, 6.1, 5.95,
                        Gradient(gx - 2, gy - 5, gx + 1, gy + 6, Solid("#4e4830"), Solid("#a29c53"), Solid("#eed16e")));
                    Oval(.75 + gx, -.55 + gy, 3.8, 5.65, Solid("#34251e"));
                    Stroke("M-8 -4 Q1 -11 7 -3", Solid(Coat == 3 ? "#e5cda9" : "#663623"), 1.45);
                    Stroke("M-5 5 Q.5 9 5 5", Solid("#ffdd9b"), 1.4);
                    Oval(-1.6 + gx * .8, -3.3 + gy * .8, 1.58, 1.58, Solid("#fffbea"));
                    Oval(3.2 + gx * .8, 2 + gy * .8, .63, .63, Solid("#fff7dd"));
                }
                Pop();
            }

            private void Whisk(double x, double y, double scale)
            {
                Layer(x, y, 0, scale, 1);
                Oval(0, 0, .7, .7, Solid("#bd865e"));
                Oval(4, 1.5, .7, .7, Solid("#bd865e"));
                Oval(1.5, 3.5, .7, .7, Solid("#bd865e"));
                Stroke("M5 0 Q23 -6 38 0 M5 2 Q22 0 36 8 M5 4 Q21 6 28 14", Solid("#ad754a94"), .87);
                Stroke("M5 -.6 Q22 -7 33 -2 M5 1 Q20 -1 31 5 M5 3.2 Q19 4 26 12", Solid("#fff4da"), 1.02);
                Pop();
            }
        }
    }
}
