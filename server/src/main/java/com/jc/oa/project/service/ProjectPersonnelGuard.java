package com.jc.oa.project.service;

import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjPersonnelRefMapper;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import com.jc.oa.project.mapping.ProjectMapping;

/**
 * 三组多人的必填强校验 (/ 甲方 0924-01#10「项目负责人多选必填至少一个」· #11「商务负责人
 * 逻辑同项目负责人，且只能从项目对应客户的商务负责人里选」· 0925-01 第 2 条「项目助理只从
 * 项目助理角色里筛」)。前端两个表单早就在按这些口径出候选，但「只前端拦」等于没有拦 ——
 * 本类是同一判据的<b>服务端那一半</b>，挂 in {@link ProjectWriteService} 的 create/update 入口。
 *
 * <p>校验的触发面 = <b>这一组名单这次真的在写</b> (数组键或单值键带了)，与 定下的
 * 「键缺省 = 该组保持库里现值」同方向：老报文只发基础字段时不该被新规则一把拒掉
 * (那等于把存量项目的「改个名称」都锁死)，而页面路径 (ProjNewModal / ProjEditDrawer)
 * 恒带三组键，甲方要的那道闸必然经过这里。</p>
 *
 * <p>文案走 COMMON-0001 (HTTP 200 + 信封 code)，前端两个表单的 {@code err.value = e.message}
 * 直接回显，人话要说清「缺哪一组、为什么、去哪儿补」——「参数校验失败」这种回话甲方看不懂。</p>
 */
@Service
@RequiredArgsConstructor
public class ProjectPersonnelGuard {

    private final PrjPersonnelRefMapper refMapper;

    /** 落库计划 + 强校验：计划本身仍由 {@link ProjectPersonnel.plan} 算，本类只负责拒掉不合格的 */
    public ProjectPersonnel.Plan plan(ProjectSaveRequest req, PrjProjectEntity current) {
        return plan(req, current, false);
    }

    /** customerChanged=true 时旧客户专属商务负责人不再算候选 (换客户不留旧人员残留) */
    public ProjectPersonnel.Plan plan(ProjectSaveRequest req, PrjProjectEntity current, boolean customerChanged) {
        ProjectPersonnel.Plan plan = ProjectPersonnel.plan(req, current);
        requirePms(req, plan);
        requireBizOwners(req, current, plan, customerChanged);
        requireAssistants(req, current, plan);
        return plan;
    }

    /** 项目负责人至少一位：数组为空但单值兼容格有人 (0921 老行形态) 同样算数 */
    private static void requirePms(ProjectSaveRequest req, ProjectPersonnel.Plan plan) {
        if (req.pms() == null && req.pm() == null) {
            return;
        }
        List<String> names = ProjectMapping.nameList(plan.pmsJson());
        if (names.isEmpty()) {
            names = ProjectMapping.normalizeExternal(List.of(plan.pm()));
        }
        if (names.isEmpty()) {
            throw ProjectErrorCode.PM_REQUIRED.of();
        }
    }

    /**
     * 商务负责人必填 + 必须是所属客户 biz_owners 的子集。客户认不出来 (没选 / 已删) 或客户没配人时
     * <b>不放行新面孔</b>：否则「随便指一个人当商务负责人」这条甲方明令禁止的形状照样过。
     */
    private void requireBizOwners(ProjectSaveRequest req, PrjProjectEntity current,
            ProjectPersonnel.Plan plan, boolean customerChanged) {
        if (req.bizOwners() == null) {
            return;
        }
        List<String> names = ProjectMapping.nameList(plan.bizOwnersJson());
        if (names.isEmpty()) {
            throw ProjectErrorCode.BIZ_OWNER_REQUIRED.of();
        }
        Long customerId = customerOf(req, current);
        List<String> pool = customerId == null ? List.of()
                : ProjectMapping.csvNameList(refMapper.customerOwners(customerId));
        String kept = customerChanged || current == null ? null : current.getBizOwners();
        List<String> outside = outside(names, pool, kept);
        if (outside.isEmpty()) {
            return;
        }
        // 唯一的候选就是库里现值 —— 要写新面孔的话病根不在这张表单上，回话得指对门
        if (pool.isEmpty()) {
            throw ProjectErrorCode.BIZ_POOL_UNAVAILABLE.of(customerId == null
                    ? ProjectConstants.BIZ_POOL_NO_CUST
                    : ProjectConstants.BIZ_POOL_EMPTY);
        }
        throw ProjectErrorCode.BIZ_OWNER_NOT_IN_POOL.of(String.join(ProjectConstants.SEP_DUNHAO, outside));
    }

    /** 项目助理非必填，但写了就必须是 pa 角色的启用账号 (候选口径与服务端判定同一份名单) */
    private void requireAssistants(ProjectSaveRequest req, PrjProjectEntity current, ProjectPersonnel.Plan plan) {
        if (req.assistants() == null) {
            return;
        }
        List<String> names = ProjectMapping.nameList(plan.assistantsJson());
        List<String> outside = outside(names, ProjectMapping.normalizeExternal(refMapper.assistantNames()),
                current == null ? null : current.getAssistants());
        if (!outside.isEmpty()) {
            throw ProjectErrorCode.ASSISTANT_NOT_IN_POOL.of(String.join(ProjectConstants.SEP_DUNHAO, outside));
        }
    }

    /**
     * 这次要写的新面孔 = 名单里既不在候选池、也不在库里现值的那些人。
     *
     * <p>库里现值一并算候选，是与前端 {@code bizOptions(customer, keep)} / {@code withKeep} 逐字同口径：
     * 挂在行上的人后来从客户名单里掉了 (或那个账号被停用)，一次「只改个名称」的保存不许把整行判成不可保存 ——
     * 那正是本仓「成组校验只复查被改动的行，未改动的存量脏值放行」的既有戒律。新加的人照旧必须在池里。</p>
     */
    private static List<String> outside(List<String> names, List<String> pool, String storedJson) {
        List<String> kept = ProjectMapping.nameList(storedJson);
        List<String> out = new ArrayList<>();
        for (String name : names) {
            if (!pool.contains(name) && !kept.contains(name) && !out.contains(name)) {
                out.add(name);
            }
        }
        return out;
    }

    /** 归属客户：请求带了用请求的 (更新会整行覆盖客户)，没带则按库里现值判 */
    private static Long customerOf(ProjectSaveRequest req, PrjProjectEntity current) {
        Long fromReq = ProjectMapping.parseSup(req.customer());
        return fromReq != null ? fromReq : (current == null ? null : current.getCustomerId());
    }

}
