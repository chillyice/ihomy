import Foundation
import HealthKit

/// 只负责读取。由调用方在用户主动启用时申请权限，后台同步绝不弹授权框。
final class IhomyHealthReader {
    static let shared = IhomyHealthReader()
    let store = HKHealthStore()

    struct Result {
        let timezone: String
        var samples: [[String: Any]] = []
        var sleep: [[String: Any]] = []
        var workouts: [[String: Any]] = []
        var failedCount = 0
        var skippedCount = 0

        var count: Int { samples.count + sleep.count + workouts.count }
        var metricCount: Int {
            Set(samples.compactMap { $0["metric"] as? String }).count
                + (sleep.isEmpty ? 0 : 1) + (workouts.isEmpty ? 0 : 1)
        }

        fileprivate mutating func record(_ error: Error) {
            // HealthKit 读权限被拒时也可能返回空集，不能据此推断授权状态。
            if let error = error as? HKError, error.code == .errorNoData { return }
            failedCount += 1
        }

        fileprivate mutating func daily(_ metric: String, _ date: String, _ value: Double) {
            guard value.isFinite else { skippedCount += 1; return }
            samples.append(["metric": metric, "period": "DAY", "date": date, "value": value,
                            "source": "APPLE", "sourceApp": "APPLE_HEALTH"])
        }
    }

    private enum Period { case day, point, heart }
    private struct Metric {
        let code: String
        let type: HKQuantityType
        let unit: HKUnit
        let period: Period
        let scale: Double

        init(_ code: String, _ id: HKQuantityTypeIdentifier, _ unit: HKUnit,
             _ period: Period = .day, scale: Double = 1) {
            self.code = code
            self.type = HKQuantityType(id)
            self.unit = unit
            self.period = period
            self.scale = scale
        }
    }

    private static let bpm = HKUnit.count().unitDivided(by: .minute())
    private static let km = HKUnit.meterUnit(with: .kilo)
    private static let metrics: [Metric] = {
        let kg = HKUnit.gramUnit(with: .kilo)
        let cm = HKUnit.meterUnit(with: .centi)
        let speed = km.unitDivided(by: .hour())
        let ms = HKUnit.secondUnit(with: .milli)
        let glucose = HKUnit.moleUnit(with: .milli, molarMass: HKUnitMolarMassBloodGlucose)
            .unitDivided(by: .liter())
        let vo2 = HKUnit.literUnit(with: .milli).unitDivided(by: kg).unitDivided(by: .minute())
        var list: [Metric] = [
            Metric("STEPS", .stepCount, .count()),
            Metric("DISTANCE", .distanceWalkingRunning, km),
            Metric("ACTIVE_ENERGY", .activeEnergyBurned, .kilocalorie()),
            // 基础消耗仅用于计算 TOTAL_ENERGY，不能作为独立指标上传。
            Metric("BASAL_ENERGY", .basalEnergyBurned, .kilocalorie()),
            Metric("FLIGHTS", .flightsClimbed, .count()),
            Metric("EXERCISE_MIN", .appleExerciseTime, .minute()),
            Metric("STAND_TIME_MIN", .appleStandTime, .minute()),
            Metric("HEART_RATE", .heartRate, bpm, .heart),
            Metric("RESTING_HR", .restingHeartRate, bpm),
            Metric("HRV", .heartRateVariabilitySDNN, ms),
            Metric("SPO2", .oxygenSaturation, .percent(), .point, scale: 100),
            Metric("RESP_RATE", .respiratoryRate, bpm),
            Metric("BODY_TEMP", .bodyTemperature, .degreeCelsius(), .point),
            Metric("BASAL_TEMP", .basalBodyTemperature, .degreeCelsius()),
            Metric("BLOOD_GLUCOSE", .bloodGlucose, glucose, .point),
            Metric("BP_SYSTOLIC", .bloodPressureSystolic, .millimeterOfMercury(), .point),
            Metric("BP_DIASTOLIC", .bloodPressureDiastolic, .millimeterOfMercury(), .point),
            Metric("WEIGHT", .bodyMass, kg, .point),
            Metric("BODY_FAT", .bodyFatPercentage, .percent(), .point, scale: 100),
            Metric("BMI", .bodyMassIndex, .count(), .point),
            Metric("HEIGHT", .height, cm, .point),
            Metric("WAIST", .waistCircumference, cm, .point),
            Metric("WALKING_SPEED", .walkingSpeed, speed),
            Metric("WALKING_STEP_LENGTH", .walkingStepLength, cm),
            Metric("WALKING_DOUBLE_SUPPORT", .walkingDoubleSupportPercentage, .percent(), scale: 100),
            Metric("WALKING_ASYMMETRY", .walkingAsymmetryPercentage, .percent(), scale: 100),
            Metric("WALKING_STEADINESS", .appleWalkingSteadiness, .percent(), scale: 100),
            Metric("HEADPHONE_AUDIO", .headphoneAudioExposure, .decibelAWeightedSoundPressureLevel()),
            Metric("AMBIENT_AUDIO", .environmentalAudioExposure, .decibelAWeightedSoundPressureLevel()),
            Metric("VO2MAX", .vo2Max, vo2)
        ]
        if #available(iOS 16.0, *) {
            list += [
                Metric("HEART_RATE_RECOVERY", .heartRateRecoveryOneMinute, .count()),
                Metric("RUNNING_SPEED", .runningSpeed, speed),
                Metric("RUNNING_POWER", .runningPower, .watt()),
                Metric("RUNNING_STRIDE_LENGTH", .runningStrideLength, .meter()),
                Metric("RUNNING_GROUND_CONTACT_TIME", .runningGroundContactTime, ms),
                Metric("RUNNING_VERTICAL_OSCILLATION", .runningVerticalOscillation, cm)
            ]
        }
        return list
    }()

    private static let stand = HKCategoryType(.appleStandHour)
    private static let mindful = HKCategoryType(.mindfulSession)
    private static let sleep = HKCategoryType(.sleepAnalysis)
    private static let workout = HKObjectType.workoutType()

    var readTypes: Set<HKObjectType> {
        var types: Set<HKObjectType> = [Self.stand, Self.mindful, Self.sleep, Self.workout]
        for metric in Self.metrics { types.insert(metric.type) }
        return types
    }

    func requestAuthorization() async throws {
        try await store.requestAuthorization(toShare: [], read: readTypes)
    }

    /// 每次读取固定一个时间窗，日统计按设备本地自然日分桶。时间戳自带偏移。
    private struct Window {
        let start: Date
        let end: Date
        let calendar: Calendar
        let timezone: String
        let day = DateFormatter()
        let stamp = DateFormatter()

        init(days: Int) {
            var local = Calendar(identifier: .gregorian)
            local.timeZone = .current
            calendar = local
            let now = Date()
            end = now
            let today = local.startOfDay(for: now)
            start = local.date(byAdding: .day, value: 1 - min(7, max(1, days)), to: today) ?? today
            let offset = local.timeZone.secondsFromGMT(for: now)
            timezone = String(format: "%@%02d:%02d", offset < 0 ? "-" : "+", abs(offset) / 3600, abs(offset) / 60 % 60)
            for formatter in [day, stamp] {
                formatter.locale = Locale(identifier: "en_US_POSIX")
                formatter.calendar = local
            }
            day.timeZone = local.timeZone
            day.dateFormat = "yyyy-MM-dd"
            // 服务端整批睡眠仅用一个 offset。用同一固定偏移表示绝对时刻，避免夏令时重复小时。
            stamp.timeZone = TimeZone(secondsFromGMT: offset)
            stamp.dateFormat = "yyyy-MM-dd'T'HH:mm:ssxxx"
        }
    }

    func read(days: Int) async throws -> Result {
        let window = Window(days: days)
        var result = Result(timezone: window.timezone)
        var active: [String: Double] = [:]
        var basal: [String: Double] = [:]

        for metric in Self.metrics {
            try Task.checkCancellation()
            // 不兼容的 doubleValue(for:) 会抛出 Objective-C 异常，转换前必须检查。
            guard metric.type.is(compatibleWith: metric.unit) else { result.failedCount += 1; continue }
            do {
                switch metric.period {
                case .day:
                    let stats = try await dailyStatistics(metric.type, window)
                    for stat in stats where stat.startDate >= window.start && stat.startDate < window.end {
                        let amount = metric.type.aggregationStyle == .cumulative ? stat.sumQuantity() : stat.averageQuantity()
                        guard let amount else { continue }
                        let value = amount.doubleValue(for: metric.unit) * metric.scale
                        let date = window.day.string(from: stat.startDate)
                        if metric.code == "BASAL_ENERGY" { basal[date] = value; continue }
                        if metric.code == "ACTIVE_ENERGY" { active[date] = value }
                        result.daily(metric.code, date, value)
                    }
                case .point:
                    let points = try await samples(metric.type, window)
                    var seen: Set<String> = []
                    for case let point as HKQuantitySample in points {
                        let value = point.quantity.doubleValue(for: metric.unit) * metric.scale
                        guard value.isFinite else { result.skippedCount += 1; continue }
                        let at = window.stamp.string(from: point.startDate)
                        guard seen.insert(at).inserted else { continue }
                        result.samples.append(["metric": metric.code, "period": "POINT", "at": at, "value": value,
                                               "source": "APPLE", "sourceApp": "APPLE_HEALTH"])
                    }
                case .heart:
                    let points = try await samples(metric.type, window)
                    collectHeart(points, window, &result)
                }
            } catch { result.record(error) }
        }
        for date in active.keys.sorted() {
            if let a = active[date], let b = basal[date] { result.daily("TOTAL_ENERGY", date, a + b) }
        }

        for type in [Self.stand, Self.mindful, Self.sleep] {
            try Task.checkCancellation()
            do {
                let rows = try await samples(type, window, includePreviousNight: type == Self.sleep)
                let intervals = rows.compactMap { $0 as? HKCategorySample }
                switch type {
                case Self.stand: collectStand(intervals, window, &result)
                case Self.mindful: collectMindful(intervals, window, &result)
                default: collectSleep(intervals, window, &result)
                }
            } catch { result.record(error) }
        }
        try Task.checkCancellation()
        do {
            let workouts = try await samples(Self.workout, window)
            await collectWorkouts(workouts, window, &result)
        } catch { result.record(error) }
        try Task.checkCancellation()
        return result
    }

    // HealthKit 先按来源优先级合并手表和手机，再统计每日的累计量或平均值。
    private func dailyStatistics(_ type: HKQuantityType, _ window: Window) async throws -> [HKStatistics] {
        let predicate = HKQuery.predicateForSamples(withStart: window.start, end: window.end, options: .strictEndDate)
        let options: HKStatisticsOptions = type.aggregationStyle == .cumulative ? .cumulativeSum : .discreteAverage
        return try await withCheckedThrowingContinuation { continuation in
            let query = HKStatisticsCollectionQuery(quantityType: type, quantitySamplePredicate: predicate,
                                                    options: options, anchorDate: window.start,
                                                    intervalComponents: DateComponents(day: 1))
            query.initialResultsHandler = { _, collection, error in
                if let error { continuation.resume(throwing: error) }
                else { continuation.resume(returning: collection?.statistics() ?? []) }
            }
            store.execute(query)
        }
    }

    private func samples(_ type: HKSampleType, _ window: Window, includePreviousNight: Bool = false) async throws -> [HKSample] {
        let start = includePreviousNight ? window.start.addingTimeInterval(-12 * 3600) : window.start
        let options: HKQueryOptions = type == Self.mindful ? .strictEndDate : [.strictStartDate, .strictEndDate]
        let predicate = HKQuery.predicateForSamples(withStart: start, end: window.end, options: options)
        let sort = NSSortDescriptor(key: HKSampleSortIdentifierStartDate, ascending: true)
        return try await withCheckedThrowingContinuation { continuation in
            let query = HKSampleQuery(sampleType: type, predicate: predicate,
                                      limit: HKObjectQueryNoLimit, sortDescriptors: [sort]) { _, rows, error in
                if let error { continuation.resume(throwing: error) }
                else { continuation.resume(returning: rows ?? []) }
            }
            store.execute(query)
        }
    }

    private struct HeartBucket {
        var count = 0
        var total = 0.0
        var low = Double.infinity
        var high = 0.0
    }

    /// 与历史导入器一致，每小时只采用采样数最多的来源；当前小时的结束时间不能超前。
    private func collectHeart(_ rows: [HKSample], _ window: Window, _ result: inout Result) {
        var hours: [Date: [String: HeartBucket]] = [:]
        for case let row as HKQuantitySample in rows {
            guard let hour = window.calendar.dateInterval(of: .hour, for: row.startDate)?.start else { continue }
            let source = row.sourceRevision.source.bundleIdentifier
            let series = row as? HKDiscreteQuantitySample
            let avg = (series?.averageQuantity ?? row.quantity).doubleValue(for: Self.bpm)
            let low = series?.minimumQuantity.doubleValue(for: Self.bpm) ?? avg
            let high = series?.maximumQuantity.doubleValue(for: Self.bpm) ?? avg
            guard avg.isFinite, low.isFinite, high.isFinite, row.count > 0 else { result.skippedCount += 1; continue }
            var bucket = hours[hour]?[source] ?? HeartBucket()
            bucket.count += row.count
            bucket.total += avg * Double(row.count)
            bucket.low = min(bucket.low, low)
            bucket.high = max(bucket.high, high)
            hours[hour, default: [:]][source] = bucket
        }
        for hour in hours.keys.sorted() {
            guard let bucket = hours[hour]?.max(by: {
                $0.value.count == $1.value.count ? $0.key > $1.key : $0.value.count < $1.value.count
            })?.value else { continue }
            let end = min(hour.addingTimeInterval(3600), window.end)
            guard end.timeIntervalSince(hour) >= 1 else { continue }
            result.samples.append([
                "metric": "HEART_RATE", "period": "POINT", "start": window.stamp.string(from: hour),
                "end": window.stamp.string(from: end), "avg": bucket.total / Double(bucket.count),
                "min": bucket.low, "max": bucket.high, "count": bucket.count,
                "source": "APPLE", "sourceApp": "APPLE_HEALTH"
            ])
        }
    }

    private func collectStand(_ rows: [HKCategorySample], _ window: Window, _ result: inout Result) {
        var hours: [String: Set<Int>] = [:]
        for row in rows where row.value == HKCategoryValueAppleStandHour.stood.rawValue {
            let date = window.day.string(from: row.startDate)
            hours[date, default: []].insert(window.calendar.component(.hour, from: row.startDate))
        }
        for (date, stood) in hours { result.daily("STAND_HOUR", date, Double(stood.count)) }
    }

    // 同一时段被多个正念应用写入时只累计一次，跨日时按实际重叠时长分配。
    private func collectMindful(_ rows: [HKCategorySample], _ window: Window, _ result: inout Result) {
        var cursor = window.start
        var minutes: [String: Double] = [:]
        for row in rows {
            cursor = max(cursor, row.startDate)
            while cursor < row.endDate, let day = window.calendar.dateInterval(of: .day, for: cursor) {
                let end = min(day.end, row.endDate)
                guard end > cursor else { break }
                minutes[window.day.string(from: cursor), default: 0] += end.timeIntervalSince(cursor) / 60
                cursor = end
            }
        }
        for (date, value) in minutes { result.daily("MINDFUL_MIN", date, value) }
    }

    private func stage(_ value: Int) -> String {
        if value == HKCategoryValueSleepAnalysis.inBed.rawValue { return "INBED" }
        if value == HKCategoryValueSleepAnalysis.awake.rawValue { return "AWAKE" }
        if #available(iOS 16.0, *) {
            switch HKCategoryValueSleepAnalysis(rawValue: value) {
            case .asleepCore: return "LIGHT"
            case .asleepDeep: return "DEEP"
            case .asleepREM: return "REM"
            default: break
            }
        }
        return "UNKNOWN"
    }

    /// 睡眠在服务端按来源整窗重算。带入前一晚连续分期，避免午夜切掉整场的前半段。
    private func collectSleep(_ rows: [HKCategorySample], _ window: Window, _ result: inout Result) {
        let groups = Dictionary(grouping: rows) { row -> String in
            let bundle = row.sourceRevision.source.bundleIdentifier
            return bundle.hasPrefix("com.apple.") || bundle.isEmpty ? "APPLE_HEALTH" : String(bundle.prefix(120))
        }
        for (source, intervals) in groups {
            var first = 0
            var latest = Date.distantPast
            var seen: Set<String> = []
            for (index, interval) in intervals.enumerated() {
                if interval.startDate.timeIntervalSince(latest) >= 31 * 60 { first = index }
                latest = max(latest, interval.endDate)
                guard latest > window.start else { continue }
                for row in intervals[first...] {
                    let start = window.stamp.string(from: row.startDate)
                    let end = window.stamp.string(from: row.endDate)
                    guard end > start else { result.skippedCount += 1; continue }
                    let name = stage(row.value)
                    guard seen.insert(start + end + name).inserted else { continue }
                    result.sleep.append(["start": start, "end": end, "stage": name,
                                         "source": source == "APPLE_HEALTH" ? "APPLE" : "OTHER", "sourceApp": source])
                }
                break
            }
        }
        result.sleep.sort { a, b in
            let left = a["start"] as? String ?? ""
            let right = b["start"] as? String ?? ""
            if left != right { return left < right }
            return (a["end"] as? String ?? "") < (b["end"] as? String ?? "")
        }
    }

    private func workoutType(_ type: HKWorkoutActivityType) -> String {
        switch type {
        case .walking: return "WALKING"
        case .running: return "RUNNING"
        case .cycling: return "CYCLING"
        case .hiking, .climbing: return "HIKING"
        case .swimming: return "SWIMMING"
        case .badminton: return "BADMINTON"
        case .basketball: return "BASKETBALL"
        case .soccer, .americanFootball, .australianFootball: return "FOOTBALL"
        case .traditionalStrengthTraining, .functionalStrengthTraining, .coreTraining: return "STRENGTH"
        case .yoga: return "YOGA"
        case .mixedCardio, .crossTraining, .rowing, .elliptical, .highIntensityIntervalTraining: return "CARDIO"
        case .mindAndBody, .taiChi, .pilates: return "MIND_BODY"
        default: return "OTHER"
        }
    }

    private func runningSteps(_ workout: HKWorkout) async throws -> HKQuantity? {
        let type = HKQuantityType(.stepCount)
        if #available(iOS 16.0, *), let steps = workout.statistics(for: type)?.sumQuantity() { return steps }
        // 某些训练未关联步数样本。仍只统计跑步时间段内的步数，不能用当天步数代替。
        let predicate = HKQuery.predicateForSamples(withStart: workout.startDate, end: workout.endDate,
                                                    options: [.strictStartDate, .strictEndDate])
        return try await withCheckedThrowingContinuation { continuation in
            let query = HKStatisticsQuery(quantityType: type, quantitySamplePredicate: predicate,
                                          options: .cumulativeSum) { _, stats, error in
                if let error { continuation.resume(throwing: error) }
                else { continuation.resume(returning: stats?.sumQuantity()) }
            }
            store.execute(query)
        }
    }

    private func collectWorkouts(_ rows: [HKSample], _ window: Window, _ result: inout Result) async {
        var seen: Set<String> = []
        var runs: [String: (steps: Double, minutes: Double)] = [:]
        for case let workout as HKWorkout in rows {
            if Task.isCancelled { return }
            let start = window.stamp.string(from: workout.startDate)
            let end = window.stamp.string(from: workout.endDate)
            let minutes = workout.duration / 60
            guard start < end, minutes > 0, minutes <= 1440 else { result.skippedCount += 1; continue }
            guard seen.insert(start).inserted else { continue }
            var row: [String: Any] = [
                "type": workoutType(workout.workoutActivityType), "start": start, "end": end,
                "durationMin": minutes, "source": "APPLE", "sourceApp": "APPLE_HEALTH"
            ]
            if let km = workout.totalDistance?.doubleValue(for: Self.km), km.isFinite { row["distanceKm"] = km }
            if let kcal = workout.totalEnergyBurned?.doubleValue(for: .kilocalorie()), kcal.isFinite {
                row["energyKcal"] = kcal
            }
            if #available(iOS 16.0, *),
               let hr = workout.statistics(for: HKQuantityType(.heartRate))?.averageQuantity()?.doubleValue(for: Self.bpm),
               (20...250).contains(hr) {
                row["avgHr"] = hr
            }
            result.workouts.append(row)

            // HealthKit 无独立跑步步频类型，按有步数的训练有效时长加权，未授权或无数据时跳过。
            guard workout.workoutActivityType == .running else { continue }
            do {
                guard let steps = try await runningSteps(workout)?.doubleValue(for: .count()),
                      steps > 0, steps / minutes <= 400 else { continue }
                let date = window.day.string(from: workout.startDate)
                let previous = runs[date] ?? (steps: 0, minutes: 0)
                runs[date] = (previous.steps + steps, previous.minutes + minutes)
            } catch { result.record(error) }
        }
        for (date, run) in runs { result.daily("RUNNING_CADENCE", date, run.steps / run.minutes) }
    }
}
