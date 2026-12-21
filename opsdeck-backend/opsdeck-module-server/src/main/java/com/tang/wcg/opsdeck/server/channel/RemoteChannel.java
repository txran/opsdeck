package com.tang.wcg.opsdeck.server.channel;

import com.tang.wcg.opsdeck.server.metric.MetricSample;

import java.io.IOException;
import java.io.InputStream;

/**
 * 远程执行通道的统一抽象（ADR-003）。SSH 与 Agent 各实现一套，上层不感知差异。
 * 实例不是线程安全的：一次打开只服务一个调用方，用完即关。
 */
public interface RemoteChannel extends AutoCloseable {

    /** 建立连接并完成认证；失败抛 BizException（无法连接 / 认证失败 / 主机密钥变更） */
    void connect();

    /** 执行一条远程命令 */
    ExecResult execute(RemoteCommand command);

    /** 拉取一次指标（技术设计 7.6：两种模式共用同一份解析与写库逻辑） */
    MetricSample metrics();

    /** 上传文件到远程路径（覆盖写） */
    void upload(InputStream in, String remotePath) throws IOException;

    /** 读取远程文件（版本库服务器上的 jar 用） */
    InputStream download(String remotePath) throws IOException;

    /** 是否已连接 */
    boolean isConnected();

    @Override
    void close();
}
