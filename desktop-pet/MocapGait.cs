using System;

namespace Ihomy.DesktopPet
{
    // Gait curves retargeted from a real quadruped motion-capture clip.
    // Source: ImChong/Robot_Retarget_Online public/sample_motions/dog_walk.bvh
    // (MIT; derived from Tencent-RoboticsX/lifelike-agility-and-play, MIT).
    // The clip is 195 frames at 30 fps. We sampled the steady walking footfalls
    // and averaged them in normalized gait phase: leg phases and duty factor,
    // paw lift and forward reach during swing, body bob and head nod.
    // Tables are linear samples over 0..1 (33 points for swing curves, 32 for
    // wrapped body phase). Lift is normalized so its peak is 1; body and head
    // values stay in the mocap's root-height units, positive meaning downward
    // in the 320-unit drawing.
    internal static class MocapGait
    {
        // Footfall phases relative to the left hind paw landing at phase 0.
        public const double PhaseLH = 0;
        public const double PhaseLF = .15;
        public const double PhaseRH = .45;
        public const double PhaseRF = .67;
        public const double Duty = .55;

        private static readonly double[] FrontLift = {
            0, .0914, .1827, .2741, .3718, .4774, .5831, .6887, .7746, .8581, .9416, 1, 1, 1, 1, .9702,
            .9318, .8933, .8611, .8513, .8415, .8316, .8373, .8508, .8643, .8613, .7266, .5918, .4571, .3351, .2234, .1117, 0
        };

        private static readonly double[] HindLift = {
            0, 0, 0, 0, 0, 0, .0073, .0249, .0552, .1231, .1917, .2704, .3688, .468, .5882, .6713,
            .7438, .8038, .8593, .8994, .9387, .9778, 1, .9965, .9816, .9629, .8867, .7709, .6551, .5194, .3463, .1731, 0
        };

        private static readonly double[] Reach = {
            0, -.0172, -.0344, -.0516, -.054, -.0442, -.0345, -.0191, .0238, .0698, .1175, .1719, .2339, .2961, .3593, .4252,
            .4919, .558, .6235, .687, .7497, .8122, .8667, .9154, .9628, 1.0075, 1.0276, 1.043, 1.0584, 1.0583, 1.0389, 1.0194, 1
        };

        private static readonly double[] BodyDown = {
            -.2846, -.1502, -.0182, .0629, .1307, .1375, .1401, .1005, .0931, .0794, .1167, .1838, .3044, .4933, .6931, .9383,
            1.0928, 1.2006, 1.1612, .9834, .7529, .3978, .0463, -.3353, -.6564, -.9412, -1.1479, -1.2532, -1.2858, -1.1762, -1.0452, -.8147
        };

        private static readonly double[] HeadDown = {
            .8194, .6754, .4934, .3494, .1659, .0949, .0583, .1601, .3308, .5421, .7628, .8251, .8139, .5464, .2191, -.3449,
            -.8812, -1.5017, -1.9994, -2.2697, -2.452, -2.3161, -2.0358, -1.5362, -.9171, -.2074, .5158, 1.1436, 1.6972, 1.9916, 2.1757, 2.0808
        };

        public static double Phase(bool front, bool left)
        {
            if (front) return left ? PhaseLF : PhaseRF;
            return left ? PhaseLH : PhaseRH;
        }

        public static double Lift(bool front, double u)
        {
            return Sample(front ? FrontLift : HindLift, u);
        }

        public static double ReachAt(double u)
        {
            return Sample(Reach, u);
        }

        public static double BodyAt(double phase)
        {
            return SampleCycle(BodyDown, phase);
        }

        public static double HeadAt(double phase)
        {
            return SampleCycle(HeadDown, phase);
        }

        private static double Sample(double[] table, double u)
        {
            if (u <= 0) return table[0];
            if (u >= 1) return table[table.Length - 1];
            double pos = u * (table.Length - 1);
            int index = (int)Math.Floor(pos);
            double t = pos - index;
            return table[index] + (table[index + 1] - table[index]) * t;
        }

        private static double SampleCycle(double[] table, double phase)
        {
            phase -= Math.Floor(phase);
            double pos = phase * table.Length;
            int index = (int)Math.Floor(pos);
            double t = pos - index;
            int next = (index + 1) % table.Length;
            return table[index] + (table[next] - table[index]) * t;
        }
    }
}
