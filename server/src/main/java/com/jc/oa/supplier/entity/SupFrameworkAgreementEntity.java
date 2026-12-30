package com.jc.oa.supplier.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/** 生效的供应商框架协议。结算快照独立保留，档案移除时物理删除。 */
@Getter
@Setter
@TableName("sup_framework_agreement")
public class SupFrameworkAgreementEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long supplierId;
    private String agreementNo;
    private LocalDate signedOn;
    private String remark;
    private Boolean isDefault;
    private Boolean legacyOrigin;
}
