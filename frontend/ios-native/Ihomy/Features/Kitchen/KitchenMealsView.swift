import SwiftUI

private struct MenuDish: Decodable, Identifiable {
    let id: Int64
    let step: Int
    let done: Bool
    let prepared: [Int]?
    let recipe: KitchenRecipeDetail
}
private struct MenuAlarm: Decodable {
    let id: String
    let dishId: Int64
    let step: Int
    let end: Int64
    let left: Int
    let label: String
    let interval, repeats: Int
}
private struct MealSession: Decodable {
    let primaryDevice: String
    let activeDish: Int64?
    let day, slot, status: String
    let revision: Int64
    let dishes: [MenuDish]
    let alarms: [MenuAlarm]
}
private struct MealAdvance: Codable {
    let familyId: Int64
    let day, slot: String
    let dishId: Int64
    let expectedStep, step, owner: Int
    let end: Int64
    let left: Int
    let device: String
    let revision: Int64
    let prepared: [Int]
}

struct KitchenMealsView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var phase
    @State private var meal: MealSession?
    @Binding var planner: Bool
    @State private var following = false
    @State private var spoken = false
    @State private var selected: Int64?
    @State private var slot = "DINNER"
    private var device: String { KitchenMealAlerts.device }
    @State private var warning = false
    @State private var problem = false
    @State private var previous: Task<Void, Never>?
    @State private var refresh = UUID()
    private var options: [MenuDish] {
        (meal?.dishes ?? []).filter { !$0.done && $0.recipe.stepList.contains(where: \.hasContent) }
    }
    var body: some View {
        VStack(spacing: 10) {
            HStack(spacing: 6) {
                Text("今日").font(.subheadline)
                Picker("餐次", selection: $slot) {
                    Text("早餐").tag("BREAKFAST")
                    Text("午餐").tag("LUNCH")
                    Text("晚餐").tag("DINNER")
                    Text("加餐").tag("SNACK")
                }
                .pickerStyle(.menu)
                .frame(minHeight: 44)
                Spacer(minLength: 4)
                Button { refresh = UUID() } label: {
                    Label(problem ? "重试" : "刷新", systemImage: "arrow.clockwise")
                        .font(.subheadline).frame(minHeight: 44)
                }
                .accessibilityLabel("刷新今日菜单")
            }
            .padding(.horizontal, 8)
            if warning { Text("请检查系统通知权限或减少重复提醒") }
            if let primary = meal?.primaryDevice, !primary.isEmpty && primary != device {
                Text("提醒由其他设备接收")
            }
            if problem { Text("同步中断，进度已存本机") }
            if options.count > 1 { Text("语音切菜说“小厨，切换到”加菜名").font(.footnote) }
            ForEach(options.sorted { $0.id == meal?.activeDish && $1.id != meal?.activeDish }) { d in
                Button {
                    selected = d.id
                    spoken = false
                    following = true
                } label: {
                    Text("\(d.recipe.name) · 第\(d.step + 1)步").frame(maxWidth: .infinity, minHeight: 44)
                }.buttonStyle(.bordered)
            }
        }
        .sheet(isPresented: $planner, onDismiss: { refresh = UUID() }) {
            NavigationStack {
                WebModuleView(path: "/kitchen/meal", title: "安排一餐")
                    .toolbar { Button("完成") { planner = false } }
            }
        }
        .task(id: slot + refresh.uuidString) {
            await previous?.value
            guard !Task.isCancelled else { return }
            meal = nil
            problem = false
            let format = DateFormatter()
            format.locale = Locale(identifier: "en_US_POSIX")
            format.dateFormat = "yyyy-MM-dd"
            do {
                let scope = KitchenDishTasks.scope(env)
                var fresh: MealSession = try await env.api.get("/kitchen/meals", query: [
                    URLQueryItem(name: "day", value: format.string(from: Date())),
                    URLQueryItem(name: "slot", value: slot)
                ])
                guard !Task.isCancelled, scope == KitchenDishTasks.scope(env) else { return }
                let key = cacheKey(fresh)
                if let data = UserDefaults.standard.data(forKey: key),
                   let pending = try? JSONDecoder().decode(MealAdvance.self, from: data) {
                    if pending.revision == fresh.revision {
                        fresh = try await env.api.post("/kitchen/meals/step", body: pending)
                    } else { problem = true }
                    UserDefaults.standard.removeObject(forKey: key)
                }
                if !Task.isCancelled && scope == KitchenDishTasks.scope(env) { await bind(fresh) }
            } catch { if !Task.isCancelled { problem = true } }
        }
        .task(id: "\(slot)-\(phase == .active)-\(following)-\(planner)") {
            guard phase == .active, !following, !planner else { return }
            let scope = KitchenDishTasks.scope(env)
            while !Task.isCancelled {
                guard let current = meal, !problem, current.status != "DONE" else {
                    try? await Task.sleep(for: .seconds(8))
                    continue
                }
                do {
                    let fresh: MealSession = try await env.api.get("/kitchen/meals", query: [
                        URLQueryItem(name:"day",value:current.day), URLQueryItem(name:"slot",value:current.slot)
                    ])
                    guard !Task.isCancelled, scope == KitchenDishTasks.scope(env) else { return }
                    if fresh.day == meal?.day && fresh.slot == meal?.slot && fresh.revision > (meal?.revision ?? 0) {
                        await bind(fresh)
                    }
                } catch { if Task.isCancelled { return } }
                try? await Task.sleep(for: .seconds(8))
            }
        }
        .fullScreenCover(isPresented: $following) {
            if let d = options.first(where: { $0.id == selected }) {
                follow(d).id(d.id)
            } else { Button("返回今日菜单") { following = false } }
        }
    }

    private func follow(_ d: MenuDish) -> some View {
        let r = d.recipe
        let steps = r.stepList.filter(\.hasContent)
        let history = KitchenCookingHistory(env, recipe: r, recipeID: d.id)
        let checked = (d.prepared ?? []).filter { (0..<(r.ingredientList.count + r.equipmentList.count)).contains($0) }
        let alarm = meal?.alarms.first { $0.dishId == d.id && $0.id.hasPrefix("step-") && steps.indices.contains($0.step) }
        let state = CookingState(step: d.step, checked: checked, owner: alarm?.step ?? -1, end: alarm?.end ?? 0, left: alarm?.left ?? 0)
        return KitchenRecipeFollow(recipeId: d.id, scope: KitchenDishTasks.scope(env), name: r.name,
            steps: steps, ingredients: r.ingredientList, equipment: r.equipmentList,
            start: KitchenGuideStart(index: d.step, restored: state),
            onSave: { s in
                history.save(CookingState(step: s.step, checked: s.checked))
                advance(d.id, s)
            }, resumeMic: spoken, switchDish: { target in
                let exact = options.filter { $0.recipe.name == target }
                let matches = exact.isEmpty ? options.filter { $0.recipe.name.contains(target) } : exact
                guard matches.count == 1 else { return false }
                spoken = true
                selected = matches[0].id
                return true
            })
    }

    private func cacheKey(_ m: MealSession) -> String {
        "ihomy.meal.retry.\(KitchenDishTasks.scope(env)).\(m.day).\(m.slot)"
    }

    private func bind(_ m: MealSession) async {
        meal = m
        let bells = m.alarms.map { a in
            let name = m.dishes.first { $0.id == a.dishId }?.recipe.name ?? ""
            return MealBell(id: a.id, end: a.end, label: name + " · " + a.label, interval: a.interval, repeats: a.repeats)
        }
        let plan = MealBellPlan(day: m.day, slot: m.slot, revision: m.revision, primaryDevice: m.primaryDevice, alarms: bells)
        warning = !(await KitchenMealAlerts.apply(plan))
    }

    private func advance(_ id: Int64, _ state: CookingState) {
        let pending = previous
        let scope = KitchenDishTasks.scope(env)
        previous = Task { @MainActor in
            await pending?.value
            guard scope == KitchenDishTasks.scope(env), let family = env.session.user?.familyId,
                  let m = meal, let row = m.dishes.first(where: { $0.id == id }) else { return }
            let request = MealAdvance(familyId: family, day: m.day, slot: m.slot, dishId: id,
                expectedStep: row.step, step: state.step, owner: state.owner, end: state.end, left: state.left,
                device: device, revision: m.revision, prepared: state.checked)
            let key = cacheKey(m)
            UserDefaults.standard.set(try? JSONEncoder().encode(request),forKey: key)
            do {
                let fresh: MealSession = try await env.api.post("/kitchen/meals/step", body: request)
                UserDefaults.standard.removeObject(forKey:key)
                if scope == KitchenDishTasks.scope(env) { problem = false; await bind(fresh) }
            } catch { problem = true }
        }
    }
}
