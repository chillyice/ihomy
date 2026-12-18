"""Apple 健康导出样本的离线导入测试。"""
from io import StringIO
import unittest

from apple_health_import import Collector, build_samples, collect, workout_payload


def record(kind, value, unit, source="Apple Watch"):
    return (f'<Record type="HKQuantityTypeIdentifier{kind}" sourceName="{source}" '
            f'unit="{unit}" startDate="2024-06-01 00:01:00 +0800" value="{value}"/>')


def parse(*parts):
    collector = Collector()
    collect(StringIO("<HealthData>" + "".join(parts) + "</HealthData>"), collector)
    return collector


class AppleHealthImportTest(unittest.TestCase):
    def test_running_daily_values(self):
        c = parse(
            record("RunningSpeed", 3, "m/s"),
            record("RunningSpeed", 12, "km/hr"),
            record("RunningSpeed", 8, "km/hr", "Garmin"),
            record("RunningSpeed", 3, "min/km"),
            record("RunningPower", 255, "W"),
            record("RunningPower", -50, "W"),
            record("RunningStrideLength", 125, "cm"),
            record("RunningGroundContactTime", 0.21, "s"),
            record("RunningVerticalOscillation", 0.084, "m"),
            record("HeartRateRecoveryOneMinute", 28, "count/min"),
            record("HeartRateRecoveryOneMinute", 25, "count"),
            record("HeartRateRecoveryOneMinute", 31, "bpm"),
            record("HeartRateRecoveryOneMinute", -3, "bpm"),
            record("StepCount", 2300, "count"),
        )
        samples, _ = build_samples(c)
        self.assertTrue(all(s["period"] == "DAY" and s["date"] == "2024-06-01" for s in samples))
        self.assertEqual({s["metric"]: s["value"] for s in samples}, {
            "RUNNING_SPEED": 11.4,
            "RUNNING_POWER": 255,
            "RUNNING_STRIDE_LENGTH": 1.25,
            "RUNNING_GROUND_CONTACT_TIME": 210,
            "RUNNING_VERTICAL_OSCILLATION": 8.4,
            "HEART_RATE_RECOVERY": 28,
            "STEPS": 2300,
        })
        self.assertEqual(workout_payload(c), [])

    def test_stand_minutes_and_hours_are_separate(self):
        c = parse(
            record("AppleStandTime", 90, "s"),
            record("AppleStandTime", 4, "min"),
            record("AppleStandTime", 5, "min", "Garmin"),
            '<ActivitySummary dateComponents="2024-06-01" appleStandHours="3"/>',
        )
        samples, _ = build_samples(c)
        self.assertEqual({s["metric"]: s["value"] for s in samples}, {"STAND_TIME_MIN": 5.5, "STAND_HOUR": 3})

    def test_running_workout_uses_actual_heart_rate(self):
        c = parse(
            '<Workout workoutActivityType="HKWorkoutActivityTypeRunning" duration="24" '
            'durationUnit="min" startDate="2024-06-01 06:00:00 +0800">',
            '<WorkoutStatistics type="HKQuantityTypeIdentifierHeartRateRecoveryOneMinute" average="31" unit="count/min"/>',
            '<WorkoutStatistics type="HKQuantityTypeIdentifierHeartRate" average="145" unit="count/min"/>',
            '<WorkoutStatistics type="HKQuantityTypeIdentifierDistanceWalkingRunning" sum="4250" unit="m"/>',
            '</Workout>',
        )
        workout, = workout_payload(c)
        self.assertEqual(workout["type"], "HKWorkoutActivityTypeRunning")
        self.assertEqual(workout["distanceKm"], 4.25)
        self.assertEqual(workout["avgHr"], 145)
        self.assertEqual(workout["durationMin"], 24)


if __name__ == "__main__":
    unittest.main()
