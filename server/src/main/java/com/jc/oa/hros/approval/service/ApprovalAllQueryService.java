package com.jc.oa.hros.approval.service;

import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalFormView;
import com.jc.oa.hros.approval.dto.ApprovalListFilterRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 全部审批单读服务 (管理员视角): 谓词形状同「我发起的」, 不按申请人过滤;
 * 行装配与分面聚合复用 {@link ApprovalQueryService}, 身份闸外置 {@link ApprovalAdminValidator} (非 admin 拒 APR-1147)。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ApprovalAllQueryService {

    private final ApprovalListQueryService listQueryService;
    private final ApprovalAdminValidator adminValidator;
    private final ApprovalFilterRegistry filterRegistry;

    /** 全部人员分页 (表头筛选 + 单列三态排序; 非 admin 拒 APR-1147) */
    public PageView<ApprovalFormView> allPage(ApprovalListFilterRequest filter, long page, long size) {
        adminValidator.check(ApprovalErrorCode.ALL_VIEW_FORBIDDEN);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        return listQueryService.formPage(ApprovalConstants.KEY_MINE, filterRegistry.mineRegistry(),
                filter, ApprovalSqlSupport.buildAllPredicates(filter, baseParams),
                baseParams, page, size);
    }

    /** 全部人员交叉分面聚合 (先校验 admin 再查分面, 防低权限探测; 非 admin 拒 APR-1147) */
    public TableFacetResult allFacets(ApprovalListFilterRequest filter, String facetCol,
            String facetKw, Integer limit) {
        adminValidator.check(ApprovalErrorCode.ALL_VIEW_FORBIDDEN);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        return listQueryService.formFacets(ApprovalConstants.KEY_MINE, filterRegistry.mineRegistry(),
                filter, facetCol, facetKw, limit,
                ApprovalSqlSupport.buildAllPredicates(filter, baseParams), baseParams);
    }
}
