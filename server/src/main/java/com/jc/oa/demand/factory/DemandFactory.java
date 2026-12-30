package com.jc.oa.demand.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.code.CodeNumbers;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.dto.DemandAttachRequest;
import com.jc.oa.demand.entity.DemandCommentEntity;
import com.jc.oa.demand.entity.DemandLogEntity;
import com.jc.oa.demand.entity.DemandMainEntity;
import com.jc.oa.demand.enums.DemandLogActionEnum;
import com.jc.oa.demand.enums.DemandStatusEnum;
import com.jc.oa.demand.mapper.DemandMainMapper;
import com.jc.oa.demand.mapper.DemandUserRefMapper;
import com.jc.oa.demand.service.DemandValidator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 需求域写路径工厂: 单号发号 + 实体/流水/留言造行 (new+set 集中, 读路径视图在 Mapping)。
 *
 * <p>单号 {@code XQ-YYYYMMDD-NNN} = 当日 max+1 (CodeNumbers 共享算法, 日期段 OaTime.YYYYMMDD
 * 单源); 撞唯一由 WriteService 存档点回滚重取, 重试上限后 DEMAND-1012。流水/留言 append-only,
 * 只造 insert 行不造改删。</p>
 */
@Component
@RequiredArgsConstructor
public class DemandFactory {

    private final DemandMainMapper mainMapper;

    /** 需求 id (JSON 串入参; 空/非数字按「不存在」拒) */
    public long id(String raw) {
        Long value = OaTexts.longOr(OaTexts.blankToNull(OaTexts.trim(raw)), null);
        if (value == null) {
            throw CommonErrorCode.NOT_FOUND.of();
        }
        return value;
    }

    /** 会话人显示名快照 (nickname 空折 username, 均空兜空串) */
    public static String nameOf(LoginPrincipal actor) {
        return OaTexts.text(OaTexts.firstNonBlank(actor.nickname(), actor.username()));
    }

    /** 当日下一个单号 (已用号取当日前缀全量, 前导数字 max+1 补三位) */
    public String nextCode() {
        String day = OaTime.YYYYMMDD.format(OaTime.today());
        String prefix = String.format(DemandConstants.FMT_CODE_PREFIX, day);
        List<String> used = mainMapper.codesByPrefix(prefix);
        return String.format(DemandConstants.FMT_CODE, day, CodeNumbers.maxSuffix(prefix, used) + 1);
    }

    /** 新建需求行 (单号由发号重试段最后写入; 提交人/受理人姓名即当时快照) */
    public DemandMainEntity created(Long submitterId, String submitterName,
            DemandUserRefMapper.PersonRow handler, DemandValidator.Form form, boolean proxy) {
        DemandMainEntity entity = new DemandMainEntity();
        entity.setTitle(form.title());
        entity.setDescription(form.description());
        entity.setCategory(form.category());
        entity.setPriority(form.priority());
        entity.setDueDate(form.dueDate());
        entity.setSubmitterUserId(submitterId);
        entity.setSubmitterName(submitterName);
        entity.setHandlerUserId(handler.userId());
        entity.setHandlerName(handler.displayName());
        entity.setStatus(DemandStatusEnum.PENDING.code());
        entity.setSubmittedAt(OaTime.now());
        entity.setProxy(proxy);
        entity.setAttachments(attachmentsJson(form.attachments()));
        return entity;
    }

    /** 附件元数据 JSONB 快照 [{id,name,size,type,path}] (项数/path 闸在 Validator) */
    public static String attachmentsJson(List<DemandAttachRequest> items) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (DemandAttachRequest item : items == null ? List.<DemandAttachRequest>of() : items) {
            if (item == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put(DemandConstants.KEY_ID, OaTexts.text(item.id()));
            row.put(DemandConstants.KEY_NAME, OaTexts.text(item.name()));
            row.put(DemandConstants.KEY_SIZE, item.size());
            row.put(DemandConstants.KEY_TYPE, OaTexts.text(item.type()));
            row.put(DemandConstants.KEY_PATH, OaTexts.trim(item.path()));
            rows.add(row);
        }
        return OaJsonb.write(rows);
    }

    /** 流水行 (from/to 空 = 非迁移动作; adminOverride 只由代操作置真) */
    public DemandLogEntity log(Long demandId, DemandLogActionEnum action, Integer from, Integer to,
            LoginPrincipal actor, boolean adminOverride, String note) {
        DemandLogEntity entity = new DemandLogEntity();
        entity.setDemandId(demandId);
        entity.setAction(action.code());
        entity.setFromStatus(from);
        entity.setToStatus(to);
        entity.setOperatorUserId(actor.userId());
        entity.setOperatorName(nameOf(actor));
        entity.setAdminOverride(adminOverride);
        entity.setNote(note);
        return entity;
    }

    /** 留言行 (append-only; 留言人 = 会话人快照) */
    public DemandCommentEntity comment(Long demandId, LoginPrincipal actor, String content) {
        DemandCommentEntity entity = new DemandCommentEntity();
        entity.setDemandId(demandId);
        entity.setUserId(actor.userId());
        entity.setUserName(nameOf(actor));
        entity.setContent(content);
        return entity;
    }
}