package com.tang.wcg.omp;

import com.tang.wcg.omp.common.work.OmpHome;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * OMP 启动类。放在包根，默认扫描 com.tang.wcg.omp 下的全部模块。
 * <p>
 * 依赖方向：omp-boot → omp-application → omp-server → omp-common（父 pom 的注释里有说明）。
 */
@SpringBootApplication
public class OmpApplication {

    public static void main(String[] args) {
        // 必须在 Spring 启动之前执行：工作目录决定日志文件与存储目录的位置（技术设计 7.3）
        OmpHome.init();
        SpringApplication.run(OmpApplication.class, args);
    }
}
