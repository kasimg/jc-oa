package com.jc.oa.hros.org.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.JobChannelView;
import com.jc.oa.hros.org.dto.JobGroupView;
import com.jc.oa.hros.org.dto.JobLevelChannelTreeView;
import com.jc.oa.hros.org.dto.JobLevelNodeView;
import com.jc.oa.hros.org.dto.JobLevelView;
import com.jc.oa.hros.org.entity.OrgJobChannelEntity;
import com.jc.oa.hros.org.entity.OrgJobGroupEntity;
import com.jc.oa.hros.org.entity.OrgJobLevelEntity;
import java.util.List;

/**
 * 职级三层读映射单源 (红线 E20: 纯函数单向 entity→view, 跨表反查参数化传入)。
 * channel/group 名称由查询侧一次反查后拼入, 查无折空串。
 */
public final class OrgJobLevelMapping {

    private OrgJobLevelMapping() {
    }

    /** 通道行视图 (currentLevelCount 由查询侧现数传入) */
    public static JobChannelView channelView(OrgJobChannelEntity c, int currentLevelCount) {
        return new JobChannelView(c.getId(), OaTexts.text(c.getName()),
                c.getIsGroup() != null && c.getIsGroup(), c.getSort(), currentLevelCount);
    }

    /** 分组行视图 */
    public static JobGroupView groupView(OrgJobGroupEntity g, String channelName) {
        return new JobGroupView(g.getId(), OaTexts.text(g.getName()), g.getSupChannelId(),
                OaTexts.text(channelName), g.getSort());
    }

    /** 职级平铺行视图 (旧镜像列照实回显, 新三层字段追加) */
    public static JobLevelView levelView(OrgJobLevelEntity l, String channelName, String groupName) {
        return new JobLevelView(l.getId(), OaTexts.text(l.getName()), OaTexts.text(l.getCode()),
                OaTexts.text(l.getSeries()), OaTexts.text(l.getSeriesName()), l.getLevelNo(),
                l.getSort(), l.getGrade(), l.getChannelId(), OaTexts.text(channelName),
                l.getGroupId(), OaTexts.text(groupName));
    }

    /** 职级树叶子视图 (selectName = 「通道/职级」原站下拉名口径) */
    public static JobLevelNodeView levelNode(OrgJobLevelEntity l, String channelName, String groupName) {
        String selectName = String.format(OrgConstants.JOB_LEVEL_SELECT_NAME,
                OaTexts.text(channelName), OaTexts.text(l.getName()));
        return new JobLevelNodeView(l.getId(), OaTexts.text(l.getName()), l.getGrade(),
                l.getGroupId(), OaTexts.text(groupName), l.getSort(), selectName);
    }

    /** 通道树节点 (levels 已按职等升序取好) */
    public static JobLevelChannelTreeView channelTree(OrgJobChannelEntity c,
            List<JobLevelNodeView> levels) {
        return new JobLevelChannelTreeView(c.getId(), OaTexts.text(c.getName()),
                c.getIsGroup() != null && c.getIsGroup(), c.getSort(), levels);
    }
}
