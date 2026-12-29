package com.tang.wcg.opsdeck.server.manage;

import com.tang.wcg.opsdeck.common.exception.ErrorCode;
import lombok.Getter;

/**
 * 服务器模块错误码（2xxxx），与 PRD 异常清单对应，见技术设计 8.5。
 * 20004、20005、20008 是骨架阶段补充的，文档 8.5 未列出。
 */
@Getter
public enum ServerErrorCode implements ErrorCode {

    /** FR-01 */
    SERVER_NAME_DUPLICATED(20001, "服务器名称已存在"),
    /** EX-02 */
    AUTH_FAILED(20002, "认证失败，请检查用户名、密码或私钥"),
    /** EX-01 */
    CONNECT_FAILED(20003, "无法连接服务器"),
    SERVER_NOT_FOUND(20004, "服务器不存在"),
    /** 服务器主机密钥与首次连接时不一致（技术设计 7.1） */
    HOST_KEY_CHANGED(20005, "服务器主机密钥已变更，为防止中间人攻击已拒绝连接；确认是服务器重装后，删除 .work/ssh/known_hosts 里对应的记录再试"),
    SERVER_IN_USE(20008, "服务器仍被使用"),

    /** FR-01 实例安装目录必须是绝对路径 */
    INSTALL_ROOT_INVALID(20007, "实例安装目录必须是绝对路径，只能包含字母、数字和 / . - _"),
    /** EX-16 */
    REGISTER_CODE_INVALID(20011, "注册码无效或已过期"),
    /** Agent 令牌缺失或与记录不一致（技术设计 7.2） */
    AGENT_TOKEN_INVALID(20012, "Agent 令牌无效，请重新注册"),
    /** Agent 模式下平台下发的任务没有在约定时间内回传结果 */
    AGENT_TASK_TIMEOUT(20013, "Agent 未在约定时间内返回结果，请稍后重试"),
    /** 服务器不是 Agent 模式却调用了 Agent 接口 */
    NOT_AGENT_SERVER(20014, "该服务器不是 Agent 接入模式"),
    /** EX-18 */
    JDK_NOT_FOUND(20021, "未发现 JDK，请先安装后重新扫描"),
    /** EX-22 */
    INSTALL_ROOT_MISSING(20022, "请先为 {服务器} 配置实例安装目录"),
    /** EX-23 */
    INSTALL_ROOT_UNWRITABLE(20023, "{服务器} 的实例安装目录不可写，请检查权限"),
    /** 默认安装目录 ~/.opsdeck 无法确定用户主目录 */
    HOME_DIR_UNRESOLVED(20024, "无法获取服务器用户主目录，不能使用默认安装目录 ~/.opsdeck"),
    /** 浏览或新建目录失败 */
    DIR_OPERATION_FAILED(20025, "目录操作失败：{原因}");

    private final int code;
    private final String message;

    ServerErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
