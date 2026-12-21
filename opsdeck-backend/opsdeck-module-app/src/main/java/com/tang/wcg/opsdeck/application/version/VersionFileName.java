package com.tang.wcg.opsdeck.application.version;

import com.tang.wcg.opsdeck.common.util.PathUtil;

/**
 * 版本库落盘规则（技术设计 7.3、ADR-017）。
 * <p>
 * 一个服务一个目录，版本平铺；文件名固定 {@code {service_code}-{version_no}-{build_no}.jar}。
 * 目录名与文件名都用不可修改的 service_code，服务改名不牵动磁盘。
 */
public final class VersionFileName {

    private VersionFileName() {
    }

    public static String relPath(String serviceCode, String versionNo, int buildNo) {
        if (!PathUtil.isSafeSegment(serviceCode)) {
            throw new IllegalArgumentException("服务编码不能作为目录名：" + serviceCode);
        }
        if (!PathUtil.isSafeSegment(versionNo)) {
            throw new IllegalArgumentException("版本号不能作为文件名：" + versionNo);
        }
        if (buildNo < 1) {
            throw new IllegalArgumentException("build_no 必须从 1 开始：" + buildNo);
        }
        return serviceCode + "/" + serviceCode + "-" + versionNo + "-" + buildNo + ".jar";
    }

    /** 展示串：1.2.0#2 */
    public static String display(String versionNo, int buildNo) {
        return versionNo + "#" + buildNo;
    }
}
