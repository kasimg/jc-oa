package com.jc.oa.msg.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.msg.MsgErrorCode;
import com.jc.oa.msg.dto.MsgTemplateRequest.Restore;
import com.jc.oa.msg.dto.MsgTemplateRequest.Save;
import com.jc.oa.msg.dto.MsgTemplateView.Row;
import com.jc.oa.msg.entity.SysMsgTemplateEntity;
import com.jc.oa.msg.mapper.MsgTemplateLogMapper;
import com.jc.oa.msg.mapper.MsgTemplateMapper;
import com.jc.oa.msg.mapping.MsgTemplateMapping;
import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 模板写服务 —— 保存/恢复只改 title_tpl/content_tpl, 变量契约以代码登记为准;
 * 每次变更追加 sys_msg_template_log (append-only), 已发送消息不回溯 (V6 表注释同口径)。
 */
@Service
@RequiredArgsConstructor
public class MsgTemplateWriteService {

    private final MsgTemplateMapper templateMapper;
    private final MsgTemplateLogMapper logMapper;
    private final NotifyTemplateQuery contracts;
    private final MsgTemplateQuery query;

    @Transactional
    public Row save(Save req) {
        SysMsgTemplateEntity row = query.require(req.msgType());
        NotifyCatalog.Template<?> contract = contractOf(row.getMsgType());
        String title = required(req.title(), MsgErrorCode.TPL_TITLE_REQUIRED);
        String content = required(req.content(), MsgErrorCode.TPL_CONTENT_REQUIRED);
        if (title.length() > NotifyConstants.TEMPLATE_TITLE_MAX) {
            throw MsgErrorCode.TPL_TITLE_TOO_LONG.of();
        }
        if (content.length() > NotifyConstants.TEMPLATE_CONTENT_MAX) {
            throw MsgErrorCode.TPL_CONTENT_TOO_LONG.of();
        }
        MsgTemplateMapping.requireContract(title, content, contract.names());
        write(row, NotifyConstants.ACTION_UPDATE, title, content);
        return query.row(row.getMsgType());
    }

    @Transactional
    public Row restore(Restore req) {
        SysMsgTemplateEntity row = query.require(req.msgType());
        NotifyCatalog.Template<?> contract = contractOf(row.getMsgType());
        String title = required(row.getDefaultTitle(), MsgErrorCode.TPL_TITLE_REQUIRED);
        String content = required(row.getDefaultContent(), MsgErrorCode.TPL_CONTENT_REQUIRED);
        MsgTemplateMapping.requireContract(title, content, contract.names());
        write(row, NotifyConstants.ACTION_RESTORE, title, content);
        return query.row(row.getMsgType());
    }

    private NotifyCatalog.Template<?> contractOf(String msgType) {
        NotifyCatalog.Template<?> contract = contracts.find(msgType);
        if (contract == null) {
            throw MsgErrorCode.TPL_NOT_EDITABLE.of();
        }
        return contract;
    }

    private void write(SysMsgTemplateEntity row, String action, String title, String content) {
        logMapper.insertLog(row.getId(), action, row.getTitleTpl(), row.getContentTpl(),
                title, content, ActorUtils.idOrNull());
        row.setTitleTpl(title);
        row.setContentTpl(content);
        templateMapper.updateById(row);
    }

    private static String required(String value, MsgErrorCode code) {
        if (!OaTexts.hasText(value)) {
            throw code.of();
        }
        return OaTexts.trim(value);
    }
}
