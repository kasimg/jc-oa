package com.jc.oa.customer.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 客户删除的遗留绑定清理写口: kb_doc.customer_id 置空 (文档保留)。
 * kb_doc 为已裁域遗留表, 仓内无 Java 实体/依赖 (跨域 SQL 表映射自动推导不覆盖);
 * 归属跨域写无法走域门面, 在此收单点并由任务计划 §四 登记例外。
 */
@Mapper
public interface CustomerDeleteMapper {

    /** 知识库文档解除客户绑定 (空行不动; 幂等) */
    @Update("update kb_doc set customer_id = null, updated_at = now() "
            + "where customer_id = #{customerId} and customer_id is not null")
    int clearKbDocCustomer(@Param("customerId") long customerId);
}