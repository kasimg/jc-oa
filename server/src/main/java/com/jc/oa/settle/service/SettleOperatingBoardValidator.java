package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.OperatingViewDeleteRequest;
import com.jc.oa.settle.dto.OperatingViewSaveRequest;
import com.jc.oa.settle.entity.OperatingSavedViewEntity;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 经营看板个人视图与导出规则闸 (ticket 09): 入参/归属/重名/角色校验外置于域内 Validator,
 * 服务只做编排; 越权与非法入参统一折 AUTH-403 / STL-0005.
 */
@Component
public class SettleOperatingBoardValidator {

    private static final int NAME_MAX = 80;
    private static final int FILTER_VALUE_MAX = 200;
    private static final Set<String> FILTER_KEYS = Set.of("periodType", "month", "from", "to",
            "project", "customer", "supplier", "industry", "owner", "accountingState", "asOf");

    public Long requireUser(Long uid) {
        if (uid == null) {
            throw CommonErrorCode.UNAUTHORIZED.of();
        }
        return uid;
    }

    public OperatingViewSaveRequest requireSave(OperatingViewSaveRequest req) {
        if (req == null) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return req;
    }

    public String requireName(String raw) {
        String name = OaTexts.trim(raw);
        if (name.isEmpty() || name.length() > NAME_MAX) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return name;
    }

    public OperatingSavedViewEntity requireOwned(OperatingSavedViewEntity row) {
        if (row == null) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        return row;
    }

    public void requireNameFree(OperatingSavedViewEntity dup, OperatingSavedViewEntity self) {
        if (dup != null && (self == null || !dup.getId().equals(self.getId()))) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
    }

    public OperatingViewDeleteRequest requireDelete(OperatingViewDeleteRequest req) {
        if (req == null || req.id() == null) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return req;
    }

    public RoleView exportRole(RoleView role) {
        if (role == null || role.supplierSession()) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        return role;
    }

    public <T> T requireReadable(T narrowed) {
        if (narrowed == null) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        return narrowed;
    }

    /** 只保留看板筛选已知键, 去空白并限制值长 */
    Map<String, String> normalizeFilters(Map<String, String> raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null) {
            return out;
        }
        for (String key : FILTER_KEYS) {
            String value = raw.get(key);
            if (value == null) {
                continue;
            }
            String trimmed = value.trim();
            if (!trimmed.isEmpty()) {
                out.put(key, trimmed.length() > FILTER_VALUE_MAX
                        ? trimmed.substring(0, FILTER_VALUE_MAX) : trimmed);
            }
        }
        return out;
    }
}
