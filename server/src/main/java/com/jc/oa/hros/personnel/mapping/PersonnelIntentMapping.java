package com.jc.oa.hros.personnel.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.dto.IntentRowView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.enums.SexEnum;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 待入职池读映射 (纯函数 entity→view; 部门/岗位名由调用方批查带入, 缺失折空串)。
 * giveUpDt 只在放弃行非空, 时间口径同全局 DATE_TIME。
 */
public final class PersonnelIntentMapping {

    private PersonnelIntentMapping() {
    }

    public static IntentRowView row(PersonnelEmployeeEntity e, String departmentName,
            String positionName) {
        return new IntentRowView(OaTexts.text(e.getId()), OaTexts.text(e.getEmpName()),
                OaTexts.text(e.getEmpNo()), OaTexts.text(e.getMobile()),
                e.getSex(), SexEnum.textOf(e.getSex()),
                dateText(e.getHireDate()), e.getWorkType(), WorkTypeEnum.textOf(e.getWorkType()),
                e.getProbationMonths(), OaTexts.text(e.getDepartmentId()),
                OaTexts.text(departmentName), OaTexts.text(e.getPositionId()),
                OaTexts.text(positionName), OaTexts.text(e.getRemark()),
                dateTimeText(e.getGiveUpDt()), dateTimeText(e.getCreatedAt()));
    }

    private static String dateText(LocalDate date) {
        return date == null ? OaConstants.EMPTY : date.format(OaTime.DATE);
    }

    private static String dateTimeText(LocalDateTime dateTime) {
        return dateTime == null ? OaConstants.EMPTY : dateTime.format(OaTime.DATE_TIME);
    }
}
