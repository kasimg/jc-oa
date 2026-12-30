package com.jc.oa.project.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 换客户旧关联提示跨域只读投影 (ticket 06): 原客户合同/成交询报价关联本项目清单.
 * *RefMapper 投影形态, 全文件禁写、无聚合; 解除关联写走归属域窄写服务.
 */
@Mapper
public interface PrjCustomerUnlinkRefMapper {

    @Select("""
        <script>
        select id, customer_id, no, name, project_ids::text as project_ids
        from cus_contract
        where deleted = false and customer_id in
        <foreach collection='customerIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>
        order by id
        </script>
        """)
    List<ContractRef> contractsForCustomers(@Param("customerIds") List<Long> customerIds);

    @Select("""
        <script>
        select id, customer_id, project_id, data_type, stage
        from inquiry_quote
        where deleted = false and project_id in
        <foreach collection='projectIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach>
        order by id
        </script>
        """)
    List<InquiryRef> inquiriesForProjects(@Param("projectIds") List<Long> projectIds);

    record ContractRef(Long id, Long customerId, String no, String name, String projectIds) {
    }

    record InquiryRef(Long id, Long customerId, Long projectId, String dataType, String stage) {
    }
}
