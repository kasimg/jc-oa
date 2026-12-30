package com.jc.oa.system.auth.dto;

import java.util.List;

/** 登录/当前用户响应 (主键经全局序列化为字符串, §11.1); permissions 含角色继承并集 (BR-SYS-5/8) */
public record MeView(Long id, String username, String nickname, boolean mustChangePassword,
        List<String> permissions) {
}
