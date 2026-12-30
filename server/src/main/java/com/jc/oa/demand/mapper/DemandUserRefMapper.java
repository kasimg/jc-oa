package com.jc.oa.demand.mapper;

import com.jc.oa.demand.DemandConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * sys_user 跨域只读投影 (受理人/代录提交人存在性与显示名快照单源; 照 TaskUserRefMapper
 * 消费域单表投影先例 —— demand 域不引 system 域 mapper/entity, 禁写)。
 *
 * <p>判据 = 未删 + 启用 (status=0) 即有 OA 账号; 缺行/停用由调用方按「不可用」拒
 * (DEMAND-1009 / COMMON-0001)。</p>
 */
@Mapper
public interface DemandUserRefMapper {

    /** 人员投影行 (显示名 nickname 空折用户名; enabled = status=0 可登录) */
    record PersonRow(long userId, String displayName, boolean enabled) {
    }

    /** 按 id 取人 (单行; 已删账号不回行) */
    @Select("""
            select u.id as userId,
                   coalesce(nullif(trim(u.nickname), ''), u.username) as displayName,
                   u.status = 0 as enabled
              from sys_user u
             where u.deleted = false
               and u.id = #{userId}
            """)
    PersonRow person(@Param(DemandConstants.PARAM_USER_ID) long userId);
}