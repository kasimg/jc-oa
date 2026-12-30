package com.jc.oa.fin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.fin.entity.ExpNodeEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * exp_node mapper (V18 种子树; 零 XML, wrapper 查询)。
 * fin 域自有 (2026-11-06 数据域清欠期②簇C 拍板); reim 域经 ReimExpRefMapper 只读投影。
 */
@Mapper
public interface ExpNodeMapper extends BaseMapper<ExpNodeEntity> {
}
