package com.jc.oa.customer.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.ScopeRules;
import com.jc.oa.customer.CustomerConstants;
import com.jc.oa.customer.CustomerErrorCode;
import com.jc.oa.customer.dto.ContractView;
import com.jc.oa.customer.entity.CusContractEntity;
import com.jc.oa.customer.mapper.CusContractMapper;
import com.jc.oa.customer.mapper.CusUserRefMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.customer.mapping.CustomerMapping;

/**
 * 客户合同读服务 —— bootstrap tables.contracts 的唯一生产者 (契约 §1)。
 *
 * <p>写侧自 E3 起在 {@link ContractWriteService}, 本类同时供其回读单行 (rowOf):
 * 写端点返回体与 bootstrap 行逐键同形, 前端才能拿返回值原地换水。
 * 抓包 19 键的形状与 JSONB 白名单口径钉在 {@link CustomerMapping#contract} ,
 * 本类只管装载与昵称反查。</p>
 *
 * <p><b>钦定样板 (仓根模板映射表引用)</b>: 读端点 QueryService 形状照此 —— 只产 {@code List<Row>}
 * (壳 rows/hiddenColumns 由 ReadGate 装配, 别在 service 手搓), 链式查询优先, 装配收 Mapping。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ContractQueryService {

    private final CusContractMapper contractMapper;
    private final CusUserRefMapper userRefMapper;
    private final RoleViewSource roleViews;
    private final PointGate pointGate;
    private final ProjectRowsSource projectRows;

    /** 全量合同行, 创建时间倒序 + id 倒序稳定 (批次6.5 裁决: 业务单据表统一创建时间倒序) */
    public List<ContractView> rows() {
        List<CusContractEntity> all = contractMapper.selectList(Wrappers.<CusContractEntity>lambdaQuery()
                .orderByDesc(CusContractEntity::getCreatedAt).orderByDesc(CusContractEntity::getId));
        List<ContractView> rows = new ArrayList<>(all.size());
        for (CusContractEntity c : all) {
            rows.add(toRow(c));
        }
        return rows;
    }

    /**
     * 合同页签行集 (GET /api/contractTabs?tab=): 值域闸 CUS-0021 + 点闸 CUS-0022
     * (act:contract.tab.<签>) + 按签裁行: all 全量; owner 签在有 act:contract.tab.all 点时
     * 按负责人姓名筛选, 无 all 点角色回退旧「关联项目」可见集 (ADR 0028)。
     */
    public List<ContractView> tabRows(String tab) {
        String key = tabKey(tab);
        if (!pointGate.holds(String.format(CustomerConstants.FMT_CONTRACT_TAB_POINT, key))) {
            throw CustomerErrorCode.CONTRACT_TAB_FORBIDDEN.of();
        }
        List<ContractView> all = rows();
        if (CustomerConstants.CONTRACT_TAB_ALL.equals(key)) {
            return all;
        }
        return pointGate.holds(CustomerConstants.CONTRACT_TAB_ALL_POINT) ? ownerRows(all) : projectScoped(all);
    }

    /**
     * 老读口同源收口 (GET /api/contracts): 持 act:contract.tab.all 返回全量;
     * 否则按旧基线「关联项目」规则裁行 (projectIds ∩ 项目页签可见项目);
     * 无项目页签点返回空集 (ADR 0028)。
     */
    public List<ContractView> scopedRows() {
        if (pointGate.holds(CustomerConstants.CONTRACT_TAB_ALL_POINT)) {
            return rows();
        }
        return projectScoped(rows());
    }

    /** 旧基线 projectScopeKeys 口径: projectIds 任一命中项目页签可见项目即出 */
    private List<ContractView> projectScoped(List<ContractView> all) {
        Set<String> visible = ProjectTabScopeRules.visibleProjectIds(projectRows.projectRows(),
                roleViews.current().nickname(), pointGate.heldPoints(ProjectTabScopeRules.ALL_POINTS));
        return all.stream().filter(r -> ScopeRules.deriveInScopeAny(r, visible)).toList();
    }

    private List<ContractView> ownerRows(List<ContractView> all) {
        String nick = roleViews.current().nickname();
        if (!OaTexts.hasText(nick)) {
            return List.of();
        }
        return all.stream().filter(r -> nick.equals(r.owner())).toList();
    }

    private static String tabKey(String tab) {
        String value = OaTexts.blankToNull(OaTexts.trim(tab));
        if (value == null || !CustomerConstants.CONTRACT_TABS.contains(value)) {
            throw CustomerErrorCode.CONTRACT_TAB_INVALID.of();
        }
        return value;
    }

    /** 单行回读 (写端点返回体 = 与 bootstrap 同一形状, 前端拿它原地回灌) */
    public ContractView rowOf(long id) {
        return toRow(contractMapper.selectById(id));
    }

    /** 单行视图装配收 {@link CustomerMapping#contract} (昵称反查留本服务, 装配保持纯函数) */
    private ContractView toRow(CusContractEntity c) {
        return CustomerMapping.contract(c, nickname(c.getCreatedBy()));
    }

    /** 创建人昵称 (跨域只读标量查, 投影在 {@link CusUserRefMapper}); 无会话/无档案留空 */
    private String nickname(Long userId) {
        if (userId == null) {
            return EMPTY;
        }
        String nickname = userRefMapper.nicknameOf(userId);
        return nickname == null ? EMPTY : nickname;
    }
}
