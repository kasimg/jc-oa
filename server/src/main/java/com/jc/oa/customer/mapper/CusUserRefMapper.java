package com.jc.oa.customer.mapper;

import com.jc.oa.customer.CustomerConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 客户域跨域只读反查 (sys_user; 禁写)。消费 = ContractQueryService 合同行 by (创建人昵称)。
 * 2026-11-07 数据域清欠期② 自 CusContractMapper.nicknameOf 原样搬入 (SQL 不变)。
 */
@Mapper
public interface CusUserRefMapper {

    /** 创建人昵称 → 抓包 contracts[].by (跨域只读, 无则返回 null) */
    @Select("select nickname from sys_user where id = #{userId} and deleted = false")
    String nicknameOf(@Param(CustomerConstants.USER_ID) Long userId);
}
