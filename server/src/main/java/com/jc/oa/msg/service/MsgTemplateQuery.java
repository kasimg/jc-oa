package com.jc.oa.msg.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.msg.MsgErrorCode;
import com.jc.oa.msg.dto.MsgTemplateView.ListResult;
import com.jc.oa.msg.dto.MsgTemplateView.Log;
import com.jc.oa.msg.dto.MsgTemplateView.Row;
import com.jc.oa.msg.dto.MsgTemplateView.Var;
import com.jc.oa.msg.entity.SysMsgTemplateEntity;
import com.jc.oa.msg.mapper.MsgAdminRefMapper;
import com.jc.oa.msg.mapper.MsgTemplateMapper;
import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateQuery;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 消息模板管理读映射 —— sys_msg_template 存量行 + 代码侧变量契约 + 编辑留痕。
 * 代码未注册的模板只读 (editable=false), 变量名沿用库内 variables 白名单。
 */
@Component
@RequiredArgsConstructor
public class MsgTemplateQuery {

    private final MsgTemplateMapper templateMapper;
    private final MsgAdminRefMapper adminRefMapper;
    private final NotifyTemplateQuery contracts;

    @Transactional(readOnly = true)
    public ListResult list() {
        Map<Long, List<Log>> logs = logsByTemplate();
        List<Row> rows = new ArrayList<>();
        for (SysMsgTemplateEntity row : templateMapper.selectList(
                Wrappers.<SysMsgTemplateEntity>lambdaQuery().orderByAsc(SysMsgTemplateEntity::getId))) {
            rows.add(toRow(row, logs.get(row.getId())));
        }
        return new ListResult(rows);
    }

    @Transactional(readOnly = true)
    public Row row(String msgType) {
        SysMsgTemplateEntity row = require(msgType);
        return toRow(row, logsByTemplate().get(row.getId()));
    }

    @Transactional(readOnly = true)
    public SysMsgTemplateEntity require(String msgType) {
        SysMsgTemplateEntity row = find(msgType);
        if (row == null) {
            throw MsgErrorCode.TPL_NOT_FOUND.of();
        }
        return row;
    }

    /**
     * 软查: 缺失/空键返 null, 供发送面模板缺失降级 (warn 跳过不回滚)。
     * 与 {@link #require} 构成同值域双形态 —— msg_type 库层 UK (V6), 裸 selectOne
     * 唯一键断言轨, 数据脏多行即 fail loud。
     */
    @Transactional(readOnly = true)
    public SysMsgTemplateEntity find(String msgType) {
        if (!OaTexts.hasText(msgType)) {
            return null;
        }
        return templateMapper.selectOne(Wrappers.<SysMsgTemplateEntity>lambdaQuery()
                .eq(SysMsgTemplateEntity::getMsgType, OaTexts.trim(msgType)));
    }

    private Row toRow(SysMsgTemplateEntity row, List<Log> logs) {
        NotifyCatalog.Template<?> contract = contracts.find(row.getMsgType());
        return new Row(row.getMsgType(), OaTexts.text(row.getName()),
                OaTexts.text(row.getTitleTpl()), OaTexts.text(row.getContentTpl()),
                OaTexts.text(row.getDefaultTitle()), OaTexts.text(row.getDefaultContent()),
                varsOf(row, contract), contract != null, minute(row.getUpdatedAt()),
                logs == null ? List.of() : logs);
    }

    private static List<Var> varsOf(SysMsgTemplateEntity row, NotifyCatalog.Template<?> contract) {
        List<Var> vars = new ArrayList<>();
        if (contract != null) {
            for (NotifyCatalog.Var var : contract.vars()) {
                vars.add(new Var(var.name(), var.label(), var.type(), var.sample()));
            }
            return vars;
        }
        for (String name : OaJsonb.readStrList(row.getVariables())) {
            vars.add(new Var(name, name, NotifyConstants.VAR_TYPE_TEXT, OaConstants.EMPTY));
        }
        return vars;
    }

    private Map<Long, List<Log>> logsByTemplate() {
        Map<Long, List<Log>> out = new LinkedHashMap<>();
        for (MsgAdminRefMapper.LogRow log : adminRefMapper.logs()) {
            out.computeIfAbsent(log.tid(), key -> new ArrayList<>()).add(new Log(log.action(),
                    OaTexts.text(log.who()), minute(log.createdAt()),
                    joined(log.oldTitle(), log.oldContent()),
                    joined(log.newTitle(), log.newContent())));
        }
        return out;
    }

    private static String joined(String title, String content) {
        return String.format(NotifyConstants.FMT_TPL_LOG, OaTexts.text(title), OaTexts.text(content));
    }

    private static String minute(LocalDateTime time) {
        return time == null ? null : OaTime.MINUTE.format(time);
    }
}
