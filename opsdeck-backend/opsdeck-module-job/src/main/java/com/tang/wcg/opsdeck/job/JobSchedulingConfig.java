package com.tang.wcg.opsdeck.job;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * 定时任务调度线程池（技术设计 11.1）。替代 Spring 静态 @Scheduled 的默认调度器。
 */
@Configuration
public class JobSchedulingConfig {

    public static final String JOB_TASK_SCHEDULER = "jobTaskScheduler";

    @Bean(JOB_TASK_SCHEDULER)
    public ThreadPoolTaskScheduler jobTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(3);
        scheduler.setThreadNamePrefix("opsdeck-job-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(30);
        return scheduler;
    }
}
