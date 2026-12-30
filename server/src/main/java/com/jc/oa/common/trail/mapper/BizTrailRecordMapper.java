package com.jc.oa.common.trail.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.common.trail.entity.BizTrailRecordEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 统一业务留痕表 mapper (append-only): 只使用 BaseMapper 的 insert/select, 不提供 update/delete 调用。
 */
@Mapper
public interface BizTrailRecordMapper extends BaseMapper<BizTrailRecordEntity> {

    /** 在册账号 ID 集合 (存量结算申请草稿留痕判归属: 悬空 ID 回落姓名快照, ADR-0022) */
    @Select("select id from sys_user where deleted = false")
    List<Long> existingUserIds();
}
