using System;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Dog
    {
        private sealed partial class Pose
        {
            // Morning stretch seen from the side: front paws out, chest down, rump up.
            private void Stretch()
            {
                double env = Smooth(Clamp01(ActionT / .26)) * (1 - Smooth(Clamp01((ActionT - .74) / .26)));
                double sway = Math.Sin(Time * 3.4) * .05 * env;

                Oval(164, 248, 102, 12.5, Solid("#6b3a1a14"));
                Oval(176, 248, 68, 8, Solid("#6b3a1a22"));

                Layer(0, 1.5 * env, 0);
                RotateAbout(242, 241, -.06 + .085 * env);

                // Tail stands up from the rump and sways a little.
                Layer(92, 174, -.1 + .16 * env + sway);
                const string tail = "M-9 2 C-27 -10 -31 -30 -22 -48 C-14 -62 2 -66 10 -56 C17 -48 9 -41 2 -44 C-6 -48 -11 -36 -8 -24 C-6 -13 3 -7 10 0 Z";
                Fill(tail, Gradient(-24, -22, 6, -66, Fur("#f3ad60"), Fur("#e58944"), Fur("#e8994f")));
                Stroke(tail, Fur("#c6753f5c"), .8);
                Clip(tail);
                Fill("M-26 -45 Q-14 -66 13 -58 L12 -88 L-32 -88 Z", Solid("#fff0d5"));
                Fill("M-24 -33 Q-12 -42 1 -34 L3 -24 Q-11 -31 -23 -25 Z M-20 -15 Q-10 -22 2 -18 L5 -8 Q-8 -13 -19 -8Z", Fur("#be6436"));
                Pop();
                Grain(tail);
                Pop();

                // Far front leg first, then the near one reaching forward.
                Layer(6, 3, 0, 1, .95);
                StretchLeg();
                Pop();
                StretchLeg();

                // Far hind paw and near hind paw planted under the rump.
                Layer(128, 241, .04);
                RestingToes();
                Pop();

                const string body = "M74 212 C68 182 82 152 110 144 C146 134 182 158 208 188 C224 206 220 228 200 232 C164 238 126 240 100 240 C82 240 70 230 74 212 Z";
                Fill(body, Mantle);
                Clip(body);
                Fill("M146 222 Q176 214 206 214 Q212 226 196 230 Q164 235 140 234 Z", Solid("#fff0d5"));
                Fill("M104 170 Q108 153 127 145 Q140 147 142 160 Q131 162 126 178 Q118 184 109 182 Z M148 184 Q152 164 172 159 Q186 161 188 175 Q173 176 166 195 Q157 201 150 199 Z M188 212 Q192 198 207 190 Q217 193 217 205 Q204 207 199 219 Z",
                    Fur("#c86932ce"));
                Pop();
                Grain(body);
                Layer(104, 238, -.03);
                RestingToes();
                Pop();

                Bell(206, 221, .8);
                Layer(236 + 1.5 * env, 186 - 2.5 * env, .22 + .12 * env, 1.05, 1.05);
                DrawFace();
                Pop();

                Pop();
                Pop();
            }

            private void StretchLeg()
            {
                Layer(188, 210, 0);
                const string leg = "M-8 -10 C8 -16 26 -8 42 8 C54 20 62 28 56 35 C48 42 28 38 12 28 C-2 20 -14 6 -8 -10 Z";
                Fill(leg, Gradient(0, -10, 30, 34, Fur("#f5b765"), Fur("#f3a558"), Fur("#e38c47")));
                Clip(leg);
                Fill("M32 2 Q50 14 62 32 L66 46 L28 44 Z", Solid("#fff0d5"));
                Fill("M2 -10 Q10 -16 22 -10 L20 -3 Q10 -8 0 -3 Z M12 2 Q22 -4 30 2 L28 8 Q18 2 10 8 Z", Fur("#c86a32ad"));
                Pop();
                Grain(leg);
                Layer(48, 29, .3);
                RestingToes();
                Pop();
                Pop();
            }
        }
    }
}
