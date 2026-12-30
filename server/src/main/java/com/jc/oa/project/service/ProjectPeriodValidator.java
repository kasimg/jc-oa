package com.jc.oa.project.service;

import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.mapping.ProjectMapping;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

/**
 * 项目周期闸 (PRJ-0075): 库约束 ck_prj_project_period 的服务端同口径闸, 挂 create/update
 * 共享写链 (原倒挂会落到 insert 撞库约束报系统异常; AI 层据此翻译逐项 issue)。
 */
@Component
public class ProjectPeriodValidator {

    /** 双方日期均合法且结束早于开始 → PRJ-0075; 缺省/格式非法不在此层判 */
    public void assertPeriod(String started, String deadline) {
        LocalDate start = ProjectMapping.parseDate(started);
        LocalDate end = ProjectMapping.parseDate(deadline);
        if (start != null && end != null && end.isBefore(start)) {
            throw ProjectErrorCode.PERIOD_BAD.of();
        }
    }
}
