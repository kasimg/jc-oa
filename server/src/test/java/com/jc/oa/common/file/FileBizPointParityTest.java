package com.jc.oa.common.file;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.customer.CustomerConstants;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.inquiry.InquiryConstants;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.supplier.SupplierConstants;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 附件通道六域写点双源校验 (2026-11-07 域边界从严刀): FileConstants 六点以字面量自持
 * (common 不反向依赖业务域包, 照 KBFILE/CHECKIN 自持先例), 与各域 Constants 对应值
 * 逐字比对防漂移 —— 改点值两处必须同步, 测试代码不受 import 闸限制, 漂移即红。
 * reim.apply 例: reim 域写端点随刀3迁引擎退役 (ReimConstants 不再持点), 上传闸自持词
 * 以字面量钉 (sys_menu 种子与金矩阵同值)。
 */
@Tag("release-boundary")
class FileBizPointParityTest {

    @Test
    void file_self_held_points_match_domain_constants() {
        assertThat(FileConstants.SETTLE_BILL_UPLOAD_POINT).isEqualTo(SettleConstants.BILL_UPLOAD_POINT);
        assertThat(FileConstants.REIM_APPLY_POINT).isEqualTo("reim.apply");
        assertThat(FileConstants.AR_ENTRY_POINT).isEqualTo(ArConstants.ENTRY);
        assertThat(FileConstants.CONTRACT_EDIT_POINT).isEqualTo(CustomerConstants.CONTRACT_EDIT_POINT);
        assertThat(FileConstants.SUPPLIER_SELF_EDIT_POINT).isEqualTo(SupplierConstants.SELF_EDIT_POINT);
        assertThat(FileConstants.PERSONNEL_EMPLOYEE_EDIT_POINT).isEqualTo(PersonnelConstants.EMPLOYEE_EDIT_POINT);
        assertThat(FileConstants.DEMAND_UPLOAD_POINT).isEqualTo(DemandConstants.USE_POINT);
        assertThat(FileConstants.INQUIRY_UPLOAD_POINT).isEqualTo(InquiryConstants.EDIT_POINT);
    }
}
