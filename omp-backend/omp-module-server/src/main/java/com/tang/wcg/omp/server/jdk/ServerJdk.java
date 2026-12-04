package com.tang.wcg.omp.server.jdk;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.omp.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 服务器上的 JDK（表 omp_server_jdk，PRD FR-04）。JDK 是服务器级属性。
 */
@Getter
@Setter
@TableName("omp_server_jdk")
public class ServerJdk extends BaseEntity {

    private Long serverId;

    /** JDK 安装路径（软链接解析后的真实路径） */
    private String jdkPath;

    /** 完整版本号，如 17.0.11 */
    private String jdkVersion;

    /** 主版本号 */
    private Integer majorVersion;

    /** 厂商，如 Oracle / OpenJDK；Agent 自带运行时标注为 OMP-Agent，避免误选 */
    private String vendor;

    /** 首次发现时间 */
    private LocalDateTime foundTime;

    /** 最后一次扫描到的时间；小于服务器最近一次扫描开始时间即表示本次未扫到 */
    private LocalDateTime lastScanTime;
}
