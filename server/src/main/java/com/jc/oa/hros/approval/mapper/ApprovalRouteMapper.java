package com.jc.oa.hros.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.approval.entity.ApprovalRouteEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_approval_route mapper —— 单表 wrapper (红线 D19);
 * 三重唯一 (规则名/优先级/默认分支) 走等值查 + partial unique 兜底。
 */
@Mapper
public interface ApprovalRouteMapper extends BaseMapper<ApprovalRouteEntity> {
}
