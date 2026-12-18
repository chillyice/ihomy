using System;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Dog
    {
        private sealed partial class Pose
        {
            // Curled up on the floor with the tail wrapped around the paws.
            private void Lie()
            {
                double breath = Math.Sin(Time * 1.7);
                double dream = Math.Pow(Math.Max(0, Math.Sin(Time * 1.15 - .4)), 14);

                Oval(160, 250, 96, 12.5, Solid("#6b3a1a14"));
                Oval(168, 251, 64, 8, Solid("#6b3a1a22"));

                ScaleAbout(160, 251, 1 + .012 * breath, 1 + .024 * breath);

                const string body = "M68 236 C58 208 78 175 120 167 C150 158 196 160 226 172 C256 184 268 210 258 230 C250 247 222 252 186 251 C150 252 116 254 94 250 C78 248 70 244 68 236 Z";
                Fill(body, Gradient(100, 166, 196, 246, Fur("#ef9848"), Fur("#f4ac5a"), Fur("#f7b76b"), Fur("#e99a4a")));
                Stroke(body, Fur("#c6753f5c"), .8);
                Clip(body);
                Fill("M104 182 Q112 171 130 168 Q144 170 148 181 Q130 184 120 194 Q108 200 101 196 Z M157 164 Q177 161 193 169 Q203 179 195 190 Q179 183 165 185 Q154 180 157 164 Z M79 224 Q83 206 100 195 Q112 198 110 212 Q96 218 90 233 Z",
                    Fur("#c86932ce"));
                Fill("M210 192 Q236 192 250 206 Q258 222 246 236 Q224 246 204 240 Z", Fur("#e99a4a"));
                Pop();
                Grain(body);

                // Haunch and tucked hind paw.
                Layer(118, 218, .02);
                const string haunch = "M-34 8 C-34 -16 -14 -28 10 -24 C32 -20 44 -2 38 16 C32 32 -8 36 -28 26 C-36 22 -36 14 -34 8 Z";
                Fill(haunch, Gradient(0, -22, 0, 32, Fur("#e99a4a"), Fur("#ef9f50"), Fur("#dc7f3f")));
                Clip(haunch);
                Fill("M2 -22 Q15 -17 25 -8 Q28 3 18 9 Q7 3 0 -4 Q-2 -15 2 -22Z M8 9 Q18 8 25 14 Q20 22 8 20Z", Fur("#be6436"));
                Pop();
                Grain(haunch);
                Pop();
                Layer(118, 244, -.04);
                RestingToes();
                Pop();

                // Tail wraps along the front edge of the body.
                Layer(0, -1.2 * dream, 0, 1, 1);
                const string tail = "M74 228 C62 242 74 258 104 258 C144 259 186 256 222 254 C238 253 246 244 238 236 C232 230 222 232 214 236 C182 244 140 244 108 244 C94 244 88 238 92 228 Z";
                Fill(tail, Gradient(80, 246, 236, 240, Fur("#f3ad60"), Fur("#e58944"), Fur("#e8994f")));
                Stroke(tail, Fur("#c6753f5c"), .8);
                Clip(tail);
                Fill("M206 250 Q220 240 232 234 L250 230 L252 262 L206 262 Z", Solid("#fff0d5"));
                Fill("M114 238 Q128 240 137 244 Q139 252 132 258 Q122 257 114 254 Z M164 240 Q180 241 191 247 Q192 254 184 259 Q172 258 164 254 Z",
                    Fur("#be6436"));
                Pop();
                Grain(tail);
                Pop();

                // Front paws tucked under the chin.
                Layer(222, 240, .06);
                RestingToes();
                Pop();
                Layer(204, 243, -.06);
                RestingToes();
                Pop();

                double tilt = -.09 + .035 * dream;
                Bell(198, 230 + 1.2 * breath, .72);
                Layer(212 + .8 * dream, 198 + .8 * breath, tilt, 1.03, 1.03);
                DrawFace();
                Pop();

                Pop();
                SleepMarks(236, 172);
            }

            private void SleepMarks(double baseX, double baseY)
            {
                for (int i = 0; i < 2; i++)
                {
                    double phase = (Time * .42 + .5 * i) % 1;
                    double size = Math.Min(1, Math.Sin(phase * Math.PI) * 3) * (.8 + .65 * phase);
                    if (size < .05) continue;
                    Layer(baseX + phase * 22 + i * 5, baseY - phase * 44, -.12, size, size);
                    Stroke("M0 0 H10 L0 11 H10", Solid("#694334"), 5);
                    Stroke("M0 0 H10 L0 11 H10", Solid("#fff0d5"), 2.6);
                    Pop();
                }
            }
        }
    }
}
