package com.jc.oa.ar.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.ar.entity.FinCustMapEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * fin_cust_map mapper (单表查走 wrapper, 零 XML)。
 * 排序 (契约 §1: id ASC) 在 service 组装; pdf 查重 (AR-0004) 走 wrapper count。
 */
@Mapper
public interface FinCustMapMapper extends BaseMapper<FinCustMapEntity> {
}
