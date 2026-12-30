package com.jc.oa.demand.service;

import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.demand.DemandErrorCode;
import com.jc.oa.demand.dto.DemandAttachRequest;
import com.jc.oa.demand.dto.DemandCreateRequest;
import com.jc.oa.demand.dto.DemandEditRequest;
import com.jc.oa.demand.dto.DemandProxyCreateRequest;
import com.jc.oa.demand.dto.DemandVerifyRequest;
import com.jc.oa.demand.entity.DemandMainEntity;
import com.jc.oa.demand.enums.DemandStatusEnum;
import com.jc.oa.demand.mapper.DemandDictRefMapper;
import com.jc.oa.demand.mapper.DemandMainMapper;
import com.jc.oa.demand.mapper.DemandUserRefMapper;
import com.jc.oa.demand.service.support.DemandFieldRules;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 需求写链规则闸 (红线 I 节 24: 多行规则外置): 入参值域 + 状态/当事人闸集中在本类。
 *
 * <p>三类规则: ① 文本与形状 (标题/描述/说明/理由/留言限长, 附件 ≤5 且 path 必填,
 * 分类命中 demandCat 字典, 受理人存在且启用, 评分 1~5); ② 状态机闸 (终态先拒 1010,
 * 其余非法迁移 1002, 条件更新 0 行时按最新状态出码); ③ 当事人闸 (受理类只认受理人或
 * 管理点, 提交人侧只认提交人, 留言只认当事人)。错误出口全走域 ErrorCode。</p>
 */
@Component
@RequiredArgsConstructor
public class DemandValidator {

    private final DemandDictRefMapper dictRef;
    private final DemandUserRefMapper userRef;

    /** 归一后的表单面 (创建/编辑/代录同形; 附件在 Factory 序列化为 JSONB) */
    public record Form(String title, String description, String category, int priority,
            LocalDate dueDate, List<DemandAttachRequest> attachments) {
    }

    /** 归一后的验收评分面 (四维 + 综合分 + 验收意见) */
    public record Rating(int speed, int professional, int communication, int overall,
            BigDecimal avg, String acceptNote) {
    }

    public Form form(DemandCreateRequest req) {
        return DemandFieldRules.form(req.title(), req.description(), req.category(),
                req.priority(), req.dueDate(), req.attachments(), dictRef);
    }

    public Form form(DemandEditRequest req) {
        return DemandFieldRules.form(req.title(), req.description(), req.category(),
                req.priority(), req.dueDate(), req.attachments(), dictRef);
    }

    public Form form(DemandProxyCreateRequest req) {
        return DemandFieldRules.form(req.title(), req.description(), req.category(),
                req.priority(), req.dueDate(), req.attachments(), dictRef);
    }

    public String handleNote(String raw) {
        return DemandFieldRules.handleNote(raw);
    }

    public String reason(String raw) {
        return DemandFieldRules.reason(raw);
    }

    public String comment(String raw) {
        return DemandFieldRules.comment(raw);
    }

    public String category(String raw) {
        return DemandFieldRules.category(raw, dictRef);
    }

    public DemandUserRefMapper.PersonRow handler(String raw) {
        return DemandFieldRules.handler(raw, userRef);
    }

    public DemandUserRefMapper.PersonRow submitter(String raw) {
        return DemandFieldRules.submitter(raw, userRef);
    }

    public int priority(Integer raw) {
        return DemandFieldRules.priority(raw);
    }

    public LocalDate dueDate(String raw) {
        return DemandFieldRules.dueDate(raw);
    }

    public int workload(Integer raw) {
        return DemandFieldRules.workload(raw);
    }

    public Rating ratings(DemandVerifyRequest req) {
        return DemandFieldRules.ratings(req);
    }

    /** 编辑闸: 终态 1010 → 非提交人 1002 → 受理后 1003 */
    public void requireEditable(DemandMainEntity current, Long actorId) {
        DemandStatusEnum status = statusOf(current);
        if (status != null && status.isClosed()) {
            throw DemandErrorCode.CLOSED.of();
        }
        if (!Objects.equals(current.getSubmitterUserId(), actorId)) {
            throw DemandErrorCode.BAD_TRANSITION.of();
        }
        if (status != DemandStatusEnum.PENDING) {
            throw DemandErrorCode.EDIT_LOCKED.of();
        }
    }

    /** 编辑条件更新结果闸: 0 行 = 期间被受理/关闭, 按最新状态出码 */
    public void requireEdited(int rows, DemandMainMapper mapper, Long id, Long actorId) {
        if (rows > 0) {
            return;
        }
        requireEditable(mapper.selectById(id), actorId);
        throw DemandErrorCode.BAD_TRANSITION.of();
    }

    /** 状态闸: 终态任何操作先拒 DEMAND-1010, 非终态状态不符拒 DEMAND-1002 */
    public void requireStatus(DemandMainEntity current, DemandStatusEnum expected) {
        DemandStatusEnum status = statusOf(current);
        if (status != null && status.isClosed()) {
            throw DemandErrorCode.CLOSED.of();
        }
        if (status != expected) {
            throw DemandErrorCode.BAD_TRANSITION.of();
        }
    }

    /** 受理类闸 (状态 + 受理人/管理点), 返回是否 admin 代操作 */
    public boolean gateHandler(DemandMainEntity current, DemandStatusEnum expected, Long actorId,
            boolean manager) {
        requireStatus(current, expected);
        if (!manager && !Objects.equals(current.getHandlerUserId(), actorId)) {
            throw DemandErrorCode.NOT_HANDLER.of();
        }
        return manager && !Objects.equals(current.getHandlerUserId(), actorId);
    }

    /** 提交人侧闸 (状态 + 只认提交人) */
    public void gateSubmitter(DemandMainEntity current, DemandStatusEnum expected, Long actorId) {
        requireStatus(current, expected);
        if (!Objects.equals(current.getSubmitterUserId(), actorId)) {
            throw DemandErrorCode.BAD_TRANSITION.of();
        }
    }

    /** 撤回闸 (状态 + 提交人或管理点), 返回是否 admin 代操作 */
    public boolean gateSubmitterOrManager(DemandMainEntity current, DemandStatusEnum expected,
            Long actorId, boolean manager) {
        requireStatus(current, expected);
        if (!manager && !Objects.equals(current.getSubmitterUserId(), actorId)) {
            throw DemandErrorCode.BAD_TRANSITION.of();
        }
        return manager && !Objects.equals(current.getSubmitterUserId(), actorId);
    }

    /** 留言闸 (终态拒 1010 + 只认当事人) */
    public void gateParticipant(DemandMainEntity current, Long actorId) {
        DemandStatusEnum status = statusOf(current);
        if (status != null && status.isClosed()) {
            throw DemandErrorCode.CLOSED.of();
        }
        if (!Objects.equals(current.getSubmitterUserId(), actorId)
                && !Objects.equals(current.getHandlerUserId(), actorId)) {
            throw DemandErrorCode.BAD_TRANSITION.of();
        }
    }

    /**
     * 条件更新结果闸 (防并发双迁移): 0 行 = 期间被别的事务迁移过 —— 按最新状态出码
     * (终态 1010 / 其余 1002), 重读仍为期望状态属不可达, 兜底同拒 1002, 不落半行。
     */
    public void requireUpdated(int rows, DemandMainMapper mapper, Long id, DemandStatusEnum from) {
        if (rows > 0) {
            return;
        }
        requireStatus(mapper.selectById(id), from);
        throw DemandErrorCode.BAD_TRANSITION.of();
    }

    private static DemandStatusEnum statusOf(DemandMainEntity current) {
        return DemandStatusEnum.ofCode(CommonErrorCode.NOT_FOUND.require(current).getStatus());
    }
}