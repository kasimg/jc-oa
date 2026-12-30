package com.jc.oa.flow.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.flow.FlowConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.flow.dto.FlowFileView;
import com.jc.oa.flow.dto.FlowInstRowView;
import com.jc.oa.flow.dto.FlowInstView;
import com.jc.oa.flow.dto.FlowNodeView;
import com.jc.oa.flow.dto.FlowTypeView;
import com.jc.oa.flow.entity.FlowDefEntity;
import com.jc.oa.flow.entity.FlowFormEntity;
import com.jc.oa.flow.entity.FlowInstanceEntity;
import com.jc.oa.flow.entity.FlowRecordEntity;
import com.jc.oa.flow.mapper.FlowDefMapper;
import com.jc.oa.flow.mapper.FlowFormMapper;
import com.jc.oa.flow.mapper.FlowInstanceMapper;
import com.jc.oa.flow.mapper.FlowRecordMapper;
import com.jc.oa.flow.mapper.FlowUserRefMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.handler.OaJsonb;

/**
 * flow 域只读历史聚合 (V169 刀B 起写链退役, 本服务只服务 /flowrec 历史入口):
 * flowTypes (flow_form id ASC, 挂最新 flow_def) + flowInsts (flow_instance id DESC
 * 顶新, steps 从 flow_record id ASC 组装)。派生键不落列: defId 由 code 推导 /
 * cur=current_seq-1 / ver 现算 / files 剥 data._files / urges 现算 (历史催办次数,
 * 同一份 flow_record 的 action=4 那一格)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class FlowQueryService {

    private final FlowFormMapper formMapper;
    private final FlowDefMapper defMapper;
    private final FlowInstanceMapper instMapper;
    private final FlowRecordMapper recordMapper;
    private final FlowUserRefMapper userRefMapper;

    /** tables.flowTypes[] — 模板定义 (按 flow_form.id ASC) */
    public List<FlowTypeView> typeRows() {
        Map<Long, FlowDefEntity> latest = latestDefs();
        List<FlowTypeView> out = new ArrayList<>();
        for (FlowFormEntity form : formMapper.selectList(
                Wrappers.<FlowFormEntity>lambdaQuery().orderByAsc(FlowFormEntity::getId))) {
            out.add(typeRow(form, latest.get(form.getId())));
        }
        return out;
    }

    /** tables.flowInsts[] — 实例聚合 (按 flow_instance.id DESC, flowrec/flowtodo 顶新) */
    public List<FlowInstView> instRows() {
        List<FlowInstanceEntity> insts = instMapper.selectList(
                Wrappers.<FlowInstanceEntity>lambdaQuery().orderByDesc(FlowInstanceEntity::getId));
        Map<Long, List<FlowRecordEntity>> byInst = insts.isEmpty() ? Map.of()
                : recordMapper.selectList(Wrappers.<FlowRecordEntity>lambdaQuery()
                        .in(FlowRecordEntity::getInstanceId,
                                insts.stream().map(FlowInstanceEntity::getId).toList())
                        .orderByAsc(FlowRecordEntity::getId))
                        .stream().collect(Collectors.groupingBy(FlowRecordEntity::getInstanceId,
                                LinkedHashMap::new, Collectors.toList()));
        Map<Long, String> accts = approverAccounts();
        Map<String, String> roleNames = roleNames();
        List<FlowInstView> out = new ArrayList<>();
        for (FlowInstanceEntity inst : insts) {
            out.add(instRow(inst, byInst.getOrDefault(inst.getId(), List.of()), accts, roleNames));
        }
        return out;
    }

    /** 读端点用: 实例行包 = instRows() 同一查询的行 View 映射 (B8a Q-6, 砍 defId/defVer/dept 三零消费死键) */
    public List<FlowInstRowView> instRowViews() {
        return FlowInstRowView.ofAll(instRows());
    }

    /** 角色码 → 显示名活源 (sys_role 全表, 含停用与自定义; R1: 死表 FlowTexts.ROLE_LABELS 退役;
     *  投影在 {@link FlowUserRefMapper#roleNames}, id 升序同码取首行) */
    private Map<String, String> roleNames() {
        return userRefMapper.roleNames().stream()
                .collect(Collectors.toMap(FlowUserRefMapper.RoleNameRef::rkey, FlowUserRefMapper.RoleNameRef::rname,
                        (a, b) -> a, LinkedHashMap::new));
    }

    /** 单键组装 (typeRows 内部消费) */
    private FlowTypeView typeRow(FlowFormEntity form, FlowDefEntity def) {
        return new FlowTypeView(form.getCode(),
                FlowConstants.DEF_CODE_PREFIX + defSuffix(form.getCode()), form.getName(),
                form.getDescription() == null ? EMPTY : form.getDescription(),
                form.getStatus() != null && form.getStatus() == 0, FlowTexts.icoOf(form.getCode()),
                form.getCat() == null ? FlowConstants.FORM_CAT_OTHER : form.getCat(),
                OaJsonb.readList(form.getFields()),
                def == null ? List.of() : OaJsonb.readList(def.getNodes()),
                def == null ? List.of() : OaJsonb.readList(def.getHooks()),
                def == null ? 1 : def.getVersion());
    }

    /** 单键组装; accts/roleNames 由 instRows 一次装载 (列表页 N 行共用一份索引) */
    private FlowInstView instRow(FlowInstanceEntity inst, List<FlowRecordEntity> records,
            Map<Long, String> accts, Map<String, String> roleNames) {
        List<FlowNodeView> snapshot = OaJsonb.readList(inst.getNodes(), FlowNodeView.class);
        Map<String, Object> data = OaJsonb.readMap(inst.getData());
        Object carried = data.remove(FlowConstants.FILES_SUFFIX);
        List<FlowFileView> files = carried instanceof List<?> l
                ? l.stream().map(FlowQueryService::fileItem).toList() : List.of();
        return new FlowInstView(inst.getCode(), inst.getFormCode(),
                FlowConstants.DEF_CODE_PREFIX + defSuffix(inst.getFormCode()), inst.getDefVersion(),
                inst.getFormName(), byOf(inst), inst.getInitiatorName(), EMPTY,
                inst.getCreatedAt() == null ? EMPTY : OaTime.DATE_TIME.format(inst.getCreatedAt()),
                data, files, OaJsonb.readList(inst.getNodes()), inst.getCurrentSeq() - 1,
                FlowTexts.STATES[inst.getStatus()], FlowSteps.steps(records, snapshot, accts, roleNames),
                FlowSteps.urges(records),
                inst.getRejectReason() == null ? EMPTY : inst.getRejectReason(),
                FlowSteps.ver(records));
    }

    /** _files 元素归一为 {name,size,type,path}: 旧档纯文件名升格为只有元数据的形状 (path 空) */
    private static FlowFileView fileItem(Object raw) {
        if (raw instanceof Map<?, ?> f) {
            return new FlowFileView(
                    f.get(FlowConstants.NAME) == null ? EMPTY : String.valueOf(f.get(FlowConstants.NAME)),
                    f.get(FlowConstants.SIZE) instanceof Number n ? n.longValue() : 0,
                    f.get(FlowConstants.TYPE) == null ? EMPTY : String.valueOf(f.get(FlowConstants.TYPE)),
                    f.get(FlowConstants.PATH) == null ? EMPTY : String.valueOf(f.get(FlowConstants.PATH)));
        }
        return new FlowFileView(raw == null ? EMPTY : String.valueOf(raw), 0, EMPTY, EMPTY);
    }

    /**
     * sys_user.id→登录名 全量索引 (审批账号)。账号不另存一列 —— flow_record.operator_id
     * 从 V14 起就在、写侧只取会话主体 (FlowWriteService.record 用 me.userId(), 请求体没有这一格),
     * 这里只把它反查回人能认的登录名, 于是零 migration、零新真相。量级小一次装载, 与
     * SettleRefMapper / ReimLogMapper 的 accountIndex 同款只读反查; 不判启用 (只过滤 deleted)。
     */
    private Map<Long, String> approverAccounts() {
        Map<Long, String> accts = new LinkedHashMap<>();
        for (FlowUserRefMapper.AcctRef row : userRefMapper.accountIndex()) {
            if (row.uid() != null && row.u() != null) {
                accts.putIfAbsent(row.uid(), row.u());
            }
        }
        return accts;
    }

    /** 每表单最新版定义 (form_id → max version 行) */
    private Map<Long, FlowDefEntity> latestDefs() {
        Map<Long, FlowDefEntity> out = new LinkedHashMap<>();
        for (FlowDefEntity def : defMapper.selectList(Wrappers.<FlowDefEntity>lambdaQuery()
                .orderByAsc(FlowDefEntity::getFormId).orderByAsc(FlowDefEntity::getVersion))) {
            out.put(def.getFormId(), def);
        }
        return out;
    }

    /** FM- 前缀后缀; 非 FM- 前缀脏档兜底返回原串 (契约 defId 推导的防御, 免 substring 越界 500) */
    private static String defSuffix(String code) {
        return code.length() > 3 ? code.substring(3) : code;
    }

    /** 发起人登录名; 悬空 (initiated_by 空 或 账号已删) 落 "" (契约 §1) */
    private String byOf(FlowInstanceEntity inst) {
        if (inst.getInitiatedBy() == null) {
            return EMPTY;
        }
        String username = userRefMapper.usernameOf(inst.getInitiatedBy());
        return username == null ? EMPTY : username;
    }
}
