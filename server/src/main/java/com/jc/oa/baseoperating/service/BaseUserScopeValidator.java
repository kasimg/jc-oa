package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingUserRefMapper;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 账号基地访问范围写校验器（红线 24）。
 */
@Component
@RequiredArgsConstructor
public class BaseUserScopeValidator {

    private final BaseOperatingUserRefMapper userRefMapper;
    private final BaseOperatingBaseRefMapper baseRefMapper;

    /** 校验账号存在、模式合法、指定基地非空且均已启用基地经营核算；返回去重后的基地 id 列表 */
    public List<Long> checkSave(long userId, String scopeMode, List<Long> rawBaseIds) {
        BaseOperatingErrorCode.USER_NOT_FOUND.require(userRefMapper.findById(userId));
        if (scopeMode == null || !BaseOperatingConstants.LEGAL_SCOPE_MODES.contains(scopeMode)) {
            throw BaseOperatingErrorCode.SCOPE_MODE_INVALID.of();
        }
        if (!BaseOperatingConstants.SCOPE_SPECIFIED.equals(scopeMode)) {
            return List.of();
        }
        return checkSpecifiedBases(rawBaseIds);
    }

    private List<Long> checkSpecifiedBases(List<Long> rawBaseIds) {
        List<Long> cleanIds = distinctNonNull(rawBaseIds);
        if (cleanIds.isEmpty()) {
            throw BaseOperatingErrorCode.SCOPE_BASES_REQUIRED.of();
        }
        Set<Long> enabledIds = enabledBaseIds();
        for (Long baseId : cleanIds) {
            if (!enabledIds.contains(baseId)) {
                throw BaseOperatingErrorCode.BASE_NOT_ENABLED.of();
            }
        }
        return cleanIds;
    }

    private Set<Long> enabledBaseIds() {
        Set<Long> out = new LinkedHashSet<>();
        for (BaseRow row : baseRefMapper.allBases()) {
            if (row.operatingEnabled()) {
                out.add(row.id());
            }
        }
        return out;
    }

    private static List<Long> distinctNonNull(List<Long> raw) {
        if (raw == null) {
            return List.of();
        }
        return List.copyOf(new LinkedHashSet<>(raw.stream().filter(Objects::nonNull).toList()));
    }
}
