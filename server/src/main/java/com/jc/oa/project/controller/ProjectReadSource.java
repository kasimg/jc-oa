package com.jc.oa.project.controller;

import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.project.service.ProjectQueryService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link ProjectRowsSource} 的 project 域实现 —— 与 {@link ProjectQueryService} 同一
 * 数据源 ({@link ProjectQueryService#rows()}), 聚合路径与 ReadGate 端点路径两口同源不分叉。
 * 包落位 ..controller.. (分层门禁: 只有 Controller/Service 层可访问 service, 同 contributor 先例)。
 */
@Component
@RequiredArgsConstructor
public class ProjectReadSource implements ProjectRowsSource {

    private final ProjectQueryService projectQueryService;

    @Override
    public List<?> projectRows() {
        return projectQueryService.allRows();
    }
}
