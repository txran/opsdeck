package com.tang.wcg.omp.common.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 线程池（技术设计 11.1）。线程池有名称前缀，便于排查；队列满时走默认的 AbortPolicy，
 * Spring 会包装成 TaskRejectedException，再由全局异常处理器转成「系统繁忙，请稍后重试」。
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(OmpProperties.class)
public class ExecutorConfig {

    public static final String DEPLOY_TASK_EXECUTOR = "deployTaskExecutor";
    public static final String INSTANCE_OP_EXECUTOR = "instanceOpExecutor";
    public static final String REMOTE_JOB_EXECUTOR = "remoteJobExecutor";
    public static final String AGENT_FILE_EXECUTOR = "agentFileExecutor";

    /** 部署任务：同时 5 个（PRD NFR-02） */
    @Bean(DEPLOY_TASK_EXECUTOR)
    public ThreadPoolTaskExecutor deployTaskExecutor() {
        return build("omp-deploy-", 5, 100);
    }

    /** 单个与批量启停、回滚 */
    @Bean(INSTANCE_OP_EXECUTOR)
    public ThreadPoolTaskExecutor instanceOpExecutor() {
        return build("omp-inst-op-", 10, 200);
    }

    /** 指标采集、实例状态检查、JDK 扫描 */
    @Bean(REMOTE_JOB_EXECUTOR)
    public ThreadPoolTaskExecutor remoteJobExecutor() {
        return build("omp-remote-", 16, 500);
    }

    /** Agent 下载 jar 时的传输（流式，仅占连接） */
    @Bean(AGENT_FILE_EXECUTOR)
    public ThreadPoolTaskExecutor agentFileExecutor() {
        return build("omp-agent-file-", 4, 50);
    }

    private static ThreadPoolTaskExecutor build(String prefix, int size, int queueCapacity) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix(prefix);
        executor.setCorePoolSize(size);
        executor.setMaxPoolSize(size);
        executor.setQueueCapacity(queueCapacity);
        // 优雅停机：不再接新任务，等待进行中的任务最多 30 秒
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }
}
