package com.jc.oa.reim.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.reim.entity.ReimLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * reim_log mapper (单表查走 wrapper, 零 XML)。
 * 留痕行的会话反查 (created_by → 登录名) 走 {@link ReimUserRefMapper}
 * (2026-11-06 数据域清欠期②报销纯投影收编迁出)。
 */
@Mapper
public interface ReimLogMapper extends BaseMapper<ReimLogEntity> {
}
