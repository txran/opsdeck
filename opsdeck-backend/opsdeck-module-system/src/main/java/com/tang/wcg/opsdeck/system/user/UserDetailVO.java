package com.tang.wcg.opsdeck.system.user;

import com.tang.wcg.opsdeck.system.scope.ScopePair;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * 用户详情：基础信息 + 角色 + 授权范围。
 */
@Getter
@Setter
public class UserDetailVO extends UserVO {

    private List<Long> roleIds = new ArrayList<>();
    private List<ScopePair> scopes = new ArrayList<>();
}