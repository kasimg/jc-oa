package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelProps;
import com.jc.oa.hros.personnel.PersonnelEntryFormKeys;
import com.jc.oa.hros.personnel.PersonnelEntryFormTexts;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.dto.EntryLinkView;
import com.jc.oa.hros.personnel.dto.EntrySubmissionView;
import com.jc.oa.hros.personnel.dto.EntrySubmitRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEntryTokenEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelEntryTokenMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 入职登记链接 (HR 侧): 生成/复用 token 链接 + 读提交结果。
 * 有效未提交的链接原样复用; 已提交的直接回面不再发新链; 过期才生成新链。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonnelEntryLinkWriteService {

    private final PersonnelEmployeeQueryService queryService;
    private final PersonnelEntryTokenMapper tokenMapper;
    private final ObjectMapper objectMapper;
    private final PersonnelProps props;

    /** 生成/复用登记链接 (只认待入职 -1; 已提交/有效链接同链返回) */
    @Transactional
    public EntryLinkView createOrReuse(String rawId) {
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(rawId)));
        if (WorkStatusEnum.ofCode(employee.getWorkStatus()) != WorkStatusEnum.NOT_FILLED) {
            throw PersonnelErrorCode.INTENT_STATUS_INVALID.of(employee.getEmpName());
        }
        PersonnelEntryTokenEntity latest = latest(employee.getId());
        if (latest != null && reusable(latest)) {
            return view(latest);
        }
        PersonnelEntryTokenEntity token = new PersonnelEntryTokenEntity();
        token.setEmployeeId(employee.getId());
        token.setToken(UUID.randomUUID().toString().replace(PersonnelEntryFormKeys.UUID_SEPARATOR, OaConstants.EMPTY));
        token.setExpiresAt(OaTime.now().plusDays(props.entryLinkTtlDays()));
        tokenMapper.insert(token);
        return view(token);
    }

    /** HR 端读提交结果: 已提交才有行, 未提交 state=none */
    public EntrySubmissionView submission(String rawId) {
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(rawId)));
        PersonnelEntryTokenEntity token = latestSubmitted(employee.getId());
        if (token == null) {
            return new EntrySubmissionView(PersonnelEntryFormTexts.STATE_NONE, null,
                    Map.of(), Map.of());
        }
        EntrySubmitRequest payload = payloadOf(token);
        return new EntrySubmissionView(PersonnelEntryFormTexts.STATE_SUBMITTED,
                token.getSubmittedAt(), payload.fields(), payload.blockRows());
    }

    private PersonnelEntryTokenEntity latest(Long employeeId) {
        List<PersonnelEntryTokenEntity> rows = tokenMapper.selectList(
                Wrappers.<PersonnelEntryTokenEntity>lambdaQuery()
                        .eq(PersonnelEntryTokenEntity::getEmployeeId, employeeId)
                        .orderByDesc(PersonnelEntryTokenEntity::getId)
                        .last(OaConstants.SQL_LIMIT_ONE));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private PersonnelEntryTokenEntity latestSubmitted(Long employeeId) {
        List<PersonnelEntryTokenEntity> rows = tokenMapper.selectList(
                Wrappers.<PersonnelEntryTokenEntity>lambdaQuery()
                        .eq(PersonnelEntryTokenEntity::getEmployeeId, employeeId)
                        .isNotNull(PersonnelEntryTokenEntity::getSubmittedAt)
                        .orderByDesc(PersonnelEntryTokenEntity::getSubmittedAt)
                        .last(OaConstants.SQL_LIMIT_ONE));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static boolean reusable(PersonnelEntryTokenEntity token) {
        return token.getSubmittedAt() != null || token.getExpiresAt().isAfter(OaTime.now());
    }

    private static EntryLinkView view(PersonnelEntryTokenEntity token) {
        String path = String.format(PersonnelEntryFormKeys.PATH_TEMPLATE, token.getToken());
        return new EntryLinkView(OaTexts.text(token.getEmployeeId()), token.getToken(), path,
                token.getExpiresAt(), token.getSubmittedAt());
    }

    private EntrySubmitRequest payloadOf(PersonnelEntryTokenEntity token) {
        if (!OaTexts.hasText(token.getSubmittedPayload())) {
            return new EntrySubmitRequest(Map.of(), Map.of());
        }
        try {
            return objectMapper.readValue(token.getSubmittedPayload(), EntrySubmitRequest.class);
        } catch (JsonProcessingException e) {
            log.warn(PersonnelEntryFormTexts.LOG_PAYLOAD_BROKEN, token.getId(), e);
            return new EntrySubmitRequest(Map.of(), Map.of());
        }
    }
}
