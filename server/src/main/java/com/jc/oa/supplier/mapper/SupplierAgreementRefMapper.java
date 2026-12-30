package com.jc.oa.supplier.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 供应商协议的未付清结算单引用。状态范围与收款账户绑定一致。 */
@Mapper
public interface SupplierAgreementRefMapper {

    @Select("""
        select b.agreement_id as agreementId, b.code
          from settle_bill b
         where b.supplier_id = #{supplierId} and b.agreement_id is not null
           and b.deleted = false and b.status not in (3, 7)
         order by b.id
        """)
    List<OpenBillRef> openBills(@Param("supplierId") long supplierId);

    record OpenBillRef(Long agreementId, String code) {
    }
}
