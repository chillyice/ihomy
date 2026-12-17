using System;
using System.Windows;
using System.Windows.Media;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Cat
    {
        private void Walk(DrawingContext dc, Fur fur)
        {
            // Four-beat gait, driven by ground distance. Near and far legs have
            // different contact lines. The front pair follows the hind pair.
            double phase = Distance / Math.Max(1, ActualWidth * .28);
            double beat = phase * Math.PI * 2;
            double bob = 1.8 * Math.Cos(beat * 2);
            double slope = View == Heading.Away ? -.24 : View == Heading.Toward ? .21 : 0;
            dc.PushTransform(new MatrixTransform(1, slope, 0, 1, 0, -slope * 76));
            Oval(dc, 77, 141, 57, 6, Paint("#28402B1B"));
            Oval(dc, 77, 140, 42, 3.5, Paint("#25402B1B"));
            Leg(dc, fur, 50, 134, phase + .5, false, false);
            Leg(dc, fur, 109, 134, phase + .25, true, false);

            dc.PushTransform(new TranslateTransform(0, bob - 5));
            dc.PushTransform(new RotateTransform(6 * Math.Sin(Time * 2.4) + 3 * Math.Sin(beat), 39, 101));
            Draw(dc, "M42 111 C16 105 3 82 10 57 Q15 37 31 39 C48 41 45 58 32 57 C19 55 18 89 47 93 Z", fur.Body, fur.Edge, 1.6);
            Draw(dc, "M12 56 C19 34 42 37 41 49 Q41 56 33 56 Q24 55 22 66 L21 62 L18 65 Q19 60 12 56 Z", Cream);
            Draw(dc, "M9 65 Q14 63 22 69 L22 75 Q13 70 9 73 Z M11 83 L15 78 L15 81 L24 77 L28 83 Q18 85 16 92 Z M21 98 Q21 92 32 88 L38 91 Q30 97 30 104 Z", fur.Stripe);
            dc.Pop();
            Draw(dc, "M25 105 Q25 83 46 79 Q61 76 77 80 L73 77 L84 78 L82 74 Q113 63 121 97 Q128 123 106 124 L108 127 L98 125 L101 128 Q77 125 60 121 L53 125 L54 122 Q27 130 25 105 Z", fur.Body, fur.Edge, 1.6);
            Draw(dc, "M50 119 Q69 108 88 112 Q105 114 112 96 L122 104 Q124 117 108 123 L109 125 L99 123 L100 126 Q69 122 50 119", Cream);
            Draw(dc, "M38 84 Q43 80 50 80 L46 91 L45 88 L39 95 Z M55 80 L65 80 Q64 91 57 98 L58 94 L54 96 Z M69 80 L77 82 L72 96 L71 91 L68 94 Z M83 80 L91 81 L88 96 L85 92 L83 94 Z", fur.Stripe);
            Draw(dc, "M30 92 Q38 81 53 81 M55 82 L61 82 M39 101 L43 97 M43 104 L48 98 M69 104 L73 101 M72 106 L77 102", null, fur.Light, 1.5);
            dc.Pop();
            Leg(dc, fur, 42, 140, phase, false, true);
            Leg(dc, fur, 99, 140, phase + .75, true, true);
            dc.Pop();

            // The head stays upright as the spine turns. Show the outside of the
            // near ear when heading away, and both eyes when coming toward us.
            dc.PushTransform(new TranslateTransform(0, 38 * slope + bob * .65 - 5));
            dc.PushTransform(new RotateTransform(2 * Math.Sin(beat), 109, 86));
            if (Accessory == 0)
            {
                Draw(dc, "M78 80 Q93 100 123 95 L119 107 L100 113 L102 107 Q83 101 78 80 Z", Scarf, Paint("#66613C"), 1.4);
                Draw(dc, "M87 95 L90 98 M93 100 L97 102 M100 103 L104 105 M109 105 L114 104", null, Cream, 1.2);
                if (View != Heading.Away) Bell(dc, View == Heading.Side ? 118 : 113, 109);
            }
            if (View == Heading.Away) BackHead(dc, fur);
            else if (View == Heading.Toward) NearHead(dc, fur);
            else SideHead(dc, fur);
            dc.Pop();
            dc.Pop();
        }

        private static void Leg(DrawingContext dc, Fur fur, double x, double ground, double phase, bool front, bool near)
        {
            double t = phase - Math.Floor(phase);
            double lift = Math.Max(0, Math.Sin((t - .5) * 2 * Math.PI));
            double swing = t < .5 ? 11.2 - 44.8 * t : 11.2 * Math.Cos(2 * Math.PI * t);
            double height = 42 - lift * 8;
            dc.PushTransform(new TranslateTransform(x, ground - 46));
            // The wrist flexes on the return stroke and stays planted during stance.
            dc.PushTransform(new MatrixTransform(1, 0, swing / 37, height / 37, 0, 0));
            Draw(dc, front
                ? "M-9 5 Q-12 17 -6 33 Q-4 40 7 36 L8 6"
                : "M-13 2 Q-15 17 -8 23 L-7 34 Q-4 39 7 35 L7 23 Q16 12 11 3",
                near ? fur.Body : fur.Stripe, fur.Edge, 1.4);
            Draw(dc, "M-8 22 L1 25 L-7 27 Z M-7 29 L1 31 L-6 33 Z", near ? fur.Stripe : fur.Body);
            dc.Pop();
            dc.PushTransform(new TranslateTransform(swing, height));
            Draw(dc, "M-7 -4 L-4 -6 L-2 -4 L2 -7 L6 -5 Q16 -4 12 3 Q11 6 -4 5 Q-9 4 -7 -4 Z", Cream, fur.Edge, 1.3);
            Draw(dc, "M7 4 V1 M3 4 V2", null, fur.Edge, 1);
            dc.Pop();
            dc.Pop();
        }

        private void SideHead(DrawingContext dc, Fur fur)
        {
            Draw(dc, "M106 49 Q114 28 127 27 Q131 30 127 52 Z", fur.Stripe, fur.Edge, 1.4);
            Draw(dc, "M79 60 L76 32 Q76 25 83 29 L103 42 Q138 37 143 69 L152 77 Q155 84 146 88 Q143 101 121 102 Q92 102 81 91 L77 92 L79 87 L72 89 L75 82 L70 83 Q70 70 79 60 Z", fur.Body, fur.Edge, 1.6);
            Draw(dc, "M82 54 L80 33 Q91 35 100 45 L92 45 L96 49 L88 47 L90 51 Z", Pink, fur.Edge, 1.1);
            Draw(dc, "M82 57 L81 45 L85 50 L86 43 L89 49 L96 47 L101 52 Z", Cream);
            Draw(dc, "M105 43 L117 43 L108 56 L109 51 L104 55 Z M122 44 L131 49 L119 59 L122 53 L116 55 Z M72 73 L94 67 L91 71 L101 70 L72 79 Z M78 83 L99 78 L97 82 L106 81 L83 89 Z", fur.Stripe);
            Draw(dc, "M94 91 L107 92 L102 88 Q129 89 137 74 L139 76 L143 71 L151 78 Q154 84 144 87 Q140 100 119 101 Q105 100 94 91 Z", Cream);
            Draw(dc, "M104 47 L114 45 M89 64 L93 60 M93 65 L98 60 M119 62 L126 59", null, fur.Light, 1.6);
            Oval(dc, 114, 80, 8, 3.6, Paint("#66D37453"));
            Eye(dc, 129, 69, .82, 0);
            Draw(dc, "M146 75 Q149 73 154 77 L151 82 Q145 81 146 75", Nose);
            Draw(dc, "M151 81 Q151 87 141 85", null, Ink, 1.6);
            Draw(dc, "M132 83 L111 81 M133 86 L109 90 M134 89 L118 96", null, fur.Edge, 1);
            Ornament(dc, 94, 53, 109, 44, .75);
        }

        private void BackHead(DrawingContext dc, Fur fur)
        {
            Draw(dc, "M112 48 L130 26 Q136 21 135 50 Z", fur.Stripe, fur.Edge, 1.4);
            Draw(dc, "M84 55 L86 31 Q88 25 94 30 L109 41 Q138 36 144 62 L151 68 Q155 76 145 82 Q133 100 105 101 L107 105 L98 101 L97 104 Q81 100 75 87 L72 89 L74 82 L70 84 Q68 66 84 55 Z", fur.Body, fur.Edge, 1.6);
            Draw(dc, "M86 56 L88 30 L109 46 Q100 53 86 56", fur.Stripe);
            Draw(dc, "M88 51 L89 31 L104 45 Q93 37 88 51", fur.Light);
            Draw(dc, "M94 54 Q106 64 105 73 L101 68 L102 73 L85 57 Z M108 43 L119 42 L117 59 L114 54 L112 65 Z M126 45 L135 50 L125 60 L126 56 L120 59 Z M73 71 L92 72 L88 75 L97 77 L71 77 Z M77 85 L92 81 L89 85 L100 86 L82 92 Z", fur.Stripe);
            Draw(dc, "M82 61 L88 59 M88 63 L94 61 M98 76 L106 78 M101 81 L106 85 M126 65 L131 61", null, fur.Light, 1.7);
            Draw(dc, "M119 96 L133 83 L128 85 L146 68 L151 71 Q148 86 119 96 Z", Cream);
            Draw(dc, "M138 60 Q144 61 141 70 Q137 72 138 60", Ink);
            Oval(dc, 139.5, 63, 1, 1, White);
            Draw(dc, "M148 66 Q154 66 153 70 L150 73 Z", Nose);
            Draw(dc, "M138 79 L155 71 M139 81 L157 79 M138 84 L151 87", null, fur.Edge, 1.1);
            Ornament(dc, 96, 53, 113, 42, .72);
        }

        private void NearHead(DrawingContext dc, Fur fur)
        {
            Draw(dc, "M79 61 L76 34 Q75 27 82 30 L103 42 Q115 39 125 43 L139 30 Q143 28 144 34 L143 61 Q151 71 151 81 L153 85 L150 84 Q145 102 121 103 L124 106 L112 103 L114 106 Q84 104 77 89 L72 90 L75 84 L70 86 L73 78 L70 80 Q71 68 79 61 Z", fur.Body, fur.Edge, 1.5);
            Draw(dc, "M82 54 L80 34 L98 45 L88 47 Z M130 46 L141 34 L140 55 Z", Pink, fur.Edge, 1.2);
            Draw(dc, "M82 55 L83 44 L86 50 L88 43 L91 48 L98 45 L97 50 Z M140 54 L137 44 L136 48 L132 45 Z", Cream);
            Draw(dc, "M101 43 L110 42 L115 59 L111 55 L112 59 Z M114 42 L124 44 L123 61 L119 56 L119 60 Z M128 47 L135 52 L129 61 Z M72 71 L89 72 L87 75 L95 76 L72 77 Z M75 82 L92 80 L90 83 L98 84 L79 89 Z", fur.Stripe);
            Draw(dc, "M88 91 L101 92 L98 88 Q117 90 121 76 L124 78 L125 66 L130 77 L131 74 Q138 89 149 85 Q145 101 119 102 L120 104 L111 101 L112 104 Q92 100 88 91 Z", Cream);
            Eye(dc, 108, 72, .87, 0);
            Eye(dc, 140, 71, .72, 0);
            Oval(dc, 99, 83, 7, 3, Paint("#6AD37453"));
            Draw(dc, "M124 81 Q128 79 132 81 Q132 84 129 85 Q124 84 124 81", Nose);
            Draw(dc, "M129 85 L129 87 Q125 92 121 88 M129 87 Q133 91 136 87", null, Ink, 1.5);
            Draw(dc, "M111 85 L87 83 M110 88 L90 93 M144 84 L156 81 M144 87 L155 90", null, fur.Edge, 1.1);
            Ornament(dc, 91, 53, 114, 43, .76);
        }
    }
}
