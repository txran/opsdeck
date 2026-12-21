package com.tang.wcg.opsdeck.application.deploy;

import com.tang.wcg.opsdeck.common.util.RedisUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * 部署幂等锁（技术设计 7.4）。
 * <p>
 * 键按「服务器 + 端口」加锁，而不是按版本：同一个实例位置上不允许并发部署，
 * 否则两个任务会争抢同一个目录与端口。锁有 30 分钟自动过期，平台异常退出也不会永久占住。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeployLockService {

    private static final String PREFIX = "opsdeck:deploy:lock:";
    private static final Duration TTL = Duration.ofMinutes(30);

    private final RedisUtil redis;

    public static String key(Long serviceId, Long versionId, Long serverId, Integer port) {
        return PREFIX + serviceId + ":" + versionId + ":" + serverId + ":" + port;
    }

    /** 抢占锁；已被占用时返回 false，由调用方提示「该实例有进行中的部署任务」（EX-08） */
    public boolean acquire(Long serviceId, Long versionId, Long serverId, Integer port) {
        return redis.setIfAbsent(key(serviceId, versionId, serverId, port), "1", TTL);
    }

    public void release(Long serviceId, Long versionId, Long serverId, Integer port) {
        redis.delete(key(serviceId, versionId, serverId, port));
    }

    /** 任务结束后按任务项释放锁 */
    public void release(DeployTask task, List<DeployItem> items) {
        for (DeployItem item : items) {
            try {
                release(task.getServiceId(), task.getVersionId(), item.getServerId(), item.getPort());
            } catch (Exception e) {
                log.warn("释放部署锁失败 taskId={} serverId={} port={}：{}",
                        task.getId(), item.getServerId(), item.getPort(), e.getMessage());
            }
        }
    }
}
