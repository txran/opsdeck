package com.tang.wcg.opsdeck;

import com.tang.wcg.opsdeck.common.work.OpsdeckHome;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * OpsDeck 启动类。放在包根，默认扫描 com.tang.wcg.opsdeck 下的全部模块。
 * <p>
 * 依赖方向：opsdeck-web → opsdeck-module-job → opsdeck-module-app → opsdeck-module-server → opsdeck-module-system → opsdeck-common（父 pom 的注释里有说明）。
 */
@SpringBootApplication
public class OpsdeckApplication {

    public static void main(String[] args) {
        // 必须在 Spring 启动之前执行：工作目录决定日志文件与存储目录的位置（技术设计 7.3）
        OpsdeckHome.init();
        SpringApplication.run(OpsdeckApplication.class, args);
    }
}
