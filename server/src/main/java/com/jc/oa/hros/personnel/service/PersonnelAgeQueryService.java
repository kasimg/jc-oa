package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.entity.PersonnelEmpWorkExpEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpWorkExpMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.util.PersonnelAgeUtils;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工龄口径只读窗口 (跨域门面, DomainFacadeTest 清单登记): 年假自动配给年资档用「工龄年数」单源。
 * 口径 (2026-12-23 拍板): 基准日 = 配给年度上年末 (N-1)-12-31;
 * 手改 service_age_manual 非空 → 解析展示文本里的「年」数 (3年6个月→3, 8年→8, 无年→0);
 * 否则自动: 最早有效工作经历 start_date (忽略空与晚于今天) → 无则 first_work_date;
 * 来源日到基准日累计天数 ÷ 360 向下取整; 无工龄来源 (两者都空) → 回退司龄 (hire_date 到基准日同口径)。
 * 首配特例/在职闸/病假超档仍归考勤域按 hire_date 旧口径, 不在本窗口。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelAgeQueryService {

    /** 员工 × 年资档用工龄年数 (读出参具名行, 禁 Map) */
    public record ServiceYearRow(long employeeId, int years) {
    }

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelEmpWorkExpMapper workExpMapper;

    /** 全体未删员工按基准日的工龄年数 (消费方 attendance 配给 runner 自拼 Map) */
    public List<ServiceYearRow> serviceTierYearsAsOf(LocalDate refDate) {
        if (refDate == null) {
            return List.of();
        }
        LocalDate today = OaTime.today();
        Map<Long, List<LocalDate>> startsByEmployee = workStartsByEmployee();
        return employeeMapper.selectList(Wrappers.<PersonnelEmployeeEntity>lambdaQuery()
                        .select(PersonnelEmployeeEntity::getId,
                                PersonnelEmployeeEntity::getHireDate,
                                PersonnelEmployeeEntity::getFirstWorkDate,
                                PersonnelEmployeeEntity::getServiceAgeManual))
                .stream()
                .map(e -> new ServiceYearRow(e.getId(), tierYears(e,
                        startsByEmployee.getOrDefault(e.getId(), List.of()), refDate, today)))
                .toList();
    }

    private Map<Long, List<LocalDate>> workStartsByEmployee() {
        return workExpMapper.selectList(Wrappers.<PersonnelEmpWorkExpEntity>lambdaQuery()
                        .isNotNull(PersonnelEmpWorkExpEntity::getStartDate))
                .stream()
                .collect(Collectors.groupingBy(PersonnelEmpWorkExpEntity::getEmployeeId,
                        Collectors.mapping(PersonnelEmpWorkExpEntity::getStartDate,
                                Collectors.toList())));
    }

    private static int tierYears(PersonnelEmployeeEntity e, List<LocalDate> starts,
            LocalDate refDate, LocalDate today) {
        String manual = OaTexts.blankToNull(e.getServiceAgeManual());
        if (manual != null) {
            return PersonnelAgeUtils.manualYears(manual);
        }
        LocalDate earliest = PersonnelAgeUtils.earliestStart(starts, today);
        LocalDate source = earliest != null ? earliest : e.getFirstWorkDate();
        if (source == null) {
            return PersonnelAgeUtils.yearsByDays(e.getHireDate(), refDate);
        }
        return PersonnelAgeUtils.yearsByDays(source, refDate);
    }
}