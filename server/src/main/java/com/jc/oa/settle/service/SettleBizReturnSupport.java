package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.trim;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.service.SettleBizReturnValidator.Input;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 商务退回目标解析: 单号→申请、BT 整批归并、行级资格与项目可见性闸。 */
@Component
@RequiredArgsConstructor
public class SettleBizReturnSupport {

    private final SettleApplyMapper applyMapper;
    private final SettleProjectRefMapper projectMapper;
    private final RoleViewSource roleViews;
    private final SettleBizApproveGate bizGate;
    private final SettleTabScopeSupport tabScope;

    /** 一个待处理执行单元 (BT 整批或单张) */
    public record Group(String batchKey, String batchCode, String singleCode,
            List<SettleApplyEntity> rows) {
    }

    /** 不存在/不可见的目标单号 */
    public record Missing(String id) {
    }

    /** 解析结果: 执行单元按首次请求顺序 + 缺失条目 */
    public record Resolution(List<Group> groups, List<Missing> missing) {
    }

    /** 解析目标 (不锁): 行级资格非负责人即拒; 不可见项目折叠为不存在不泄露存在性 */
    public Resolution resolve(Input input) {
        RoleView role = roleViews.current();
        if (role.supplierSession()) {
            throw SettleErrorCode.BIZ_RETURN_FORBIDDEN.of();
        }
        Map<String, Group> groups = new LinkedHashMap<>();
        List<Missing> missing = new ArrayList<>();
        for (SettleBizReturnValidator.ItemInput item : input.items()) {
            SettleApplyEntity anchor = anchorOf(item.id());
            if (anchor == null || !accessible(anchor.getProjectId(), role)) {
                missing.add(new Missing(item.id()));
                continue;
            }
            String batch = hasText(anchor.getBatchCode()) ? trim(anchor.getBatchCode()) : null;
            String key = batch != null ? batch : anchor.getCode();
            if (!groups.containsKey(key)) {
                groups.put(key, new Group(key, batch, anchor.getCode(), rowsOf(anchor, batch, false)));
            }
        }
        return new Resolution(new ArrayList<>(groups.values()), missing);
    }

    /** 单元加行锁 (事务内调用): 按批键重读并 FOR UPDATE; 锚行已不存在返回空表 */
    public List<SettleApplyEntity> lockUnit(Group group) {
        SettleApplyEntity anchor = anchorOf(group.singleCode());
        return anchor == null ? List.of() : rowsOf(anchor, group.batchCode(), true);
    }

    private SettleApplyEntity anchorOf(String id) {
        if (!hasText(id)) {
            return null;
        }
        return applyMapper.selectOne(Wrappers.<SettleApplyEntity>lambdaQuery()
                .and(w -> w.eq(SettleApplyEntity::getCode, trim(id))
                        .or().eq(SettleApplyEntity::getBatchCode, trim(id)))
                .orderByAsc(SettleApplyEntity::getId)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    private List<SettleApplyEntity> rowsOf(SettleApplyEntity anchor, String batchCode, boolean lock) {
        LambdaQueryWrapper<SettleApplyEntity> query = Wrappers.<SettleApplyEntity>lambdaQuery();
        if (batchCode != null) {
            query.eq(SettleApplyEntity::getBatchCode, batchCode);
        } else {
            query.eq(SettleApplyEntity::getCode, anchor.getCode());
        }
        query.orderByAsc(SettleApplyEntity::getId);
        if (lock) {
            query.last(OaConstants.SQL_FOR_UPDATE);
        }
        return applyMapper.selectList(query);
    }

    private boolean accessible(Long projectId, RoleView role) {
        SettleProjectRefMapper.BizRef project = projectId == null ? null : projectMapper.byId(projectId);
        if (project == null) {
            return false;
        }
        if (bizGate.canBizReturn(projectId, role)) {
            return true;
        }
        if (!tabScope.canTouchProject(project.projectPeople())) {
            return false;
        }
        throw SettleErrorCode.BIZ_RETURN_FORBIDDEN.of();
    }
}
