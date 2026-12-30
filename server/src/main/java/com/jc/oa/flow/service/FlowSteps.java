package com.jc.oa.flow.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.flow.FlowConstants;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.flow.dto.FlowNodeView;
import com.jc.oa.flow.dto.FlowStepView;
import com.jc.oa.flow.dto.FlowUrgeView;
import com.jc.oa.flow.entity.FlowRecordEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.jc.oa.common.base.OaTime;

/**
 * flow_record → 前端 steps[] 读侧组装 (契约 §1): action 0提交→「发起」ok=true;
 * 1 通过 ok=true; 2 驳回 ok=false; 3 撤回→「撤回」ok=false。
 * skip 现算: 固定文案+operator=系统 → skip=true、who=系统、role=—;
 * role 现算: 快照 nodes 按 node_name 反查 (发起=员工, 查不到=—); ver 现算: 1+重提次数。
 * acct : operator_id 反查 sys_user.username，即「点这一格的那个会话」的登录名 (甲方 0924-2#4
 * 「所有节点展示实际审批人（审批账号）而不仅仅是角色」)。账号不另存一列 —— operator_id 从 V14 起就在、
 * 写侧由 FlowWriteService 从会话填，这里只是把它读成人认得的登录名，于是零 migration、零新真相。
 * urges (「已催 N 次」): 同一份 flow_record 里 action=4 那一格现算，不另存计数列也不新建表 ——
 * 催办既不是审批动作 (所以下面 steps 里把它过滤掉, 否则时间线多一格「通过」)，也不该只活在消息里。
 */
public final class FlowSteps {

    /** 读侧时间形状 (与 JacksonConfig HTTP 口径一致) */

    /** 催办留痕的 action 码 : V14 那列 SMALLINT 无 CHECK, 0-3 是审批动作, 4 只催不动状态 */
    public static final int ACTION_URGE = 4;

    private FlowSteps() {
    }

    /** records 必须按 id ASC (留痕时间线); snapshot = 实例 nodes 快照;
     */
    public static List<FlowStepView> steps(List<FlowRecordEntity> records,
            List<FlowNodeView> snapshot, Map<Long, String> accts, Map<String, String> roleNames) {
        List<FlowStepView> out = new ArrayList<>();
        for (FlowRecordEntity r : records) {
            // 催办不是审批动作: 混进时间线就成了「财务 · 通过」那一格 (前端抽屉按 steps 画节点进度)
            if (isUrge(r)) {
                continue;
            }
            boolean skip = FlowTexts.SKIP_COMMENT.equals(r.getComment())
                    && OaConstants.SYSTEM_NAME.equals(r.getOperatorName());
            boolean ok = r.getAction() != 2 && r.getAction() != 3;
            String role = skip ? OaConstants.DASH : FlowConstants.NODE_LAUNCH.equals(r.getNodeName()) ? FlowConstants.ROLE_EMPLOYEE
                    : FlowTexts.roleOf(snapshot, r.getNodeName(), roleNames);
            // skip 那一格是引擎自己走的, 「系统」不是审批人, 不给它编账号 (与前端 mock 轨同一形状)
            out.add(new FlowStepView(r.getNodeName(), ok, r.getOperatorName(),
                    skip || r.getOperatorId() == null ? EMPTY : accts.getOrDefault(r.getOperatorId(), EMPTY),
                    role, r.getCreatedAt() == null ? EMPTY : OaTime.DATE_TIME.format(r.getCreatedAt()),
                    r.getComment() == null ? EMPTY : r.getComment(), skip ? Boolean.TRUE : null));
        }
        return out;
    }

    /** 前端 ver 现算: 1 + steps 中「发起/修改后重新提交」条数 (驳回重提 +1, 不落列) */
    public static int ver(List<FlowRecordEntity> records) {
        long raises = records.stream().filter(r -> r.getAction() == 0
                && FlowConstants.NODE_LAUNCH.equals(r.getNodeName())
                && FlowTexts.RESUBMIT_NOTE.equals(r.getComment())).count();
        return 1 + (int) raises;
    }

    /**
     * 前端 urges[] 现算 (「已催 N 次」): action=4 的催办留痕, 只两键 at/by —— 原站那份 urges 也存在
     * 实例上 ({at, by} 数组), 次数就是数组长度, 不再另存计数列。
     */
    public static List<FlowUrgeView> urges(List<FlowRecordEntity> records) {
        List<FlowUrgeView> out = new ArrayList<>();
        for (FlowRecordEntity r : records) {
            if (!isUrge(r)) {
                continue;
            }
            out.add(new FlowUrgeView(r.getCreatedAt() == null ? EMPTY : OaTime.DATE_TIME.format(r.getCreatedAt()),
                    r.getOperatorName() == null ? EMPTY : r.getOperatorName()));
        }
        return out;
    }

    /** 这一格是不是催办留痕 (action 可空: 老库脏行按非催办处理) */
    private static boolean isUrge(FlowRecordEntity r) {
        return r.getAction() != null && r.getAction() == ACTION_URGE;
    }
}
