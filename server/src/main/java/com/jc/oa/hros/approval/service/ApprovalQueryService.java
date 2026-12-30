package com.jc.oa.hros.approval.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.role.RoleKeySource;
import com.jc.oa.common.supplier.SupplierAccountSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalCandidateView;
import com.jc.oa.hros.approval.dto.ApprovalDetailView;
import com.jc.oa.hros.approval.dto.ApprovalFormView;
import com.jc.oa.hros.approval.dto.ApprovalPatchCardUsageView;
import com.jc.oa.hros.approval.dto.ApprovalStepView;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.dto.ApprovalEntityCandidateView;
import com.jc.oa.hros.approval.mapper.ApprovalAttendanceRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalFinRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalProjectRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalCustomTypeMapper;
import com.jc.oa.hros.approval.mapper.ApprovalFormMapper;
import com.jc.oa.hros.approval.mapper.ApprovalStepMapper;
import com.jc.oa.hros.approval.mapper.ApprovalSystemRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalUserRefMapper;
import com.jc.oa.hros.approval.mapping.ApprovalMapping;
import com.jc.oa.hros.org.service.OrgDepartmentQueryService;
import com.jc.oa.hros.org.service.OrgJobPositionQueryService;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;

/**
 * 审批读服务: 待我审批 / 我发起的 / 已处理 三分页 + 详情 (含审批链轨迹)。
 * 一期读侧「按当前会话过滤」全部在域内查询完成 (policy readAcl 与 org/personnel 同登
 * scope=all —— 用户隔离是谓词级不是闸级, 差异登记 approval.md 回填);
 * 详情可见人 = 发起人 ∪ 链上任一审批人 ∪ admin 基线, 其余 APR-1060。
 * 人名走 ApprovalUserRefMapper 全量单查拼列 (红线 D19b 维表反查口径)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ApprovalQueryService {

    private final ApprovalFormMapper formMapper;
    private final ApprovalStepMapper stepMapper;
    private final ApprovalUserRefMapper userRefMapper;
    private final ApprovalAttendanceRefMapper attendanceRefMapper;
    private final ApprovalCustomTypeMapper customTypeMapper;
    private final ApprovalProjectRefMapper projectRefMapper;
    private final ApprovalFinRefMapper finRefMapper;
    private final ApprovalSystemRefMapper systemRefMapper;
    private final RoleViewSource roles;
    private final RoleKeySource roleKeys;
    private final SupplierAccountSource supplierAccounts;
    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgJobPositionQueryService jobPositionQueryService;
    private final ApprovalPatchCardRuleValidator patchCardRuleValidator;

    /** 详情 = 单据 + 链轨迹 (seq 升序); 查无 APR-1001, 非相关人 APR-1060 */
    public ApprovalDetailView detail(Long id) {
        return detail(id, null);
    }

    /** 详情 (带发起口规则提示; 写端点 apply 回显用, 读端点传 null) */
    public ApprovalDetailView detail(Long id, String hint) {
        ApprovalFormEntity form = ApprovalErrorCode.FORM_NOT_FOUND.require(findOrNull(id));
        List<ApprovalStepEntity> chain = stepsOf(form.getId());
        requireParticipant(form, chain);
        Map<Long, String> names = userNames();
        List<ApprovalStepView> stepViews = chain.stream()
                .map(s -> ApprovalMapping.stepView(s, names.get(s.getApproverUserId())))
                .toList();
        return new ApprovalDetailView(toFormView(form, names), stepViews, hint);
    }

    /** 单行 (可空语义方法: null = 不存在/已删/id 非数字, 调用方按场景折业务码) */
    public ApprovalFormEntity findOrNull(Long id) { return id == null ? null : formMapper.selectById(id); }

    /** 自定义类型名映射 (formType→名; 包内列表读服务共用) */
    Map<Integer, String> customNames() {
        return customTypeMapper.listAll().stream()
                .collect(Collectors.toMap(ApprovalCustomTypeEntity::getFormType,
                        t -> t.getName() == null ? OaConstants.EMPTY : t.getName(), (a, b) -> a));
    }

    /** 类型名解析口 (D6 名称全局单源; 通知等跨出口共用 —— 内置读枚举, 自建读库行) */
    public String typeTextOf(Integer formType) { return ApprovalMapping.typeTextOf(formType, customNames()); }

    /** 链轨迹行 (seq 升序; 写端点动作前后组装共用) */
    public List<ApprovalStepEntity> stepsOf(Long formId) {
        return stepMapper.selectList(Wrappers.<ApprovalStepEntity>lambdaQuery()
                .eq(ApprovalStepEntity::getFormId, formId)
                .orderByAsc(ApprovalStepEntity::getSeq));
    }

    /** 单据行视图 (私有组装; 名单缺失折空串) */
    private ApprovalFormView toFormView(ApprovalFormEntity form, Map<Long, String> names) {
        return ApprovalMapping.formView(form, names.get(form.getApplicantUserId()), customNames());
    }

    /** sys_user 未删账号 id→显示名 映射 (ArchUnit 零 Map 出参: 只包内共享) */
    Map<Long, String> userNames() {
        return userRefMapper.activeUsers().stream()
                .collect(Collectors.toMap(ApprovalUserRefMapper.UserRow::userId,
                        ApprovalUserRefMapper.UserRow::nickname, (a, b) -> a));
    }

    /** 可用账号 id 集 (未删 + 启用; 发起/交接选人闸消费 —— 停用号不能登录, 入链即死档) */
    public Set<Long> activeUserIds() {
        return userRefMapper.activeUsers().stream()
                .filter(ApprovalUserRefMapper.UserRow::enabled)
                .map(ApprovalUserRefMapper.UserRow::userId)
                .collect(Collectors.toSet());
    }

    /** 项目候选 (段 B 实体候选窄端点: 登录即可读, id+name 两键零业务字段 —— 表单候选
     *  不等于数据权限; 候选域暂定全部未终止项目, 收窄为仅本人参与改 RefMapper 谓词即可) */
    public List<ApprovalEntityCandidateView> projectCandidates() {
        return projectRefMapper.projectCandidates().stream()
                .map(r -> new ApprovalEntityCandidateView(r.id(), r.name()))
                .toList();
    }

    /** 公司账户候选 (同上; name 脱敏尾号 —— 完整账号是 coAccounts 读键 finance 档字段) */
    public List<ApprovalEntityCandidateView> coAccountCandidates() {
        return finRefMapper.coAccountCandidates().stream()
                .map(r -> new ApprovalEntityCandidateView(r.id(), r.name()))
                .toList();
    }

    /** 基地候选 (基地业务组件窄端点: 登录即可读, id+name 两键零业务字段; 未删全量,
     *  停用基地不摘 —— 与发起口存在性闸同口径, 停用基地在途单重提仍应过) */
    public List<ApprovalEntityCandidateView> baseCandidates() {
        return systemRefMapper.baseCandidates().stream()
                .map(r -> new ApprovalEntityCandidateView(r.id(), r.name()))
                .toList();
    }

    /** 审批人候选 (V162: 登录即可读; 未删账号 id+显示名+启用位, 选人下拉/交接共用;
     *  2026-11-08 行扩角色代理与供应商归属 —— 角色走 RoleKeySource 单源解析、
     *  供应商归属走 SupplierAccountSource 单源, 兼作 biz 选人候选单源;
     *  2026-11-13 生产修复: 演示种子账号按 remark 前缀排除出候选;
     *  刀1 选人统一: 行扩绑定档案三列 + 部门/职务两键 (维名/字典名 org 域服务反查拼, 无档案 = null)) */
    public List<ApprovalCandidateView> candidates() {
        RoleKeySource.RoleKeysSnapshot roleSnap = roleKeys.snapshot();
        Map<Long, SupplierAccountSource.SupplierRef> supByUser = new LinkedHashMap<>();
        for (SupplierAccountSource.SupplierRef ref : supplierAccounts.supplierRefs()) {
            supByUser.put(ref.userId(), ref);
        }
        Map<Long, String> departmentNames = departmentQueryService.nameById();
        Map<Long, String> jobPositionNames = jobPositionQueryService.list().stream().collect(Collectors.toMap(v -> v.id(), v -> v.name(), (a, b) -> a));
        return userRefMapper.candidates(OaConstants.DEMO_REMARK_PREFIX).stream()
                .map(r -> {
                    boolean supplier = r.userType() != null && r.userType() == 1; SupplierAccountSource.SupplierRef sup = supByUser.get(r.userId());
                    return new ApprovalCandidateView(r.userId(), r.username(), r.displayName(), r.enabled(),
                            roleSnap.keyOf(r.userId()), roleSnap.nameOf(r.userId()),
                            supplier ? ApprovalConstants.USER_TYPE_SUPPLIER : ApprovalConstants.USER_TYPE_INTERNAL,
                            sup == null ? null : sup.code(),
                            r.employeeId(), r.empName(), r.workStatus(), r.departmentId(), departmentNames.get(r.departmentId()),
                            r.jobPositionId(), jobPositionNames.get(r.jobPositionId()));
                })
                .toList();
    }

    /** 当前会话用户 id (ActorUtils 读侧单源; Security 链保证已登录, 读谓词与写侧申请人同源, 禁前端传) */
    public Long currentUserId() {
        return ActorUtils.idOrNull();
    }

    /**
     * 补卡月度用量 (发起页「本月已补 N/M 次」): workDate 空/非法 = 当前自然月;
     * 口径与发起闸同源 (ApprovalPatchCardRuleValidator.usageOf 委托单点)。
     */
    public ApprovalPatchCardUsageView patchCardUsage(String workDate) {
        LocalDate date = OaTime.parseDate(workDate);
        String yearMonth = (date == null ? OaTime.today() : date).format(OaTime.MONTH);
        return patchCardRuleValidator.usageOf(currentUserId(), yearMonth);
    }

    /** 单人显示名 (V145 通知/随签留痕用; 全量映射的单值门面, 缺失折空串) */
    public String nicknameOf(Long userId) {
        if (userId == null) {
            return OaConstants.EMPTY;
        }
        return userNames().getOrDefault(userId, OaConstants.EMPTY);
    }

    /** 申请人班次工时 (V145 时长折算基准; 桥接/挂组/班次任一缺失 = null, 折算侧兜 8h) */
    public BigDecimal shiftHoursOf(Long sysUserId) {
        ApprovalAttendanceRefMapper.ShiftHoursRow row =
                sysUserId == null ? null : attendanceRefMapper.shiftHoursOf(sysUserId);
        return row == null ? null : row.workHours();
    }

    /** 详情可见闸: 发起人 / 链上任一审批人 / admin 基线; 其余一律 APR-1060 */
    private void requireParticipant(ApprovalFormEntity form, List<ApprovalStepEntity> chain) {
        Long me = currentUserId();
        if (PermissionConstants.ADMIN.equals(roles.current().base())) {
            return;
        }
        if (me != null && me.equals(form.getApplicantUserId())) {
            return;
        }
        boolean onChain = chain.stream().anyMatch(s -> s.getApproverUserId().equals(me));
        if (!onChain) {
            throw ApprovalErrorCode.VIEW_FORBIDDEN.of();
        }
    }

    /** id→单据 map (批量回读; 包内列表读服务共用) */
    Map<Long, ApprovalFormEntity> formsById(List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return formMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(ApprovalFormEntity::getId, f -> f));
    }
}
