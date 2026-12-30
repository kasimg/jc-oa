package com.jc.oa.project.service;

import com.jc.oa.common.realtime.EventRegistry;
import com.jc.oa.common.realtime.RealtimeConstants;
import com.jc.oa.common.realtime.RealtimeSource;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapper.PrjProjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 项目域失效脉冲源 (实时事件刀 2026-11-15): 定时读侧聚合水位比对, 变了就广播
 * {@code {"type":"data-changed","domain":"projects"}}, 前端自行重拉项目读键。
 *
 * <p>判法 = 每轮各取一条 {@code count(*) || '/' || max(updated_at)} 指纹 (prj_project 与 prj_pricing
 * 各一条, 分别与上次值比对), 不逐行扫、不问细节: 新建 count 增、编辑 max 增、软删 count 减, 任一即失效;
 * 两表同轮都变也只广播一次。首轮只记录基线不广播 (页面初次加载自带数据, 重连补拉覆盖)。</p>
 *
 * <p>shortcut: 覆盖只到 prj_project / prj_pricing 两表 —— 日报、结算等对项目行的间接影响
 * (如完成量) 不在指纹内, 靠既有 KeepAlive 露面重拉兜住, 不为此扩表。</p>
 */
@Component
@RequiredArgsConstructor
public class ProjectRealtimeSource implements RealtimeSource {

    private final PrjProjectMapper projectMapper;
    private final PrjPricingMapper pricingMapper;
    private final EventRegistry registry;

    /** 上次见识的 prj_project 指纹 (首轮 null = 未建基线; 只由扫描线程读写) */
    private String lastProject;
    /** 上次见识的 prj_pricing 指纹 (同上) */
    private String lastPricing;

    @Override
    public void pulse() {
        String project = projectMapper.fingerprint();
        String pricing = pricingMapper.fingerprint();
        boolean first = lastProject == null || lastPricing == null;
        boolean changed = !first && (!project.equals(lastProject) || !pricing.equals(lastPricing));
        lastProject = project;
        lastPricing = pricing;
        if (changed) {
            registry.broadcast(RealtimeConstants.DOMAIN_PROJECTS);
        }
    }
}
