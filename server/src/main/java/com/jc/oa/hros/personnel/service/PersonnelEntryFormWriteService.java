package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelEntryFormTexts;
import com.jc.oa.hros.personnel.PersonnelEntrySignTexts;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.dto.EntryFormView;
import com.jc.oa.hros.personnel.dto.EntrySubmitRequest;
import com.jc.oa.hros.personnel.dto.EntrySubmitView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEntryTokenEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelEntryTokenMapper;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ACCOUNT_ADDRESS;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ACCOUNT_CITY_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ACCOUNT_TYPE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BANK;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BANK_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BIRTHDAY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BLOCK_EDUCATION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BLOCK_WORK;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.CREDENTIALS_NO;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.CREDENTIALS_TYPE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.EDUCATION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.EMAIL;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.EMP_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ENROLLMENT_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.FIRST_WORK_DATE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.GRADUATION_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.HAS_CHILDREN;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.HOUSING_FUND_NO;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.IS_FIRST_HOUSING_FUND;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.IS_FIRST_SOCIAL_SECURITY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.IS_MARRIED;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.MOBILE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.NATION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.NATIVE_CITY_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.POLITICS_STATUS;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.PROFESSION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.QQ;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.RESIDENTIAL_ADDRESS;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SCHOOL;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SEX;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SOCIAL_SECURITY_PC_NO;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WAGE_CARD_NO;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WECHAT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_DUTY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_NAME;

/**
 * 门户入职登记表自助填报 (匿名 token 入口): 读表单 (预填/已提交回看) + 一次性提交。
 * token 三态: valid / submitted / expired; 不存在 = invalid。提交在单事务内回写主档 + 落 payload。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonnelEntryFormWriteService {

    private final PersonnelEntryTokenMapper tokenMapper;
    private final PersonnelEmployeeQueryService queryService;
    private final PersonnelEntryFormValidator validator;
    private final PersonnelEntryFormWriter writer;
    private final ObjectMapper objectMapper;

    /** 门户打开表单: 有效 token 给预填, 已提交给回看数据, 过期/无效只回状态 */
    public EntryFormView formInfo(String token) {
        PersonnelEntryTokenEntity row = findToken(token, false);
        if (row == null) {
            return emptyView(PersonnelEntryFormTexts.STATE_INVALID);
        }
        PersonnelEmployeeEntity employee = queryService.findOrNull(row.getEmployeeId());
        if (employee == null) {
            return emptyView(PersonnelEntryFormTexts.STATE_INVALID);
        }
        String state = stateOf(row);
        boolean submitted = PersonnelEntryFormTexts.STATE_SUBMITTED.equals(state);
        EntrySubmitRequest payload = submitted ? payloadOf(row) : null;
        return new EntryFormView(state, employee.getEmpName(), row.getExpiresAt(),
                row.getSubmittedAt(), PersonnelEntrySignTexts.blocks(),
                payload == null ? prefill(employee) : payload.fields(),
                payload == null ? prefillRows(employee) : payload.blockRows(),
                PersonnelEntryFormTexts.options());
    }

    /** 门户提交: 校验 → 回写主档 + 人事动态 → 记 payload (重复提交/过期/无效均拒) */
    @Transactional
    public EntrySubmitView submit(String token, EntrySubmitRequest req) {
        PersonnelEntryTokenEntity row = findToken(token, true);
        if (row == null) {
            throw PersonnelErrorCode.ENTRY_LINK_INVALID.of();
        }
        String state = stateOf(row);
        if (PersonnelEntryFormTexts.STATE_SUBMITTED.equals(state)) {
            throw PersonnelErrorCode.ENTRY_LINK_SUBMITTED.of();
        }
        if (PersonnelEntryFormTexts.STATE_EXPIRED.equals(state)) {
            throw PersonnelErrorCode.ENTRY_LINK_EXPIRED.of();
        }
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                queryService.findOrNull(row.getEmployeeId()));
        EntrySubmitRequest normalized = validator.normalize(req);
        writer.writeBack(employee, normalized);
        row.setSubmittedAt(OaTime.now());
        row.setSubmittedPayload(toJson(normalized));
        tokenMapper.updateById(row);
        return new EntrySubmitView(row.getSubmittedAt(), employee.getEmpName());
    }

    private PersonnelEntryTokenEntity findToken(String token, boolean forUpdate) {
        if (!OaTexts.hasText(token)) {
            return null;
        }
        var query = Wrappers.<PersonnelEntryTokenEntity>lambdaQuery()
                .eq(PersonnelEntryTokenEntity::getToken, token);
        return tokenMapper.selectOne(forUpdate ? query.last(OaConstants.SQL_FOR_UPDATE) : query);
    }

    private static String stateOf(PersonnelEntryTokenEntity row) {
        if (row.getSubmittedAt() != null) {
            return PersonnelEntryFormTexts.STATE_SUBMITTED;
        }
        if (!row.getExpiresAt().isAfter(OaTime.now())) {
            return PersonnelEntryFormTexts.STATE_EXPIRED;
        }
        return PersonnelEntryFormTexts.STATE_VALID;
    }

    private static EntryFormView emptyView(String state) {
        return new EntryFormView(state, null, null, null,
                PersonnelEntrySignTexts.blocks(), Map.of(), Map.of(),
                PersonnelEntryFormTexts.options());
    }

    /** 主档已有列预填 (表单键 = 员工列映射) */
    private static Map<String, String> prefill(PersonnelEmployeeEntity e) {
        Map<String, String> f = new LinkedHashMap<>();
        putText(f, EMP_NAME, e.getEmpName());
        putText(f, MOBILE, e.getMobile());
        putText(f, EMAIL, e.getEmail());
        putText(f, QQ, e.getQq());
        putText(f, WECHAT, e.getWechat());
        putText(f, RESIDENTIAL_ADDRESS, e.getResidentialAddress());
        putText(f, NATION, e.getNation());
        putInt(f, POLITICS_STATUS, e.getPoliticsStatus());
        putInt(f, CREDENTIALS_TYPE, e.getCredentialsType());
        putText(f, CREDENTIALS_NO, e.getCredentialsNo());
        putInt(f, SEX, e.getSex());
        putDate(f, BIRTHDAY, e.getBirthday());
        putInt(f, IS_MARRIED, e.getIsMarried());
        putBool(f, HAS_CHILDREN, e.getHasChildren());
        putDate(f, FIRST_WORK_DATE, e.getFirstWorkDate());
        putText(f, NATIVE_CITY_NAME, e.getNativeCityName());
        putInt(f, ACCOUNT_TYPE, e.getAccountType());
        putText(f, ACCOUNT_CITY_NAME, e.getAccountCityName());
        putText(f, ACCOUNT_ADDRESS, e.getAccountAddress());
        putText(f, BANK_NAME, e.getBankName());
        putText(f, BANK, e.getBank());
        putText(f, WAGE_CARD_NO, e.getWageCardNo());
        putBool(f, IS_FIRST_SOCIAL_SECURITY, e.getIsFirstSocialsecurity());
        putText(f, SOCIAL_SECURITY_PC_NO, e.getSocialSecurityNo());
        putBool(f, IS_FIRST_HOUSING_FUND, e.getIsFirstHousingfund());
        putText(f, HOUSING_FUND_NO, e.getHousingFundNo());
        return f;
    }

    /** 多行段预填: 教育/工作概览列回填第一行 */
    private static Map<String, List<Map<String, String>>> prefillRows(PersonnelEmployeeEntity e) {
        Map<String, String> education = new LinkedHashMap<>();
        putInt(education, EDUCATION, e.getOvEducation());
        putText(education, SCHOOL, e.getOvSchool());
        putText(education, PROFESSION, e.getOvProfession());
        putDate(education, ENROLLMENT_DT, e.getOvEnrollmentDt());
        putDate(education, GRADUATION_DT, e.getOvGraduationDt());
        Map<String, String> work = new LinkedHashMap<>();
        putText(work, WORK_NAME, e.getOvWorkName());
        putText(work, WORK_DUTY, e.getOvWorkDuty());
        Map<String, List<Map<String, String>>> rows = new LinkedHashMap<>();
        if (!education.isEmpty()) {
            rows.put(BLOCK_EDUCATION, List.of(education));
        }
        if (!work.isEmpty()) {
            rows.put(BLOCK_WORK, List.of(work));
        }
        return rows;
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

    private String toJson(EntrySubmitRequest payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw PersonnelErrorCode.ENTRY_PAYLOAD_BAD.of(e.getMessage());
        }
    }

    private static void putText(Map<String, String> f, String key, String value) {
        if (OaTexts.hasText(value)) {
            f.put(key, value);
        }
    }

    private static void putInt(Map<String, String> f, String key, Integer value) {
        if (value != null) {
            f.put(key, String.valueOf(value));
        }
    }

    private static void putDate(Map<String, String> f, String key, LocalDate value) {
        if (value != null) {
            f.put(key, OaTime.DATE.format(value));
        }
    }

    private static void putBool(Map<String, String> f, String key, Boolean value) {
        if (value != null) {
            f.put(key, value ? PersonnelEntryFormTexts.OPTION_TRUE
                    : PersonnelEntryFormTexts.OPTION_FALSE);
        }
    }
}
