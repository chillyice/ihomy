package com.ihomy.service;

import com.ihomy.common.Result;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.async.DeferredResult;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 只有本次请求可见的设备能唤醒订阅。推送只发送失效信号，重新取数必须重新鉴权。
 * 不在后台线程缓存成员、状态或认证上下文。超时后客户端也按完整快照重新校验。
 */
@Component
final class IotPlanUpdates {
    private record Watch(long familyId, Set<Long> allowed, DeferredResult<Result<Boolean>> response) {}
    private final Set<Watch> waiting = ConcurrentHashMap.newKeySet();

    DeferredResult<Result<Boolean>> listen(long familyId, Set<Long> visible, boolean stale) {
        var response = new DeferredResult<Result<Boolean>>(10_000L, Result.success(false));
        if (stale) response.setResult(Result.success(true));
        else {
            var watch = new Watch(familyId, Set.copyOf(visible), response);
            waiting.add(watch);
            response.onCompletion(() -> waiting.remove(watch));
            response.onTimeout(() -> waiting.remove(watch));
            response.onError(e -> waiting.remove(watch));
        }
        return response;
    }

    void signal(long familyId, Long deviceId) {
        for (Watch watch : waiting) {
            if (watch.familyId == familyId && (deviceId == null || watch.allowed.contains(deviceId))
                    && waiting.remove(watch)) watch.response.setResult(Result.success(true));
        }
    }
}
