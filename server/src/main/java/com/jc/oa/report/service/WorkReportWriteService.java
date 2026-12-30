package com.jc.oa.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.report.dto.ReceiverCfgSaveRequest;
import com.jc.oa.report.dto.WorkReportRowView;
import com.jc.oa.report.dto.WorkReportSubmitRequest;
import com.jc.oa.report.ReportProps;
import com.jc.oa.report.entity.WorkReportEntity;
import com.jc.oa.report.entity.WorkReportLogEntity;
import com.jc.oa.report.entity.WorkReportReceiverCfgEntity;
import com.jc.oa.report.enums.WorkReportLogActionEnum;
import com.jc.oa.report.factory.ReportFactory;
import com.jc.oa.report.mapper.ReportUserRefMapper;
import com.jc.oa.report.mapper.WorkReportLogMapper;
import com.jc.oa.report.mapper.WorkReportMapper;
import com.jc.oa.report.mapper.WorkReportReceiverCfgMapper;
import com.jc.oa.report.mapping.ReportMapping;
import com.jc.oa.report.service.support.ReportPeriodSupport;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作汇报写服务: 提交 (首交/覆盖同口) + 保存默认汇报对象。授权 = 当事人业务闸
 * (只动自己的行, 端点不收人参数, admin 不免), 不挂功能点 —— 2026-11-03 拍板「全员填报」,
 * 照任务中心先例进 NO_GATE_PATHS + ArchUnit ALLOWLIST 双登记。
 *
 * <p>覆盖语义: 同周期重复提交原地更新 (一人一周期一行由唯一索引保证), 旧版进留痕表;
 * 通知每次都发 (汇报对象要知道「又交了一版」)。窗口语义: 端点不收日期参数, 周期由
 * 服务端按当下时刻解析 —— 交错周期这条暗道从一开始就不留。</p>
 */
@Service
@RequiredArgsConstructor
public class WorkReportWriteService {

    private final WorkReportMapper workReportMapper;
    private final WorkReportLogMapper logMapper;
    private final WorkReportReceiverCfgMapper cfgMapper;
    private final WorkReportQueryService queryService;
    private final WorkReportValidator validator;
    private final ReportNotifier notifier;
    private final ReportProps reportProps;

    /** 提交: 服务端解析当前周期 → 覆盖或首交 → 留痕 → 通知汇报对象 */
    @Transactional
    public WorkReportRowView submit(WorkReportSubmitRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        String actorName = displayName(actor);
        LocalDateTime now = OaTime.now();
        String contentJson = ReportFactory.content(req.today(), req.plan(), req.others());
        String attachmentsJson = ReportFactory.attachments(req.attachments(), now, actorName, reportProps);
        List<Long> receiverIds = ReportFactory.receiverIds(req.receiverIds(), reportProps);
        List<ReportUserRefMapper.PersonRow> people = validator.checkReceivers(receiverIds);
        String receiversJson = ReportFactory.receiversJson(receiverIds, people);
        LocalDate period = ReportPeriodSupport.currentPeriodDate(now, queryService.periodStart());
        WorkReportEntity current = queryService.findMine(actor.userId(), period);
        boolean cover = current != null;
        WorkReportEntity entity = cover ? current : new WorkReportEntity();
        ReportFactory.fill(entity, actor.userId(), actorName, period,
                contentJson, attachmentsJson, receiversJson);
        if (cover) {
            workReportMapper.updateById(entity);
        } else {
            workReportMapper.insert(entity);
        }
        writeLog(entity.getId(), cover ? WorkReportLogActionEnum.COVER : WorkReportLogActionEnum.FIRST,
                actorName);
        notifier.submitted(entity);
        return ReportMapping.row(entity);
    }

    /** 保存默认汇报对象 (一人一行 upsert; 下次提交默认带出) */
    @Transactional
    public void saveReceiverCfg(ReceiverCfgSaveRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        List<Long> receiverIds = ReportFactory.receiverIds(req.receiverIds(), reportProps);
        List<ReportUserRefMapper.PersonRow> people = validator.checkReceivers(receiverIds);
        String receiversJson = ReportFactory.receiversJson(receiverIds, people);
        WorkReportReceiverCfgEntity cfg = cfgMapper.selectOne(
                Wrappers.<WorkReportReceiverCfgEntity>lambdaQuery()
                        .eq(WorkReportReceiverCfgEntity::getUserId, actor.userId())
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (cfg == null) {
            cfg = new WorkReportReceiverCfgEntity();
            cfg.setUserId(actor.userId());
            cfg.setReceivers(receiversJson);
            cfgMapper.insert(cfg);
            return;
        }
        cfg.setReceivers(receiversJson);
        cfgMapper.updateById(cfg);
    }

    /** 留痕 (append-only: 只 insert; action 码即文案) */
    private void writeLog(long reportId, WorkReportLogActionEnum action, String actorName) {
        WorkReportLogEntity log = new WorkReportLogEntity();
        log.setReportId(reportId);
        log.setAction(action.code());
        log.setOperatorName(actorName);
        logMapper.insert(log);
    }

    /** 显示名 (nickname 空折用户名, task 同款) */
    private static String displayName(LoginPrincipal actor) {
        return OaTexts.text(OaTexts.firstNonBlank(actor.nickname(), actor.username()));
    }
}
