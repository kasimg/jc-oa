package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.ClosedDepartmentView;
import com.jc.oa.hros.org.dto.OrgChangeHistoryView;
import com.jc.oa.hros.org.entity.OrgChangeHistoryEntity;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.mapper.OrgChangeHistoryMapper;
import com.jc.oa.hros.org.mapper.OrgUserRefMapper;
import com.jc.oa.hros.org.mapping.OrgMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 组织归档读服务: 回收站列表 + 变更留痕。
 * 回收站行照 §7.1 list/closed 形态 (全字段 + 操作人 + 父链文本); 留痕行照 history/list
 * (content 中文一句 + add_dt 毫秒)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgChangeHistoryQueryService {

    private final OrgChangeHistoryMapper historyMapper;
    private final OrgUserRefMapper userRefMapper;
    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgTypeQueryService typeQueryService;

    /** GET /api/org/department/history: 按部门 id 倒序出留痕; 部门查无 (含已删) 即 ORG-1001 */
    public List<OrgChangeHistoryView> history(String rawDepartmentId) {
        Long departmentId = OrgIdUtils.parseOrNull(rawDepartmentId);
        OrgErrorCode.DEPARTMENT_NOT_FOUND.require(departmentQueryService.findOrNull(departmentId));
        return historyMapper.selectList(Wrappers.<OrgChangeHistoryEntity>lambdaQuery()
                        .eq(OrgChangeHistoryEntity::getDepartmentId, departmentId)
                        .orderByDesc(OrgChangeHistoryEntity::getCreatedAt)
                        .orderByDesc(OrgChangeHistoryEntity::getId))
                .stream().map(OrgMapping::changeHistoryView).toList();
    }

    /** GET /api/org/department/closed: 已停用行按停用日期倒序; 父链文本按全量行现算 */
    public List<ClosedDepartmentView> closedList() {
        List<OrgDepartmentEntity> all = departmentQueryService.allSorted();
        Map<Long, OrgDepartmentEntity> byId = all.stream().collect(Collectors.toMap(
                OrgDepartmentEntity::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        Map<Integer, String> categoryNames = typeQueryService.nameByKey();
        Map<Long, String> userNames = userNameById();
        Comparator<OrgDepartmentEntity> byCloseDateDesc = Comparator
                .comparing(OrgDepartmentEntity::getCloseDate,
                        Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(OrgDepartmentEntity::getId, Comparator.reverseOrder());
        return all.stream()
                .filter(d -> Integer.valueOf(OrgDepartmentStatusEnum.CLOSED.code()).equals(d.getStatus()))
                .sorted(byCloseDateDesc)
                .map(d -> OrgMapping.closedDepartmentView(d, categoryNames.get(d.getCategory()),
                        parentPath(byId, d), hrName(userNames, d)))
                .toList();
    }

    /** 父链文本 (不含自身; 根节点为空串) */
    private static String parentPath(Map<Long, OrgDepartmentEntity> byId, OrgDepartmentEntity d) {
        OrgDepartmentEntity parent = d.getParentId() == null ? null : byId.get(d.getParentId());
        return parent == null ? OaConstants.EMPTY : OrgMapping.departmentFullName(byId, parent);
    }

    private static String hrName(Map<Long, String> userNames, OrgDepartmentEntity d) {
        return d.getUpdatedBy() == null ? OaConstants.EMPTY
                : userNames.getOrDefault(d.getUpdatedBy(), OaConstants.EMPTY);
    }

    /** 未删账号 id → 显示名 (停用操作人回显; 沙箱账号量级全量单查一次拼 Map) */
    private Map<Long, String> userNameById() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (OrgUserRefMapper.UserRow row : userRefMapper.activeUsers()) {
            out.put(row.userId(), OaTexts.text(row.nickname()));
        }
        return out;
    }
}
