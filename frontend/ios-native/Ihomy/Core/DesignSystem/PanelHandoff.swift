/// 每次只接收一个动作。上一个面板退出后才执行，避免同一时刻打开下一个弹层。
struct PanelHandoff {
    private var pending: (() -> Void)?
    private var generation: Int?

    mutating func enqueue(generation: Int, _ action: @escaping () -> Void) {
        guard pending == nil else { return }
        self.generation = generation
        pending = action
    }

    mutating func take(generation: Int) -> (() -> Void)? {
        defer { self = PanelHandoff() }
        return generation == self.generation ? pending : nil
    }
}
