package com.jc.oa.settle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * settle_customer mapper (单表查走 wrapper, 零 XML) —— 项目×归属月唯一头行。
 */
@Mapper
public interface SettleCustomerMapper extends BaseMapper<SettleCustomerEntity> {

    /** 项目×归属月事务级咨询锁: 串行化同月新建/迁月占用校验与落库 (ticket 05) */
    @Select("select pg_advisory_xact_lock(hashtext(#{key}))")
    Object lockMonth(@Param("key") String key);
}
