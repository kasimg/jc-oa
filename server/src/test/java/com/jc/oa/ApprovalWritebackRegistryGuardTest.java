package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

import com.jc.oa.ar.service.ArCustMapDeleteHandler;
import com.jc.oa.asset.service.AssetApprovalWriteBackNotifier;
import com.jc.oa.customer.service.CustomerDeleteWritebackHandler;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackNotifier;
import com.jc.oa.hros.attendance.service.AttendanceCancelLeaveHandler;
import com.jc.oa.hros.attendance.service.AttendanceLeaveHandler;
import com.jc.oa.hros.attendance.service.AttendanceOvertimeHandler;
import com.jc.oa.hros.attendance.service.AttendancePatchCardHandler;
import com.jc.oa.hros.attendance.service.AttendanceShiftExchangeHandler;
import com.jc.oa.hros.payroll.service.PayrollApprovalWriteBackNotifier;
import com.jc.oa.hros.personnel.service.PersonnelFormalWritebackHandler;
import com.jc.oa.hros.personnel.service.PersonnelHireWritebackHandler;
import com.jc.oa.hros.personnel.service.PersonnelResignWritebackHandler;
import com.jc.oa.hros.personnel.service.PersonnelTransferWritebackHandler;
import com.jc.oa.project.service.ProjectDeleteWritebackHandler;
import com.jc.oa.reim.service.ReimWritebackHandler;
import com.jc.oa.supplier.service.SupplierDeleteWritebackHandler;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 回写注册表守卫 (2026-11-03 表单回写策略化刀): {@link ApprovalTypeEnum} 全部码位必须在
 * 「handler 承接」或 {@link ApprovalWritebackNotifier#NO_WRITEBACK_TYPES} 显式声明里二选一 ——
 * 新增一种 form_type 漏登记回写后果 = 此测试红点名, 不再是静默不联动。
 * handler 重复声明同码在 dispatcher 构造期即炸 (toMap 重复键), 本测试另显式断言双保险。
 * 纯单测: 不启 Spring 上下文, 逐类实例化全部 handler (supports() 纯常量码表, 不依赖注入字段)。
 */
@Tag("release-boundary")
class ApprovalWritebackRegistryGuardTest {

    private final List<ApprovalWritebackHandler> handlers = List.of(
            handler(ArCustMapDeleteHandler.class),
            handler(AssetApprovalWriteBackNotifier.class),
            handler(CustomerDeleteWritebackHandler.class),
            handler(AttendanceCancelLeaveHandler.class),
            handler(AttendanceLeaveHandler.class),
            handler(AttendanceOvertimeHandler.class),
            handler(AttendancePatchCardHandler.class),
            handler(AttendanceShiftExchangeHandler.class),
            handler(PayrollApprovalWriteBackNotifier.class),
            handler(PersonnelFormalWritebackHandler.class),
            handler(PersonnelHireWritebackHandler.class),
            handler(PersonnelResignWritebackHandler.class),
            handler(PersonnelTransferWritebackHandler.class),
            handler(ProjectDeleteWritebackHandler.class),
            handler(ReimWritebackHandler.class),
            handler(SupplierDeleteWritebackHandler.class));

    private static <T extends ApprovalWritebackHandler> T handler(Class<T> type) {
        return mock(type, withSettings().defaultAnswer(CALLS_REAL_METHODS));
    }

    @Test
    void everyEnumCodeRegisteredOrDeclaredNoWriteback() {
        Set<Integer> covered = new HashSet<>();
        for (ApprovalWritebackHandler handler : handlers) {
            for (Integer code : handler.supports()) {
                assertThat(covered.add(code)).as("码位 %s 重复声明: %s", code, handler).isTrue();
            }
        }
        for (ApprovalTypeEnum type : ApprovalTypeEnum.values()) {
            assertThat(covered.contains(type.code())
                    || ApprovalWritebackNotifier.NO_WRITEBACK_TYPES.contains(type.code()))
                    .as("枚举码位 %s(%s) 未登记回写 handler 也未声明不回写", type.code(), type.text())
                    .isTrue();
        }
        if (!ApprovalWritebackNotifier.NO_WRITEBACK_TYPES.isEmpty()) {
            assertThat(covered).doesNotContainAnyElementsOf(ApprovalWritebackNotifier.NO_WRITEBACK_TYPES);
        }
    }
}
