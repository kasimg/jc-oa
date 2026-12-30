package com.jc.oa.hros.org.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.JobChannelSaveRequest;
import com.jc.oa.hros.org.dto.JobGroupSaveRequest;
import com.jc.oa.hros.org.dto.JobLevelSaveRequest;
import com.jc.oa.hros.org.entity.OrgJobChannelEntity;
import com.jc.oa.hros.org.entity.OrgJobGroupEntity;
import com.jc.oa.hros.org.entity.OrgJobLevelEntity;
import org.springframework.stereotype.Component;

/**
 * 职级三层写路径实体造行单源 (红线 E20: new + set 住 factory/)。
 * 通道/分组/职级的文本归一与缺省值在此收口; 唯一性/归属校验在写服务。
 */
@Component
public class OrgJobLevelFactory {

    /** 通道实体 (isGroup 缺省 false; 排序缺省 99 尾置照原站) */
    public OrgJobChannelEntity channel(JobChannelSaveRequest req) {
        OrgJobChannelEntity e = new OrgJobChannelEntity();
        e.setName(OaTexts.text(OaTexts.trim(req.name())));
        e.setIsGroup(req.isGroup() != null && req.isGroup());
        e.setSort(req.sort() == null ? OrgConstants.JOB_CHANNEL_DEFAULT_SORT : req.sort());
        return e;
    }

    /** 旧「序列名」兜底建通道 (兼容旧平铺写口, 排序取模板通道同档 90) */
    public OrgJobChannelEntity channelByName(String name, boolean isGroup) {
        OrgJobChannelEntity e = new OrgJobChannelEntity();
        e.setName(OaTexts.text(OaTexts.trim(name)));
        e.setIsGroup(isGroup);
        e.setSort(OrgConstants.JOB_CHANNEL_LEGACY_SORT);
        return e;
    }

    /** 分组实体 (排序缺省 0) */
    public OrgJobGroupEntity group(JobGroupSaveRequest req, Long supChannelId) {
        OrgJobGroupEntity e = new OrgJobGroupEntity();
        e.setName(OaTexts.text(OaTexts.trim(req.name())));
        e.setSupChannelId(supChannelId);
        e.setSort(req.sort() == null ? OrgConstants.DEFAULT_SORT : req.sort());
        return e;
    }

    /**
     * 职级实体: 新三层字段必写, 旧序列镜像列仅在调用方传了 seriesName 时回写
     * (旧前端弹窗兼容; 新写口留空, 见 V127 注释)。
     */
    public OrgJobLevelEntity level(JobLevelSaveRequest req, Long channelId, Long groupId, int grade) {
        OrgJobLevelEntity e = new OrgJobLevelEntity();
        e.setName(OaTexts.text(OaTexts.trim(req.name())));
        e.setGrade(grade);
        e.setChannelId(channelId);
        e.setGroupId(groupId);
        e.setCode(OaTexts.blankToNull(OaTexts.trim(req.code())));
        if (OaTexts.hasText(req.seriesName())) {
            e.setSeries(OaTexts.text(OaTexts.trim(req.series())).toUpperCase());
            e.setSeriesName(OaTexts.text(OaTexts.trim(req.seriesName())));
            e.setLevelNo(req.levelNo() == null ? grade : req.levelNo());
        }
        e.setSort(req.sort() == null ? OrgConstants.DEFAULT_SORT : req.sort());
        return e;
    }

    /** 按职等批量建级实体 (命名「分组名-职等」/「通道名-职等」由调用方算好传入) */
    public OrgJobLevelEntity bulkLevel(String name, Long channelId, Long groupId, int grade) {
        OrgJobLevelEntity e = new OrgJobLevelEntity();
        e.setName(name);
        e.setGrade(grade);
        e.setChannelId(channelId);
        e.setGroupId(groupId);
        e.setSort(OrgConstants.DEFAULT_SORT);
        return e;
    }

    /** 模板职级实体 (只写新三层字段, 不碰旧镜像列) */
    public OrgJobLevelEntity templateLevel(String name, Long channelId, int grade) {
        OrgJobLevelEntity e = new OrgJobLevelEntity();
        e.setName(name);
        e.setGrade(grade);
        e.setChannelId(channelId);
        e.setSort(OrgConstants.DEFAULT_SORT);
        return e;
    }
}
