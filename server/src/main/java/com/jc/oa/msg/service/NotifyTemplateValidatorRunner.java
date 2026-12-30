package com.jc.oa.msg.service;

import com.jc.oa.msg.entity.SysMsgRouteEntity;
import com.jc.oa.msg.entity.SysMsgTemplateEntity;
import com.jc.oa.msg.mapping.MsgTemplateMapping;
import com.jc.oa.msg.mapper.MsgRouteMapper;
import com.jc.oa.msg.mapper.MsgTemplateMapper;
import com.jc.oa.msg.notify.AudienceSource;
import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyChannelWriter;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动自检: 代码登记的模板 ↔ 库内模板行 ↔ 路由 ↔ 受众/渠道 bean 是否配套。
 * 只告警不阻断启动 —— 配坏一条路由的代价是该条通知不发, 不该拖垮整个应用;
 * 发送前 {@link NotifyWriteService} 还会做一次契约校验。
 * 检查结果单一出口 {@link #problems()} (逐条已格式化文案), {@link #run} 只负责打日志;
 * 迁移后真库零问题由集成测试兜底, 漏配迁移 CI 即红 (不再只飘一条启动日志)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotifyTemplateValidatorRunner implements ApplicationRunner {

    private final NotifyTemplateQuery templates;
    private final List<AudienceSource> audiences;
    private final List<NotifyChannelWriter> writers;
    private final MsgTemplateMapper templateMapper;
    private final MsgRouteMapper routeMapper;

    /** 全量对账: 每条问题 = 一行可直接落日志的文案; 空表 = 配置齐全 */
    public List<String> problems() {
        Map<String, SysMsgTemplateEntity> rows = templateMapper.selectList(null).stream()
                .collect(Collectors.toMap(SysMsgTemplateEntity::getMsgType, row -> row, (a, b) -> a));
        Map<String, List<SysMsgRouteEntity>> routes = routeMapper.selectList(null).stream()
                .collect(Collectors.groupingBy(SysMsgRouteEntity::getTemplateKey));
        List<String> problems = new ArrayList<>();
        for (NotifyCatalog.Template<?> template : templates.all()) {
            checkTemplate(template, rows.get(template.key()),
                    routes.getOrDefault(template.key(), List.of()), problems);
        }
        for (Map.Entry<String, List<SysMsgRouteEntity>> entry : routes.entrySet()) {
            if (templates.find(entry.getKey()) == null) {
                problems.add(String.format(NotifyConstants.FMT_PROBLEM_TPL_UNREGISTERED,
                        entry.getKey()));
            }
        }
        return problems;
    }

    @Override
    public void run(ApplicationArguments args) {
        problems().forEach(log::warn);
    }

    private void checkTemplate(NotifyCatalog.Template<?> template, SysMsgTemplateEntity row,
            List<SysMsgRouteEntity> routes, List<String> problems) {
        if (row == null) {
            problems.add(String.format(NotifyConstants.FMT_PROBLEM_TPL_MISSING, template.key()));
            return;
        }
        String problem = MsgTemplateMapping.problem(row.getTitleTpl(), row.getContentTpl(),
                template.names());
        if (problem != null) {
            problems.add(String.format(NotifyConstants.FMT_PROBLEM_TPL_CONTRACT,
                    template.key(), problem));
        }
        if (routes.isEmpty()) {
            problems.add(String.format(NotifyConstants.FMT_PROBLEM_TPL_NO_ROUTE, template.key()));
        }
        for (SysMsgRouteEntity route : routes) {
            checkRoute(route, problems);
        }
    }

    private void checkRoute(SysMsgRouteEntity route, List<String> problems) {
        boolean audienceKnown = audiences.stream()
                .anyMatch(source -> source.code().equals(route.getAudienceCode()));
        if (!audienceKnown) {
            problems.add(String.format(NotifyConstants.FMT_PROBLEM_ROUTE_AUDIENCE,
                    route.getId(), route.getAudienceCode()));
        }
        boolean channelKnown = writers.stream()
                .anyMatch(writer -> writer.channel().equals(route.getChannel()));
        if (!channelKnown) {
            problems.add(String.format(NotifyConstants.FMT_PROBLEM_ROUTE_CHANNEL,
                    route.getId(), route.getChannel()));
        }
    }
}
