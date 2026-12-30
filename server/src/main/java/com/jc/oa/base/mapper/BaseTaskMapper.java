package com.jc.oa.base.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.entity.BaseTaskEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地任务 mapper (单表查走 wrapper)。带项目名/基地名的任务行集查询 (join prj_project + base_info)
 * 2026-11-07 迁 {@link BaseTaskRefMapper} (SQL 不变)。
 */
@Mapper
public interface BaseTaskMapper extends BaseMapper<BaseTaskEntity> {

    /** 悲观行锁: 串行化同任务日报写入、量结、解锁与重结并发窗口 */
    @Select("""
            select * from base_task
             where id = #{id} and deleted = false
             for update
            """)
    BaseTaskEntity selectByIdForUpdate(@Param(BaseConstants.PARAM_ID) long id);
}
