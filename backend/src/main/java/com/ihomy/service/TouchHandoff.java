package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.TouchDTO.*;
import com.ihomy.security.LoginUser;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** 仅前台明确开启接收的设备可选。Redis 中只短暂保留接收名称、随机凭据和标签引用。 */
@Service
@RequiredArgsConstructor
public class TouchHandoff {
    private static final Duration LEASE = Duration.ofSeconds(35);
    private final StringRedisTemplate redis;
    private final TouchService tags;

    private String scope(LoginUser user, long family) {
        ViewerScope v = TouchService.viewer(user, false);
        TouchService.sameFamily(v, family);
        return "ihomy:touch:" + family + ":" + v.userId();
    }

    private void refresh(String key, String id) {
        redis.opsForZSet().add(key, id, System.currentTimeMillis() + LEASE.toMillis());
        redis.expire(key, LEASE.multipliedBy(2));
    }

    private List<String> ids(String key) {
        long now = System.currentTimeMillis();
        redis.opsForZSet().removeRangeByScore(key, 0, now);
        var found = redis.opsForZSet().reverseRange(key, 0, 9);
        return found == null ? List.of() : List.copyOf(found);
    }

    public Channel start(LoginUser user, Start start) {
        String key = scope(user, start.familyId());
        if (ids(key).size() >= 10) throw new BizException(ResultCode.CONFLICT);
        Channel channel = new Channel(TouchService.randomCode(), TouchService.randomCode());
        redis.opsForValue().set(key + ":" + channel.id(), channel.secret() + start.name().strip(), LEASE);
        refresh(key, channel.id());
        return channel;
    }

    public List<Station> available(LoginUser user, long family) {
        String key = scope(user, family);
        List<String> ids = ids(key);
        if (ids.isEmpty()) return List.of();
        List<String> names = redis.opsForValue().multiGet(ids.stream().map(id -> key + ":" + id).toList());
        if (names == null) return List.of();
        List<Station> stations = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            if (name != null && name.length() > 22) stations.add(new Station(ids.get(i), name.substring(22)));
        }
        return stations;
    }

    public void send(LoginUser user, Send request) {
        String key = scope(user, request.familyId()) + ":" + request.id();
        if (!Boolean.TRUE.equals(redis.hasKey(key))) throw new BizException(ResultCode.NOT_FOUND);
        tags.open(user, new Scan(request.code(), request.revision()), false);
        String payload = request.code() + ":" + request.revision();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key + ":next", payload, LEASE)))
            throw new BizException(ResultCode.CONFLICT);
    }

    public Scan poll(LoginUser user, Poll poll, boolean stop) {
        String key = scope(user, poll.familyId());
        String station = key + ":" + poll.id();
        String lease = redis.opsForValue().get(station);
        if (lease == null || !lease.startsWith(poll.secret())) throw new BizException(ResultCode.NOT_FOUND);
        if (stop) {
            redis.delete(List.of(station, station + ":next"));
            redis.opsForZSet().remove(key, poll.id());
            return null;
        }
        if (!Boolean.TRUE.equals(redis.expire(station, LEASE))) throw new BizException(ResultCode.NOT_FOUND);
        refresh(key, poll.id());
        String data = redis.opsForValue().getAndDelete(station + ":next");
        if (data == null) return null;
        String[] parts = data.split(":", 2);
        // 接收端仍须走 open，复核内容权限、版本和停用状态。
        return new Scan(parts[0], Long.valueOf(parts[1]));
    }
}
