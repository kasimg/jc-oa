package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelUpdateTexts;
import com.jc.oa.hros.personnel.dto.EmployeeView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.enums.AccountTypeEnum;
import com.jc.oa.hros.personnel.enums.CredentialsTypeEnum;
import com.jc.oa.hros.personnel.enums.MaritalStatusEnum;
import com.jc.oa.hros.personnel.enums.PoliticsStatusEnum;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import com.jc.oa.hros.personnel.factory.PersonnelFactory;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper;
import com.jc.oa.hros.personnel.util.PersonnelUpdateUtils;
import com.jc.oa.system.sysadmin.service.SysAccountLinkWriteService;
import java.util.Map;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工全量编辑写服务 (原站 PUT /v1/employee/update/ 口径, 探测 61/64/66/120/128):
 *  snake_case 键提交, 只写「出现过的键」—— 未出现保持原值, 空串/null 清空;
 *  work_status/formal_dt/leave_* 单据键与 age/work_age/service_age 派生键一律忽略 (状态只随单据流转),
 *  自定义 field_* 动态键交 {@link PersonnelCustomValueWriteService} 落值表。
 */
@Service
@RequiredArgsConstructor
public class PersonnelEmployeeUpdateWriteService {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelRefMapper refMapper;
    private final PersonnelFactory factory;
    private final PersonnelEmployeeQueryService queryService;
    private final PersonnelCustomValueWriteService customValueService;
    private final SysAccountLinkWriteService accountLinkService;

    /** 全量编辑: id 必传且员工须存在; 响应回读员工行视图 */
    @Transactional
    public EmployeeView update(Map<String, Object> body) {
        PersonnelEmployeeEntity current = requireEmployee(
                PersonnelUpdateUtils.raw(body.get(PersonnelUpdateTexts.K_ID)));
        checkIdentity(current, body);
        checkWorkReferences(body);
        checkLeaderReference(body);
        LambdaUpdateWrapper<PersonnelEmployeeEntity> wrapper = Wrappers.lambdaUpdate();
        wrapper.eq(PersonnelEmployeeEntity::getId, current.getId());
        applyIdentity(wrapper, body);
        applyWork(wrapper, body);
        applyBasic(wrapper, body);
        applyContact(wrapper, body);
        applyOther(wrapper, body);
        if (OaTexts.hasText(wrapper.getSqlSet())) {
            employeeMapper.update(factory.auditRow(), wrapper);
        }
        customValueService.save(current.getId(), body);
        accountLinkService.syncIfPostMoved(current.getSysUserId(), current.getId(), current.getPositionId(),
                refId(body, PersonnelUpdateTexts.K_JOB_TITLE_ID), PersonnelConstants.POST_ROLE_SOURCE_ROSTER);
        return queryService.toView(employeeMapper.selectById(current.getId()));
    }

    /** 身份/必填/唯一/枚举码闸 (键未出现不校验; 出现 null 视为清空放行) */
    private void checkIdentity(PersonnelEmployeeEntity current, Map<String, Object> body) {
        if (body.containsKey(PersonnelUpdateTexts.K_EMP_NAME)) {
            factory.checkedName(PersonnelUpdateUtils.raw(body.get(PersonnelUpdateTexts.K_EMP_NAME)));
        }
        if (body.containsKey(PersonnelUpdateTexts.K_SEX)) {
            factory.assertSex(PersonnelUpdateUtils.integer(body.get(PersonnelUpdateTexts.K_SEX),
                    PersonnelUpdateTexts.K_SEX));
        }
        if (body.containsKey(PersonnelUpdateTexts.K_PROBATION)) {
            factory.assertProbation(PersonnelUpdateUtils.integer(
                    body.get(PersonnelUpdateTexts.K_PROBATION),
                    PersonnelUpdateTexts.K_PROBATION), false);
        }
        if (body.containsKey(PersonnelUpdateTexts.K_EMP_NO)) {
            assertEmpNoUnique(OaTexts.blankToNull(PersonnelUpdateUtils.raw(
                    body.get(PersonnelUpdateTexts.K_EMP_NO))), current.getId());
        }
        checkEnum(body, PersonnelUpdateTexts.K_WORK_TYPE, WorkTypeEnum::ofCode);
        checkEnum(body, PersonnelUpdateTexts.K_CREDENTIALS_TYPE, CredentialsTypeEnum::ofCode);
        checkEnum(body, PersonnelUpdateTexts.K_IS_MARRIED, MaritalStatusEnum::ofCode);
        checkEnum(body, PersonnelUpdateTexts.K_POLITICS_STATUS, PoliticsStatusEnum::ofCode);
        checkEnum(body, PersonnelUpdateTexts.K_ACCOUNT_TYPE, AccountTypeEnum::ofCode);
    }

    /** 枚举码键: 值非空时校验码值域 (null = 清空, 放行) */
    private void checkEnum(Map<String, Object> body, String key, Function<Integer, ?> resolver) {
        if (body.containsKey(key)) {
            Integer code = PersonnelUpdateUtils.integer(body.get(key), key);
            if (code != null && resolver.apply(code) == null) {
                throw PersonnelErrorCode.FIELD_VALUE_INVALID.of(PersonnelUpdateUtils.fieldName(key));
            }
        }
    }

    /** 组织引用存在性: 部门/岗位走各自专用码, 职务/职级/工作地点走通用引用码 */
    private void checkWorkReferences(Map<String, Object> body) {
        Long depId = refId(body, PersonnelUpdateTexts.K_DEP_ID);
        if (depId != null && !refMapper.existsDepartment(depId)) {
            throw PersonnelErrorCode.DEPARTMENT_NOT_FOUND.of();
        }
        Long positionId = refId(body, PersonnelUpdateTexts.K_JOB_TITLE_ID);
        if (positionId != null && !refMapper.existsPosition(positionId)) {
            throw PersonnelErrorCode.POSITION_NOT_FOUND.of();
        }
        Long jobPositionId = refId(body, PersonnelUpdateTexts.K_JOB_POSITION_ID);
        if (jobPositionId != null && !refMapper.existsJobPosition(jobPositionId)) {
            throw PersonnelErrorCode.REFERENCE_NOT_FOUND.of(PersonnelUpdateTexts.LBL_JOB_POSITION, jobPositionId);
        }
        Long jobLevelId = refId(body, PersonnelUpdateTexts.K_JOB_LEVEL_ID);
        if (jobLevelId != null && !refMapper.existsJobLevel(jobLevelId)) {
            throw PersonnelErrorCode.REFERENCE_NOT_FOUND.of(PersonnelUpdateTexts.LBL_JOB_LEVEL, jobLevelId);
        }
        Long workPlaceId = refId(body, PersonnelUpdateTexts.K_WORK_PLACE_ID);
        if (workPlaceId != null && !refMapper.existsWorkPlace(workPlaceId)) {
            throw PersonnelErrorCode.REFERENCE_NOT_FOUND.of(PersonnelUpdateTexts.LBL_WORK_PLACE, workPlaceId);
        }
    }

    /** 汇报上级存在性 (员工行, 未删) */
    private void checkLeaderReference(Map<String, Object> body) {
        Long leaderId = refId(body, PersonnelUpdateTexts.K_MAJOR_REPORT_LEADER_ID);
        if (leaderId != null && refMapper.countEmployee(leaderId) == 0) {
            throw PersonnelErrorCode.REFERENCE_NOT_FOUND.of(PersonnelUpdateTexts.LBL_LEADER, leaderId);
        }
    }

    private void applyIdentity(LambdaUpdateWrapper<PersonnelEmployeeEntity> w, Map<String, Object> body) {
        str(w, body, PersonnelUpdateTexts.K_EMP_NAME, PersonnelEmployeeEntity::getEmpName);
        str(w, body, PersonnelUpdateTexts.K_HEAD_IMG_URL, PersonnelEmployeeEntity::getHeadImgUrl);
        bool(w, body, PersonnelUpdateTexts.K_IS_INCORRECT, PersonnelEmployeeEntity::getIsIncorrect);
        str(w, body, PersonnelUpdateTexts.K_REMARK, PersonnelEmployeeEntity::getRemark);
        num(w, body, PersonnelUpdateTexts.K_SEX, PersonnelEmployeeEntity::getSex);
    }

    private void applyWork(LambdaUpdateWrapper<PersonnelEmployeeEntity> w, Map<String, Object> body) {
        str(w, body, PersonnelUpdateTexts.K_EMP_NO, PersonnelEmployeeEntity::getEmpNo);
        workType(w, body);
        num(w, body, PersonnelUpdateTexts.K_CAPACITY, PersonnelEmployeeEntity::getCapacity);
        num(w, body, PersonnelUpdateTexts.K_MAJOR_REPORT_LEADER_TYPE,
                PersonnelEmployeeEntity::getMajorReportLeaderType);
        ref(w, body, PersonnelUpdateTexts.K_MAJOR_REPORT_LEADER_ID,
                PersonnelEmployeeEntity::getMajorReportLeaderId);
        str(w, body, PersonnelUpdateTexts.K_CONTRACT_COMPANY_NAME,
                PersonnelEmployeeEntity::getContractCompanyName);
        ref(w, body, PersonnelUpdateTexts.K_DEP_ID, PersonnelEmployeeEntity::getDepartmentId);
        ref(w, body, PersonnelUpdateTexts.K_JOB_TITLE_ID, PersonnelEmployeeEntity::getPositionId);
        ref(w, body, PersonnelUpdateTexts.K_JOB_POSITION_ID, PersonnelEmployeeEntity::getJobPositionId);
        ref(w, body, PersonnelUpdateTexts.K_JOB_LEVEL_ID, PersonnelEmployeeEntity::getJobLevelId);
        ref(w, body, PersonnelUpdateTexts.K_WORK_PLACE_ID, PersonnelEmployeeEntity::getWorkPlaceId);
        str(w, body, PersonnelUpdateTexts.K_FULL_WORK_PLACE, PersonnelEmployeeEntity::getFullWorkPlace);
        str(w, body, PersonnelUpdateTexts.K_WORK_CITY_NAME, PersonnelEmployeeEntity::getWorkCityName);
        str(w, body, PersonnelUpdateTexts.K_ATTENDANCE_NO, PersonnelEmployeeEntity::getAttendanceNo);
        str(w, body, PersonnelUpdateTexts.K_WORK_HOUR, PersonnelEmployeeEntity::getWorkHour);
        str(w, body, PersonnelUpdateTexts.K_OPENID, PersonnelEmployeeEntity::getOpenid);
        str(w, body, PersonnelUpdateTexts.K_RECRUIT, PersonnelEmployeeEntity::getRecruit);
        str(w, body, PersonnelUpdateTexts.K_EMP_FN, PersonnelEmployeeEntity::getEmpFn);
        str(w, body, PersonnelUpdateTexts.K_EMP_FILE_REMARK, PersonnelEmployeeEntity::getEmpFileRemark);
        num(w, body, PersonnelUpdateTexts.K_PROBATION, PersonnelEmployeeEntity::getProbationMonths);
        date(w, body, PersonnelUpdateTexts.K_HIRE_DATE, PersonnelEmployeeEntity::getHireDate);
    }

    /** 用工性质 NOT NULL: 键出现且值为 null 时落默认全职 0 (同库默认) */
    private void workType(LambdaUpdateWrapper<PersonnelEmployeeEntity> w, Map<String, Object> body) {
        if (body.containsKey(PersonnelUpdateTexts.K_WORK_TYPE)) {
            Integer value = PersonnelUpdateUtils.integer(body.get(PersonnelUpdateTexts.K_WORK_TYPE),
                    PersonnelUpdateTexts.K_WORK_TYPE);
            w.set(PersonnelEmployeeEntity::getWorkType, value == null ? WorkTypeEnum.FULL_TIME.code() : value);
        }
    }

    private void applyBasic(LambdaUpdateWrapper<PersonnelEmployeeEntity> w, Map<String, Object> body) {
        str(w, body, PersonnelUpdateTexts.K_NICKNAME, PersonnelEmployeeEntity::getNickname);
        str(w, body, PersonnelUpdateTexts.K_NAMEUSED, PersonnelEmployeeEntity::getNameused);
        str(w, body, PersonnelUpdateTexts.K_EMP_ENG_NAME, PersonnelEmployeeEntity::getEmpEngName);
        num(w, body, PersonnelUpdateTexts.K_CREDENTIALS_TYPE,
                PersonnelEmployeeEntity::getCredentialsType);
        str(w, body, PersonnelUpdateTexts.K_CREDENTIALS_NO, PersonnelEmployeeEntity::getCredentialsNo);
        date(w, body, PersonnelUpdateTexts.K_CREDENTIALS_EFFECTIVE_DATE,
                PersonnelEmployeeEntity::getCredentialsEffectiveDate);
        date(w, body, PersonnelUpdateTexts.K_BIRTHDAY, PersonnelEmployeeEntity::getBirthday);
        date(w, body, PersonnelUpdateTexts.K_BORN_DATE, PersonnelEmployeeEntity::getBornDate);
        bool(w, body, PersonnelUpdateTexts.K_BIRTHDAY_IN_LUNAR,
                PersonnelEmployeeEntity::getBirthdayInLunar);
        num(w, body, PersonnelUpdateTexts.K_IS_MARRIED, PersonnelEmployeeEntity::getIsMarried);
        bool(w, body, PersonnelUpdateTexts.K_HAS_CHILDREN, PersonnelEmployeeEntity::getHasChildren);
        str(w, body, PersonnelUpdateTexts.K_COUNTRY, PersonnelEmployeeEntity::getCountry);
        str(w, body, PersonnelUpdateTexts.K_NATION, PersonnelEmployeeEntity::getNation);
        num(w, body, PersonnelUpdateTexts.K_POLITICS_STATUS, PersonnelEmployeeEntity::getPoliticsStatus);
        str(w, body, PersonnelUpdateTexts.K_NATIVE_CITY_NAME, PersonnelEmployeeEntity::getNativeCityName);
        str(w, body, PersonnelUpdateTexts.K_ACCOUNT_CITY_NAME, PersonnelEmployeeEntity::getAccountCityName);
        num(w, body, PersonnelUpdateTexts.K_ACCOUNT_TYPE, PersonnelEmployeeEntity::getAccountType);
        str(w, body, PersonnelUpdateTexts.K_ACCOUNT_ADDRESS, PersonnelEmployeeEntity::getAccountAddress);
        date(w, body, PersonnelUpdateTexts.K_FIRST_WORK_DATE, PersonnelEmployeeEntity::getFirstWorkDate);
        str(w, body, PersonnelUpdateTexts.K_BLOOD, PersonnelEmployeeEntity::getBlood);
        str(w, body, PersonnelUpdateTexts.K_CLOTHING_SIZE, PersonnelEmployeeEntity::getClothingSize);
        str(w, body, PersonnelUpdateTexts.K_HEIGHT, PersonnelEmployeeEntity::getHeight);
        str(w, body, PersonnelUpdateTexts.K_WEIGHT, PersonnelEmployeeEntity::getWeight);
        str(w, body, PersonnelUpdateTexts.K_HEALTH_STATUS, PersonnelEmployeeEntity::getHealthStatus);
        str(w, body, PersonnelUpdateTexts.K_HOBBY, PersonnelEmployeeEntity::getHobby);
        str(w, body, PersonnelUpdateTexts.K_STRENGTHS, PersonnelEmployeeEntity::getStrengths);
        bool(w, body, PersonnelUpdateTexts.K_IS_VETERAN, PersonnelEmployeeEntity::getIsVeteran);
        date(w, body, PersonnelUpdateTexts.K_HEALTH_PIC_END_DT,
                PersonnelEmployeeEntity::getHealthPicEndDt);
        str(w, body, PersonnelUpdateTexts.K_CONSTELLATION, PersonnelEmployeeEntity::getConstellation);
    }

    private void applyContact(LambdaUpdateWrapper<PersonnelEmployeeEntity> w, Map<String, Object> body) {
        str(w, body, PersonnelUpdateTexts.K_MOBILE, PersonnelEmployeeEntity::getMobile);
        str(w, body, PersonnelUpdateTexts.K_QQ, PersonnelEmployeeEntity::getQq);
        str(w, body, PersonnelUpdateTexts.K_WECHAT, PersonnelEmployeeEntity::getWechat);
        str(w, body, PersonnelUpdateTexts.K_EMAIL, PersonnelEmployeeEntity::getEmail);
        str(w, body, PersonnelUpdateTexts.K_WORK_TEL, PersonnelEmployeeEntity::getWorkTel);
        str(w, body, PersonnelUpdateTexts.K_EXTENSION, PersonnelEmployeeEntity::getExtension);
        str(w, body, PersonnelUpdateTexts.K_WORK_EMAIL, PersonnelEmployeeEntity::getWorkEmail);
        str(w, body, PersonnelUpdateTexts.K_RESIDENTIAL_ADDRESS,
                PersonnelEmployeeEntity::getResidentialAddress);
        str(w, body, PersonnelUpdateTexts.K_WEWORK_USER_ID, PersonnelEmployeeEntity::getWeworkUserId);
    }

    private void applyOther(LambdaUpdateWrapper<PersonnelEmployeeEntity> w, Map<String, Object> body) {
        str(w, body, PersonnelUpdateTexts.K_BANK, PersonnelEmployeeEntity::getBank);
        str(w, body, PersonnelUpdateTexts.K_BANK_CITY_NAME, PersonnelEmployeeEntity::getBankCityName);
        str(w, body, PersonnelUpdateTexts.K_BANK_NAME, PersonnelEmployeeEntity::getBankName);
        str(w, body, PersonnelUpdateTexts.K_WAGE_CARD_NO, PersonnelEmployeeEntity::getWageCardNo);
        str(w, body, PersonnelUpdateTexts.K_SOCIAL_SECURITY_PC_NO,
                PersonnelEmployeeEntity::getSocialSecurityNo);
        str(w, body, PersonnelUpdateTexts.K_HOUSING_FUND_NO, PersonnelEmployeeEntity::getHousingFundNo);
        bool(w, body, PersonnelUpdateTexts.K_IS_FIRST_SOCIALSECURITY,
                PersonnelEmployeeEntity::getIsFirstSocialsecurity);
        bool(w, body, PersonnelUpdateTexts.K_IS_FIRST_HOUSINGFUND,
                PersonnelEmployeeEntity::getIsFirstHousingfund);
    }

    private void str(LambdaUpdateWrapper<PersonnelEmployeeEntity> w, Map<String, Object> body, String key,
            SFunction<PersonnelEmployeeEntity, ?> column) {
        if (body.containsKey(key)) {
            w.set(column, OaTexts.blankToNull(PersonnelUpdateUtils.raw(body.get(key))));
        }
    }

    private void num(LambdaUpdateWrapper<PersonnelEmployeeEntity> w, Map<String, Object> body, String key,
            SFunction<PersonnelEmployeeEntity, ?> column) {
        if (body.containsKey(key)) {
            w.set(column, PersonnelUpdateUtils.integer(body.get(key), key));
        }
    }

    private void bool(LambdaUpdateWrapper<PersonnelEmployeeEntity> w, Map<String, Object> body, String key,
            SFunction<PersonnelEmployeeEntity, ?> column) {
        if (body.containsKey(key)) {
            w.set(column, PersonnelUpdateUtils.bool(body.get(key), key));
        }
    }

    private void date(LambdaUpdateWrapper<PersonnelEmployeeEntity> w, Map<String, Object> body, String key,
            SFunction<PersonnelEmployeeEntity, ?> column) {
        if (body.containsKey(key)) {
            w.set(column, factory.optionalDate(PersonnelUpdateUtils.raw(body.get(key))));
        }
    }

    private void ref(LambdaUpdateWrapper<PersonnelEmployeeEntity> w, Map<String, Object> body, String key,
            SFunction<PersonnelEmployeeEntity, ?> column) {
        if (body.containsKey(key)) {
            w.set(column, PersonnelUpdateUtils.id(body.get(key), key));
        }
    }

    /** 引用键取值 (键未出现 = null, 不触发校验) */
    private Long refId(Map<String, Object> body, String key) {
        return body.containsKey(key) ? PersonnelUpdateUtils.id(body.get(key), key) : null;
    }

    /** 工号在未删行内唯一, 编辑排除自身 (空 = 未填不占位) */
    private void assertEmpNoUnique(String empNo, Long selfId) {
        if (empNo == null) {
            return;
        }
        if (employeeMapper.selectCount(Wrappers.<PersonnelEmployeeEntity>lambdaQuery().eq(
                PersonnelEmployeeEntity::getEmpNo, empNo).ne(PersonnelEmployeeEntity::getId, selfId)) > 0) {
            throw PersonnelErrorCode.EMP_NO_EXISTS.of(empNo);
        }
    }

    /** 取行 + 查无闸 (id 非数字与查无同码 PER-1001) */
    private PersonnelEmployeeEntity requireEmployee(String rawId) {
        Long id = OrgIdUtils.parseOrNull(rawId);
        return PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(id == null ? null : employeeMapper.selectById(id));
    }
}
