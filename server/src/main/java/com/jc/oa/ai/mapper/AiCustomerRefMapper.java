package com.jc.oa.ai.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * cus_customer live 行只读投影 (单表无聚合跨域读 = 纯投影, 免登记): 客户批量匹配池。
 * 写死 deleted 过滤 —— 已删客户不进池。禁写。
 */
@Mapper
public interface AiCustomerRefMapper {

    /** 客户 live 行 (匹配三字段 + 主键 + 商务归属，供 ADR 0027 客户页签裁行) */
    record CustomerRow(Long id, String code, String name, String shortName, String bizOwner, String bizOwners) {
    }

    /** 全部 live 客户, id 升序 (候选序即此序) */
    @Select("select id, code, name, short_name, biz_owner, coalesce(biz_owners::text, '[]') as biz_owners "
            + "from cus_customer where deleted = false order by id")
    List<CustomerRow> customers();
}
