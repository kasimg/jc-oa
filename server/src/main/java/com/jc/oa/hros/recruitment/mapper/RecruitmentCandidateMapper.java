package com.jc.oa.hros.recruitment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.entity.RecruitmentCandidateEntity;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * hros_rec_candidate mapper —— 分页/查重单表 wrapper; 漏斗计数与渠道/职位挂档计数走
 * 一条聚合 @Select (红线 D19: 聚合禁 Java 内存拼大表), 投影 record 出参零 Map。
 */
@Mapper
public interface RecruitmentCandidateMapper extends BaseMapper<RecruitmentCandidateEntity> {

    /** 漏斗档位计数行 (status → 未删候选人数) */
    record StageCountRow(int status, long cnt) {
    }

    /** 渠道挂档计数行 (channel_id → 未删候选人数) */
    record ChannelCountRow(long channelId, long cnt) {
    }

    /** 职位挂档计数行 (position_id → 未删候选人数; 未挂职位的存量行不入组) */
    record PositionCountRow(long positionId, long cnt) {
    }

    /** 全档位候选计数 (未删行; 软删口径写死 SQL, 漏斗统计一次查回) */
    @Select("""
        select status, count(*) as cnt
        from hros_rec_candidate
        where deleted = false
        group by status
        """)
    List<StageCountRow> countByStatus();

    /** 全档位候选计数 · 组织域受限档 (限定可见岗位集; 聚合仍走 SQL, 红线 D19 禁内存拼;
     *  空集调用方先短路不出 SQL) */
    @Select("""
        <script>
        select status, count(*) as cnt
        from hros_rec_candidate
        where deleted = false and position_id in
        <foreach collection='positionIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach>
        group by status
        </script>
        """)
    List<StageCountRow> countByStatusIn(@Param(RecruitmentConstants.PARAM_POSITION_IDS) Collection<Long> positionIds);

    /** 全渠道挂档计数 (未删行; 渠道列表计数与删除守卫共用) */
    @Select("""
        select channel_id, count(*) as cnt
        from hros_rec_candidate
        where deleted = false
        group by channel_id
        """)
    List<ChannelCountRow> countByChannel();

    /** 全职位挂档计数 (未删行且已挂 position_id; 职位分页「已投候选人数」一次查回, 红线 D19 禁内存拼) */
    @Select("""
        select position_id, count(*) as cnt
        from hros_rec_candidate
        where deleted = false and position_id is not null
        group by position_id
        """)
    List<PositionCountRow> countByPosition();
}
