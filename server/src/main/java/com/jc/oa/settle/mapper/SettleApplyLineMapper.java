package com.jc.oa.settle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * settle_apply_line mapper (单表查走 wrapper, 零 XML) —— 按 apply_id 装载。
 */
@Mapper
public interface SettleApplyLineMapper extends BaseMapper<SettleApplyLineEntity> {

    /** 删前取明细 id (清理 sys_field_data 环节载体用) */
    @Select("SELECT id FROM settle_apply_line WHERE apply_id = #{applyId}")
    List<Long> idsByApplyId(@Param("applyId") long applyId);

    /** 草稿/申请物理删随删明细 (V236, 见 SettleApplyMapper.hardDeleteById) */
    @Delete("DELETE FROM settle_apply_line WHERE apply_id = #{id}")
    int hardDeleteByApplyId(@Param(SettleConstants.ID) long applyId);
}
