using System.Windows.Media;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Dog
    {
        private sealed partial class Pose
        {
            // Head-local coordinates. The caller mirrors the entire pose for leftward views.
            private void DrawFace()
            {
                string outline = Side
                    ? "M-31 5 C-34 -8 -27 -22 -12 -28 C2 -35 20 -31 28 -20 C33 -14 42 -1 46 5 C49 10 46 16 39 18 C31 22 20 29 4 30 C-14 31 -27 23 -31 12 Z"
                    : Diagonal && !Back
                    ? "M-34 5 C-34 -11 -24 -25 -9 -29 C8 -33 25 -26 31 -13 C36 -3 43 4 48 9 Q49 14 43 16 C36 24 24 31 8 31 C-13 32 -32 24 -34 5 Z"
                    : Diagonal
                    ? "M-33 3 C-34 -11 -24 -27 -6 -29 C13 -31 28 -21 32 -5 C35 7 34 20 24 27 C10 34 -14 32 -25 23 C-32 16 -35 11 -33 3 Z"
                    : "M-35 4 C-35 -13 -22 -29 0 -31 C22 -29 35 -13 35 4 C35 21 21 32 0 32 C-21 32 -35 21 -35 4 Z";
                Fill(outline, Fur("#e8994f"));
                Clip(outline);
                Fill(outline, Gradient(-8, -32, 8, 34, Fur("#f1a85c"), Fur("#ed9850"), Fur("#dc7a3e")));
                Brush patch = Fur("#c46a37");
                if (Back) RearFace(patch);
                else if (Side) ProfileFace(patch);
                else FrontFace(patch);
                Pop();

                Grain(outline);
                DrawEars();

                Ornament(Side ? -8 : Diagonal ? -13 : 17, -25,
                    Side ? -13 : Diagonal ? -8 : 0, Side ? -31 : Diagonal ? -28 : -32, .56);
            }

            private void DrawEars()
            {
                // Floppy drop ears: the near ear hangs over the cheek, far ear peeks behind.
                const string ear = "M-14 -2 Q-16 -16 -2 -18 Q13 -16 14 -1 Q15 14 9 29 Q5 41 -4 40 Q-12 37 -11 23 Q-7 10 -14 -2 Z";
                const string inner = "M-7 -2 Q-2 -11 8 -5 Q10 8 5 21 Q1 30 -4 30 Q-8 20 -7 -2Z";
                if (Side)
                {
                    Layer(-15, -23, -.1, 1.02, 1.13);
                    Fill(ear, Gradient(-8, -16, 8, 38, Fur("#bf6a3c"), Fur("#a65731"), Fur("#b96537")));
                    Stroke(ear, Fur("#8e4d2b8c"), .85);
                    Clip(ear);
                    Fill(inner, Solid("#e7a47466"));
                    Pop();
                    Grain(ear);
                    Pop();
                }
                else if (Diagonal && !Back)
                {
                    Layer(29, -22, .2, .62, .86);
                    Fill(ear, Gradient(0, -16, 0, 38, Fur("#b66036"), Fur("#a65731")));
                    Stroke(ear, Fur("#8e4d2b8c"), .8);
                    Grain(ear);
                    Pop();
                    Layer(-25, -21, -.2, 1.02, 1.12);
                    Fill(ear, Gradient(-8, -16, 8, 38, Fur("#c6703e"), Fur("#a65731"), Fur("#b96537")));
                    Stroke(ear, Fur("#8e4d2b8c"), .85);
                    Clip(ear);
                    Fill(inner, Solid("#e7a47466"));
                    Pop();
                    Grain(ear);
                    Pop();
                }
                else
                {
                    for (int side = -1; side <= 1; side += 2)
                    {
                        Layer(side * 26, -21, side * .17, Diagonal ? .92 : 1.03, Diagonal ? 1.04 : 1.13);
                        Fill(ear, Gradient(-8, -16, 8, 38, Fur("#c26d3c"), Fur("#a65731"), Fur("#b96537")));
                        Stroke(ear, Fur("#8e4d2b8c"), .85);
                        Clip(ear);
                        Fill(inner, Solid("#e7a47466"));
                        Pop();
                        Grain(ear);
                        Pop();
                    }
                }
            }

            private void ProfileFace(Brush patch)
            {
                Fill("M1 5 Q13 1 23 5 Q34 3 43 4 Q48 9 43 16 Q35 25 20 28 Q5 30 -7 22 Q-3 12 1 5Z", Solid("#fff0d5"));
                Fill("M-33 -6 Q-22 -25 -2 -32 Q0 -22 -8 -10 Q-18 0 -27 6 Q-34 3 -33 -6Z", patch);
                Oval(15, -14, 4.8, 2.8, Fur("#b96537"), .1);
                Oval(24, 8, .8, .8, Solid("#b07a55"));
                Oval(29, 10, .8, .8, Solid("#b07a55"));
                Oval(20, 12, .7, .7, Solid("#b07a55"));
                Eye(15.5, -4, .98, 1, .08);
                Fill("M37 -4 Q43 -8 48 -2 Q50 4 45 7 Q40 7 37 2Z", Solid("#5d3a2f"));
                Oval(43.5, -4, 2, 1.4, Solid("#8e5d49"), -.2);
                if (MouthOpen > .06)
                {
                    double o = MouthOpen;
                    Stroke("M41 7 Q34 13 25 12", Solid("#6d3f31"), 1.2);
                    Oval(29, 14 + 4.5 * o, 4.5 + 3.8 * o, 1.7 + 6.4 * o, Solid("#6b352c"));
                    Oval(29, 13 + 7.5 * o, 1.8 + 2.2 * o, .5 + 2.8 * o, Solid("#e58a80"));
                    if (o > .45)
                        Fill("M24 12 L25.6 16 L27.4 12 Z M30.6 12 L32.4 16 L34 11.6 Z", Solid("#fff7e6"));
                }
                else
                {
                    Stroke("M42 7 Q35 14 27 13 Q21 17 14 14", Solid("#6d3f31"), 1.15);
                    Stroke("M18 14 Q15 17 11 15", Solid("#6d3f31"), .95);
                }
                Oval(7, 15, 4.4, 2.1, Solid("#e57c5577"), -.1);
            }

            private void RearFace(Brush patch)
            {
                Fill("M-33 -9 Q-25 -27 -6 -31 Q13 -33 29 -18 Q33 -6 30 6 Q16 -2 0 -3 Q-17 -3 -33 -9Z", patch);
                Stroke("M-20 -18 Q-8 -24 4 -23 M-14 -8 Q-2 -13 11 -12 M8 0 Q16 -4 22 -3", Fur("#ffcf8f"), 1.6);
            }

            private void FrontFace(Brush patch)
            {
                Fill(Diagonal
                    ? "M-27 5 Q-13 1 -2 5 Q4 6 6 10 Q9 3 18 3 Q31 3 38 10 Q41 18 33 26 Q20 35 3 34 Q-15 34 -26 24 Q-32 14 -27 5Z"
                    : "M-30 5 Q-16 0 -4 4 Q0 5 0 10 Q0 5 5 3 Q18 0 30 6 Q34 17 25 25 Q14 33 0 33 Q-14 33 -25 25 Q-34 17 -30 5Z",
                    Solid("#fff0d5"));
                Fill(Diagonal
                    ? "M-31 -10 Q-21 -27 -5 -31 Q14 -33 29 -17 Q32 -6 29 4 Q15 -4 5 -6 Q-10 -5 -31 -10Z"
                    : "M-31 -10 Q-19 -29 0 -32 Q19 -29 31 -10 Q18 -16 6 -13 Q0 -10 -6 -13 Q-18 -16 -31 -10Z", patch);
                Stroke(Diagonal ? "M-14 -16 Q-4 -21 3 -19 M12 -20 Q19 -21 24 -18" : "M-20 -17 Q-10 -22 0 -21 M0 -21 Q10 -22 20 -17",
                    Fur("#ffcf8f"), 1.5);
                Oval(Diagonal ? 1 : -15, -13, 4.6, 2.7, Fur("#b96537"), -.04);
                Oval(Diagonal ? 26 : 15, -13, 4.6, 2.7, Fur("#b96537"), .04);
                Oval(Diagonal ? -8 : -18, 9, 4.8, 2.3, Solid("#df775580"), .1);
                Oval(Diagonal ? 27 : 18, 9, 4.8, 2.3, Solid("#df775580"), -.1);
                Eye(Diagonal ? 2 : -14, -3, 1, 1, Diagonal ? -.06 : -.12);
                Eye(Diagonal ? 25 : 14, -3, Diagonal ? .78 : 1, 1, Diagonal ? .1 : .12);

                Layer(Diagonal ? 15 : 0, 9);
                Fill("M-6 -1 Q0 -4 6 -1 Q8 4 3 7 Q0 8 -3 7 Q-8 4 -6 -1Z", Solid("#5d3a2f"));
                Oval(-2, -2, 2, 1.2, Solid("#8e5d49"), -.15);
                if (MouthOpen > .06)
                {
                    double o = MouthOpen;
                    Stroke("M-5 6.8 Q0 8 5 6.8", Solid("#6d3f31"), 1.1);
                    Oval(0, 8.5 + 5.4 * o, 3.2 + 3.3 * o, 1.4 + 7.2 * o, Solid("#6b352c"));
                    Oval(0, 7.9 + 9.4 * o, 1.0 + 2.0 * o, .5 + 3.2 * o, Solid("#e58a80"));
                    if (o > .45)
                        Fill("M-3 8 L-1.6 10.8 L-.3 8.4 Z M3 8 L1.6 10.8 L.3 8.4 Z", Solid("#fff7e6"));
                }
                else
                {
                    Stroke("M0 7 L0 10 Q-4 14 -9 10.5 M0 10 Q4 14 9 10.5", Solid("#6d3f31"), 1.15);
                    Fill("M-2.4 11.4 Q0 13.6 2.4 11.4 Q0 15 -2.4 11.4Z", Solid("#e58a80"));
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
                    Oval(.1 + gx, .2 + gy, 6.2, 6.05,
                        Gradient(gx - 2, gy - 5, gx + 1, gy + 6, Solid("#4e4830"), Solid("#a29c53"), Solid("#eed16e")));
                    Oval(.75 + gx, -.55 + gy, 3.9, 5.75, Solid("#34251e"));
                    Stroke("M-8 -4 Q1 -11 7 -3", Solid(Coat == 3 ? "#e5cda9" : "#663623"), 1.45);
                    Stroke("M-5 5 Q.5 9 5 5", Solid("#ffdd9b"), 1.4);
                    Oval(-1.6 + gx * .8, -3.3 + gy * .8, 1.62, 1.62, Solid("#fffbea"));
                    Oval(3.2 + gx * .8, 2 + gy * .8, .66, .66, Solid("#fff7dd"));
                }
                Pop();
            }
        }
    }
}
