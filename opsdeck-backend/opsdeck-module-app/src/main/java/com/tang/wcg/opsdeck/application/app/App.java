package com.tang.wcg.opsdeck.application.app;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 服务定义（表 opsdeck_services，PRD FR-07）。
 * <p>
 * PRD 里的「服务」是业务概念；类名用 App*，与分层里的 Service 区分，界面文案仍叫「服务」。
 * 服务不保存安装目录：实例安装目录由所在服务器的配置决定（ADR-013）。
 */
@Getter
@Setter
@TableName("opsdeck_services")
public class App extends BaseEntity {

    /** 归属部门 */
    private Long departmentId;

    /** 归属环境 */
    private Long environmentId;

    /** 服务编码，创建后不可改，作为部署目录名的一部分 */
    private String serviceCode;

    private String serviceName;

    /** 默认端口 */
    private Integer defaultPort;

    /** 启动命令模板，支持 {jdk} {jvm} {jar} {args} {port} {dir} */
    private String startCmdTemplate;

    /** 默认 JVM 参数 */
    private String defaultJvmArgs;

    /** 默认程序参数 */
    private String defaultProgArgs;

    /** 默认环境变量，JSON 文本 */
    private String envJson;
}
