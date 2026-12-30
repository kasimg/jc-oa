package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.PositionDisableRequest;
import com.jc.oa.hros.org.dto.PositionReEnableRequest;
import com.jc.oa.hros.org.dto.PositionView;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.enums.OrgPositionStatusEnum;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位生命周期写服务: 停用 (status 1→2 + 可选停用日期/原因) 与改名式还原 (2→1)。
 * 原站 disable 只需 id 且重复停用仍成功 (§7.3 seq=144~150), 故停用幂等、每次写留痕;
 * re_enable 必填 name 且须与当前名一致 (名称闸, 不一致 ORG-1078), 未停用即 ORG-1079。
 * 留痕原句形态: 「kasim停用了岗位探测岗位开发」(history/list 实测, 不带日期)。
 */
@Service
@RequiredArgsConstructor
public class OrgPositionLifecycleWriteService {

    private final OrgPositionMapper positionMapper;
    private final OrgPositionQueryService queryService;
    private final OrgPositionHistoryWriteService historyWriteService;

    /** POST /api/org/position/disable: closeDate/closeReason 均可空; 已停用可再次停用 */
    @Transactional
    public PositionView disable(PositionDisableRequest req) {
        OrgPositionEntity current = requirePosition(req.id());
        LocalDate closeDate = parseOptionalDate(req.closeDate());
        String closeReason = OaTexts.trim(req.closeReason());
        positionMapper.update(null, Wrappers.<OrgPositionEntity>lambdaUpdate()
                .eq(OrgPositionEntity::getId, current.getId())
                .set(OrgPositionEntity::getStatus, OrgPositionStatusEnum.DISABLED.code())
                .set(OrgPositionEntity::getCloseDate, closeDate)
                .set(OrgPositionEntity::getCloseReason, closeReason));
        String actor = ActorUtils.nicknameOrSystem();
        historyWriteService.record(current.getId(), String.format(
                OrgConstants.HISTORY_POSITION_DISABLE, actor, OaTexts.text(current.getName())));
        return queryService.toView(requireRow(current.getId()));
    }

    /** POST /api/org/position/re-enable: name 须与当前名一致; 清停用周期, 启用日期保持原值 */
    @Transactional
    public PositionView reEnable(PositionReEnableRequest req) {
        OrgPositionEntity current = requirePosition(req.id());
        if (!Integer.valueOf(OrgPositionStatusEnum.DISABLED.code()).equals(current.getStatus())) {
            throw OrgErrorCode.POSITION_NOT_DISABLED.of();
        }
        if (!OaTexts.trim(req.name()).equals(OaTexts.text(current.getName()))) {
            throw OrgErrorCode.POSITION_REOPEN_NAME_MISMATCH.of();
        }
        positionMapper.update(null, Wrappers.<OrgPositionEntity>lambdaUpdate()
                .eq(OrgPositionEntity::getId, current.getId())
                .set(OrgPositionEntity::getStatus, OrgPositionStatusEnum.OPEN.code())
                .set(OrgPositionEntity::getCloseDate, null)
                .set(OrgPositionEntity::getCloseReason, OaConstants.EMPTY));
        String actor = ActorUtils.nicknameOrSystem();
        historyWriteService.record(current.getId(), String.format(
                OrgConstants.HISTORY_POSITION_ENABLE, actor, OaTexts.text(current.getName())));
        return queryService.toView(requireRow(current.getId()));
    }

    /** 停用日期可空; 传了须 yyyy-MM-dd (ORG-1080) */
    private static LocalDate parseOptionalDate(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw OrgErrorCode.POSITION_CLOSE_DATE_INVALID.of();
        }
        return date;
    }

    private OrgPositionEntity requirePosition(String rawId) {
        return OrgErrorCode.POSITION_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(rawId)));
    }

    private OrgPositionEntity requireRow(Long id) {
        return OrgErrorCode.POSITION_NOT_FOUND.require(positionMapper.selectById(id));
    }
}
