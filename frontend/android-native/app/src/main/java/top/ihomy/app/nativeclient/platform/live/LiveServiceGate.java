package top.ihomy.app.nativeclient.platform.live;

/** 进程内只保留一次前台服务启动请求。等待系统回调期间也不能重复发起。 */
final class LiveServiceGate {
    private enum State { IDLE, REQUESTED, RUNNING, STOPPED }
    private static final long REQUEST_TIMEOUT_MS = 30_000L;
    private State state = State.IDLE;
    private long requestedAt;

    synchronized boolean request(long now) {
        if (state == State.RUNNING) return false;
        if (state == State.REQUESTED && now - requestedAt < REQUEST_TIMEOUT_MS) return false;
        requestedAt = now;
        state = State.REQUESTED;
        return true;
    }

    synchronized void failed() {
        if (state == State.REQUESTED) state = State.IDLE;
    }

    synchronized void stop() {
        state = State.STOPPED;
    }

    synchronized boolean stopped() {
        return state == State.STOPPED;
    }

    synchronized void started() {
        if (!stopped()) state = State.RUNNING;
    }

    synchronized boolean running() {
        return state == State.RUNNING;
    }

    synchronized void destroyed() {
        // 关闭后立刻重新开启时，旧实例的销毁回调可能晚于下一次请求。
        if (state == State.RUNNING) state = State.IDLE;
    }
}
