package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.entity.SettleCustomerFinanceGrantEntity;
import com.jc.oa.settle.mapper.SettleCustomerFinanceGrantMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapper.SettleRefMapper;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import static com.jc.oa.common.base.OaTexts.text;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;

/**
 * 结算申请「商务审批」节点的行级资格 (/ 权限闸口 L2 / 甲方 0924-2#2「该节点原先拥有商务权限即可审批
 * → 改为必须项目的商务负责人审批」+ 口头需求②后半「项目没设商务负责人也能审批，需要强校验」)。
 *
 * <p>判的是<b>状态迁移</b>而不是「通过去哪」：闸挂在「要离开待商务审批这一步」的<b>通过</b>动作上，
 * 不写死下一格是谁 —— 审批链顺序改过不止一次 (原站 0924-01 曾把财务提到供应商确认之前；本仓 server
 * 推进一直是 V15 值域序 商务→供应商→总经办→财务 链尾，前端 C4 起照此同源)，把目标状态
 * 列举出来的写法下次再改链就漏一格。</p>
 *
 * <p><b>驳回不过这道闸</b> (只咬「批准往前推」那一步)：驳回的语义是退回发起人，不是「这一格我认了」，
 * 甲方那句「必须项目的商务负责人审批」指的就是往前推。商务角色自 V328 起持 {@code settle.reject} 点
 * (整批流转刀)，但驳回仍不纳入行级资格 —— 「项目没配商务负责人」的单不应被锁成除 admin 外既没人能批、
 * 也没人能退；驳回本身由写闸的功能点判。</p>
 *
 * <p>候选人展示早就由 {@code projBizOwners(项目)} 喂给前端时间轴 (本仓 src/biz/settle.ts 的
 * {@code ApplyFlowCtx.bizOwners})，那一半只是给人看的；<b>按钮能点不等于有资格点</b>，直发
 * {@code /api/settle/pass} 改状态照样能过，所以执行侧必须在服务端再判一次。名单口径与展示侧同源
 * (V33 段① 的 {@code biz_owners} + 单值兼容格 {@code biz_owner}，存量老行只有后者)。</p>
 *
 * <p>审批人认<b>会话显示名</b>，不认请求体里的 who —— who 是门户供应商节点的业务字段 (main 联系人，
 * {@link SettleWhoGuard})，拿它来判定这一关等于让调用方自报「我是哪个商务」，落痕的人也会是那个自报的名
 * (要的就是「记谁批的」与「判谁有资格」是同一个人)。</p>
 *
 * <p>admin 基线豁免拦截 (甲方要的是业务角色各归各位，把管理员也关在外面等于没人能救一张配坏了的单)，
 * 但<b>留痕仍记实际审批人</b>：豁免只放开判定，不改写操作人。</p>
 */
@Component
@RequiredArgsConstructor
public class SettleBizApproveGate {

    private final SettleProjectRefMapper projectMapper;
    private final SettleRefMapper refMapper;
    private final RoleViewSource roleViews;
    private final SettleCustomerFinanceGrantMapper grantMapper;

    /**
     * 客户结算业务闸 (STL-0041): admin 基线放行; 项目商务负责人名单 (biz_owners/biz_owner) 放行;
     * 财务基线且该项目有显式客户结算授权 (settle_customer_finance_grant) 放行;
     * 供应商会话/空名/其余角色一律拒。读口与保存写口共用此单点。
     */
    public void requireBizViewer(Long projectId) {
        RoleView role = roleViews.current();
        if (isAdmin(role) || grantedFinance(role, projectId)) {
            return;
        }
        if (isSupplier(role)) {
            throw SettleErrorCode.CUSTOMER_BIZ_ONLY.of();
        }
        String me = OaTexts.trim(SettleSession.currentName());
        if (isBizOwner(me, projectId)) {
            return;
        }
        throw SettleErrorCode.CUSTOMER_BIZ_ONLY.of();
    }

    private static boolean isAdmin(RoleView role) {
        return role != null && PermissionConstants.ADMIN.equals(role.base());
    }

    private static boolean isSupplier(RoleView role) {
        return role != null && role.supplierSession();
    }

    private boolean isBizOwner(String me, Long projectId) {
        return OaTexts.hasText(me) && bizOwners(projectId).contains(me);
    }

    /** 商务退回操作资格 (admin 基线豁免或该项目商务负责人; 供应商会话 false) */
    public boolean canBizReturn(Long projectId, RoleView role) {
        if (role == null || isSupplier(role)) {
            return false;
        }
        if (isAdmin(role)) {
            return true;
        }
        return isBizOwner(OaTexts.trim(role.nickname()), projectId);
    }

    /** 财务基线 + 该项目显式授权才放行 (财务身份本身不代表全部项目授权) */
    private boolean grantedFinance(RoleView role, Long projectId) {
        if (role == null || projectId == null || !PermissionConstants.BASE_FINANCE.equals(role.base())) {
            return false;
        }
        Long userId = SettleSession.currentId();
        if (userId == null) {
            return false;
        }
        return grantMapper.selectCount(Wrappers.<SettleCustomerFinanceGrantEntity>lambdaQuery()
                .eq(SettleCustomerFinanceGrantEntity::getProjectId, projectId)
                .eq(SettleCustomerFinanceGrantEntity::getUserId, userId)) > 0;
    }

    /** 判定并回这一关的审批人显示名 (= 落留痕的操作人)；不合格即 STL-0007 + 指路文案 */
    public String approver(Long projectId) {
        String me = OaTexts.trim(SettleSession.currentName());
        if (PermissionConstants.ADMIN.equals(roleViews.current().base())) {
            return me;
        }
        Set<String> owners = bizOwners(projectId);
        if (owners.isEmpty()) {
            throw SettleErrorCode.BIZ_APPROVE_NOBODY.of();
        }
        if (!owners.contains(me)) {
            throw SettleErrorCode.BIZ_APPROVE_NOT_OWNER
                    .of(me.isEmpty() ? SettleConstants.BIZ_GATE_ANON : me, String.join(SettleConstants.SEP_DUNHAO, owners));
        }
        return me;
    }

    /**
     * 发起闸 (STL-0026, 2026-10-29): <b>没有可投递的商务负责人</b>的单发出来就是哑单 —— 通知受众
     * 解析空 = 站内信/推送全静默, 商务格也可能无人能过 ({@code approver} 的 STL-0013 只救审批侧,
     * 单已在链上卡死)。create/draft-submit/resubmit 三口源头拒 (草稿一体, 照 STL-0020 先例);
     * 拍板「无效业务数据不应该存在」, 不做下游告警。判据走 {@link #resolvableOwnerIds}:
     * V178 库闸已保名单非空, 真哑单形状是名单里的人全停用/失效 (显示名对不上启用账号)。
     */
    public void requireOwnerForCreate(Long projectId) {
        if (resolvableOwnerIds(projectId).isEmpty()) {
            throw SettleErrorCode.BIZ_OWNER_REQUIRED.of();
        }
    }

    /**
     * 商务负责人中<b>可投递</b>的启用账号 id 集: 名单 (bizOwners) ∩ 启用账号昵称反查。
     * 通知受众 ({@code SettleBizOwnerAudienceSource}) 与发起闸同源消费 —— 收件人与「算不算哑单」
     * 永不分叉; 名单里没有对应账号的人自然不进集 (他本来也无权审批)。
     */
    public List<Long> resolvableOwnerIds(Long projectId) {
        Set<String> owners = bizOwners(projectId);
        if (owners.isEmpty()) {
            return List.of();
        }
        List<Long> out = new ArrayList<>();
        for (SettleRefMapper.UserNameRef row : refMapper.activeUserNames()) {
            if (owners.contains(OaTexts.text(row.uname()))) {
                out.add(row.uid());
            }
        }
        return out;
    }

    /**
     * 项目的商务负责人名单：数组列优先、单值兼容格一并认 (老行只有 {@code biz_owner})。
     * 项目查不到 (已删/悬空) 与名单为空同一个方向 —— 判不出归属就不放行，与 「判不出子集不许写」同边。
     * public: 通知受众 {@code SettleBizOwnerAudienceSource} 复用同一名单, 审批闸与收件人不分叉。
     */
    public Set<String> bizOwners(Long projectId) {
        SettleProjectRefMapper.BizRef project = projectId == null ? null : projectMapper.byId(projectId);
        return project == null ? new LinkedHashSet<>() : ownersOf(project);
    }

    /** 批量版名单 (项目 id 集 → 各自商务负责人名单, 一次查): 行集裁行禁逐行 N+1, 与单查同一解析 */
    Map<Long, Set<String>> bizOwnersOf(Collection<Long> projectIds) {
        Map<Long, Set<String>> out = new LinkedHashMap<>();
        if (projectIds == null || projectIds.isEmpty()) {
            return out;
        }
        for (SettleProjectRefMapper.BizRef project : projectMapper.bizByIds(List.copyOf(projectIds))) {
            out.put(project.pid(), ownersOf(project));
        }
        return out;
    }

    private static Set<String> ownersOf(SettleProjectRefMapper.BizRef project) {
        Set<String> out = new LinkedHashSet<>();
        for (String name : OaJsonb.readStrList(text(project.pbiz()))) {
            add(out, name);
        }
        add(out, text(project.pbiz1()));
        return out;
    }

    private static void add(Set<String> out, String name) {
        String raw = name == null ? EMPTY : OaTexts.trim(name);
        if (!raw.isEmpty()) {
            out.add(raw);
        }
    }

}
