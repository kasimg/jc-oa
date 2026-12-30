package com.jc.oa.hros.contract.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 电子合同登记行 (V122 hros_con_contract; 台账桩: 无外部签署对接)。
 * status 只存 1 履行中 / 4 已解除 —— 即将到期/已到期为读时现算展示态 (V122 头注裁剪口径);
 * endDate 固定期限必填、无固定期限留空 (CON-1008/1009 代码闸)。
 */
@Getter
@Setter
@TableName("hros_con_contract")
public class EcontractEntity extends BaseEntity {

    /** 员工 id (hros_employee 逻辑外键, 写侧 CON-1005) */
    private Long employeeId;

    /** 合同编号 (未删行内唯一, CON-1002) */
    private String contractNo;

    /** 合同类型 1 劳动合同 / 2 保密协议 / 3 实习协议 */
    private Integer contractType;

    /** 期限类型 1 固定期限 / 2 无固定期限 */
    private Integer termType;

    /** 起始日 */
    private LocalDate startDate;

    /** 到期日 (无固定期限 = null) */
    private LocalDate endDate;

    /** 状态 1 履行中 / 4 已解除 (DB 落库两态) */
    private Integer status;

    /** 备注 (可空) */
    private String remark;
}
