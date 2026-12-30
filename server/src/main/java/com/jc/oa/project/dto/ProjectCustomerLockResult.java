package com.jc.oa.project.dto;

import java.util.List;

/**
 * 项目所属客户锁定判定结果 (读与应用同源): locked=false 时 reasons 空、guide 空串.
 * reasons 只放权限范围内的原因文案; guide 是「为新客户新建项目」指引.
 */
public record ProjectCustomerLockResult(boolean locked, List<String> reasons, String guide) {

    public static ProjectCustomerLockResult unlocked() {
        return new ProjectCustomerLockResult(false, List.of(), "");
    }
}
