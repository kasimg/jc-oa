package com.jc.oa.settle.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.settle.SettleConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.code.CodeNumbers;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleUrgeLogEntity;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleUrgeLogMapper;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;

/**
 * 结算域映射单源 (契约 §1/§2): 状态/付款方式值域互转、节点↔角色映射、单号生成、
 * 日期渲染、数值口径全在这里, 读服务与写服务共用避免形状漂移。
 *
 * <p>数值口径 (ADR 0005): 金额/数量/单价接口以十进制字符串表达 —— 金额固定两位小数
 * ({@link #moneyOut}), 单价/数量省略无效尾零 ({@link #decOut}); 文件大小等非金额计数仍走
 * {@link #outNum} 出 JSON number; price null = 待定价 → 读侧 price/amount 出 "" (契约 §1)。</p>
 */
public final class SettleMapping {

    /** 申请状态值域 → 中文 (V15 列注释 + 前端 SETTLE_FLOW/SETTLE_RETURNED 逐字) */
    public static final String[] STATE_TEXT = {SettleConstants.STATE_DRAFT, SettleConstants.STATE_BIZ, SettleConstants.STATE_SUP, SettleConstants.STATE_GM,
            SettleConstants.STATE_FIN, SettleConstants.STATE_SETTLED, SettleConstants.STATE_RETURNED};
    /** 结算单状态值域 → 中文 (V15 列注释 0~5 + 新链扩 6/7 + V319 扩 8 支付中; 前端 BILL_STATES 9 态逐字)。
     */
    public static final String[] BILL_STATE_TEXT = {SettleConstants.BILL_PENDING_UPLOAD,
            SettleConstants.BILL_PENDING_FIN, SettleConstants.BILL_UNPAID, SettleConstants.PAY_SUCCESS,
            SettleConstants.PAY_FAILED, SettleConstants.BILL_REJECTED, SettleConstants.STATE_FIN,
            SettleConstants.BILL_RETURNED, SettleConstants.BILL_PAYING};
    /** 链上态 (1~4) → [节点名, 审批角色] (前端 NODE_ROLE 逐字) */
    public static final Map<Integer, String[]> NODE_ROLE = Map.of(
            1, new String[] {SettleConstants.NODE_BIZ, SettleConstants.ROLE_BIZ},
            2, new String[] {SettleConstants.NODE_SUP, SettleConstants.ROLE_SUP},
            3, new String[] {SettleConstants.NODE_GM, SettleConstants.ROLE_GM},
            4, new String[] {SettleConstants.NODE_FIN, SettleConstants.FINANCE});
    /** 节点名 → 角色 (steps[].role 无列, 由 node 现算; PM 提交/付款 照前端硬编码) */
    public static final Map<String, String> ROLE_BY_NODE = Map.of(
            SettleConstants.PM_SUBMIT, SettleConstants.ROLE_PM,
            SettleConstants.NODE_BIZ, SettleConstants.ROLE_BIZ,
            SettleConstants.NODE_SUP, SettleConstants.ROLE_SUP,
            SettleConstants.NODE_GM, SettleConstants.ROLE_GM,
            SettleConstants.NODE_FIN, SettleConstants.FINANCE,
            SettleConstants.NODE_FIN_REJECT, SettleConstants.FINANCE,
            SettleConstants.NODE_BIZ_RETURN, SettleConstants.ROLE_BIZ,
            SettleConstants.NODE_PAY, SettleConstants.FINANCE);
    /** 付款方式值域 → 中文 (前端 WAYS 逐字; V15 pay_way: 1 月中 2 月末 3 各半) */
    public static final String[] WAY_TEXT = {SettleConstants.WAY_MID_ALL, SettleConstants.WAY_END_ALL, SettleConstants.WAY_HALF};

    private SettleMapping() {
    }

    /** 申请状态数值 → 中文 (值域外兜底草稿) */
    public static String stateText(Integer status) {
        int code = status == null ? 0 : status;
        return code >= 0 && code < STATE_TEXT.length ? STATE_TEXT[code] : STATE_TEXT[0];
    }

    /** 结算单状态数值 → 中文 (值域外兜底待供应商上传确认) */
    public static String billStateText(Integer status) {
        int code = status == null ? 0 : status;
        return code >= 0 && code < BILL_STATE_TEXT.length ? BILL_STATE_TEXT[code] : BILL_STATE_TEXT[0];
    }

    /** 付款方式中文 → 数值 (contains 各半→3 / startsWith 月末→2 / 其余→1; 空 → 默认各半 3) */
    public static int wayValue(String way) {
        String raw = way == null ? EMPTY : OaTexts.trim(way);
        if (raw.isEmpty()) {
            return 3;
        }
        if (raw.contains(SettleConstants.WAY_KEY_HALF)) {
            return 3;
        }
        return raw.startsWith(SettleConstants.WAY_KEY_END) ? 2 : 1;
    }

    /** 付款方式数值 → 中文 (值域外兜底各半) */
    public static String wayText(Integer payWay) {
        int code = payWay == null ? 3 : payWay;
        return code >= 1 && code <= 3 ? WAY_TEXT[code - 1] : WAY_TEXT[2];
    }

    /** 申请单号: SA-YYMM-NNN 按结算周期月递增 (前端 nextApplyId 同款; 序号口径见 CodeNumbers) */
    public static String nextApplyCode(SettleApplyMapper mapper, String period) {
        String prefix = SettleConstants.APPLY_CODE_PREFIX + monthCode(period) + SettleConstants.SEP_DASH;
        List<String> used = mapper.selectList(Wrappers.<SettleApplyEntity>lambdaQuery()
                .likeRight(SettleApplyEntity::getCode, prefix))
                .stream().map(SettleApplyEntity::getCode).toList();
        return CodeNumbers.next(prefix, 3, used);
    }

    /** 催办编号: UG-NNN 全量递增 (V31 注释样例 UG-001) */
    public static String nextUrgeCode(SettleUrgeLogMapper mapper) {
        List<String> used = mapper.selectList(Wrappers.<SettleUrgeLogEntity>lambdaQuery()
                .likeRight(SettleUrgeLogEntity::getCode, SettleConstants.URGE_CODE_PREFIX))
                .stream().map(SettleUrgeLogEntity::getCode).toList();
        return CodeNumbers.next(SettleConstants.URGE_CODE_PREFIX, 3, used);
    }

    /** 申请批次号: BT-NNN 由数据库序列原子发号 (V400; 同批共用一号, 不同批绝不撞号) */
    public static String nextBatchCode(SettleApplyMapper mapper) {
        Long seq = mapper.nextBatchSeq();
        return SettleConstants.BATCH_CODE_PREFIX + OaTexts.pad(seq == null ? 1 : seq, 3);
    }

    /** 供应商编号字面 → id (S-0004/S0004/S004 → 4; 坏值 → null, 写侧 STL-0005) */
    public static Long supIdValue(String sup) {
        String raw = sup == null ? EMPTY : OaTexts.trim(sup).replaceFirst(SettleConstants.RE_SUP_HEAD, EMPTY);
        if (raw.isEmpty() || !raw.chars().allMatch(Character::isDigit)) {
            return null;
        }
        return OaTexts.longOr(raw, null);
    }

    /** 组合行 id 归一 (V297 结算行 ↔ 组合行一对一): 纯数字才认, 其余 null */
    public static Long comboIdValue(String comboId) {
        String raw = comboId == null ? EMPTY : OaTexts.trim(comboId);
        if (raw.isEmpty() || !raw.chars().allMatch(Character::isDigit)) {
            return null;
        }
        return OaTexts.longOr(raw, null);
    }

    /** YYYY-MM → YYMM (周期月/付款月压缩; 坏格式原样返回防越界) */
    public static String monthCode(String month) {
        return CodeNumbers.monthCode(month);
    }

    /** 付款月 ≥ 结算周期月 (yyyy-MM 字典序即月序; 坏格式不拦) */
    public static boolean payMonthOk(String period, String payMonth) {
        return payMonth == null || period == null || payMonth.compareTo(period) >= 0;
    }

    /** 结算周期/付款月份格式 YYYY-MM (与客户结算月份同一判据 RE_CUSTOMER_MONTH) */
    public static boolean monthOk(String value) {
        String raw = value == null ? EMPTY : OaTexts.trim(value);
        return raw.matches(SettleConstants.RE_CUSTOMER_MONTH);
    }

    // ---------- 认人 ----------

    /**
     * 发起人判定 (「我发起的」行集 / 移动端 mine 桶 / 撤回本人闸共用): 账号 id 优先 ——
     * created_by 非空只认它 (姓名快照陈旧或同名不同账号都不串); created_by 为空的历史行
     * 才回落发起人姓名快照 (initiator_name)。
     */
    public static boolean isInitiator(SettleApplyEntity row, Long actorId, String nickname) {
        if (row.getCreatedBy() != null) {
            return row.getCreatedBy().equals(actorId);
        }
        return OaTexts.hasText(nickname) && nickname.equals(row.getInitiatorName());
    }

    /**
     * 发起人判定带账号存在集 (数据域页签权限 2026-12-17, mySettleApplies mine 签): created_by 为
     * 空<b>或悬空</b> (accountIds 查不到该账号) 回落 initiator_name 姓名兜底; 账号在册则只认 id
     * (姓名快照陈旧/同名不同账号都不串)。原两参版保持不动 (移动端 mine 桶/撤回闸既有判据零变化)。
     */
    public static boolean isInitiator(SettleApplyEntity row, Long actorId, String nickname, Set<Long> accountIds) {
        if (row.getCreatedBy() != null && accountIds.contains(row.getCreatedBy())) {
            return row.getCreatedBy().equals(actorId);
        }
        return OaTexts.hasText(nickname) && nickname.equals(row.getInitiatorName());
    }

    /**
     * 草稿读可见性单源 (ADR-0022): 非草稿按既有范围放行; 草稿供应商会话永不可见,
     * 内部会话 (含管理员, 无豁免) 仅保存人本人可见 (沿用 isInitiator 四参判据).
     */
    public static boolean isDraftVisible(SettleApplyEntity row, boolean supplierSession,
            Long actorId, String nickname, Set<Long> accountIds) {
        if (!Integer.valueOf(SettleConstants.APPLY_STATUS_DRAFT).equals(row.getStatus())) {
            return true;
        }
        if (supplierSession) {
            return false;
        }
        return isInitiator(row, actorId, nickname, accountIds);
    }

    // ---------- 通用渲染 ----------


    /** 时间 → yyyy-MM-dd HH:mm (mock 全域留痕精度; steps/logs/at/permit at) */
    public static String minute(LocalDateTime value) {
        return value == null ? EMPTY : OaTime.MINUTE.format(value);
    }

    /** 日期 → yyyy-MM-dd (bill genAt/costAt; null → "") */
    public static String date(LocalDate value) {
        return value == null ? EMPTY : value.toString();
    }

    /** ISO yyyy-MM-dd → LocalDate (空/坏值 → null, 写侧宽容) */
    public static LocalDate dateValue(String value) {
        return OaTime.parseDate(value);
    }

    /** 金额 → 两位小数千分位 (前端 money: toLocaleString en-US 2 位; 项目留痕 detail 用) */
    public static String money(BigDecimal value) {
        return String.format(SettleConstants.FMT_MONEY2, value == null ? BigDecimal.ZERO : value);
    }

    /** 数值 → 千分位 (前端 toLocaleString('en-US') 默认精度; 拆批 detail/演示文件名用) */
    public static String group(BigDecimal value) {
        return new DecimalFormat(SettleConstants.FMT_GROUP).format(value == null ? BigDecimal.ZERO : value);
    }

    /** 请求侧数值归一: Number/数字字符串 → BigDecimal; "" / null → null (price="" 待定价) */
    public static BigDecimal num(Object value) {
        return OaTexts.num(value);
    }

    /** 输出侧: 金额 → 两位小数十进制字符串 (null → "0.00") */
    public static String moneyOut(BigDecimal value) {
        return OaMoneyUtils.moneyText(value);
    }

    /** 输出侧: 单价/数量 → 省略无效尾零的十进制字符串 (null → "") */
    public static String decOut(BigDecimal value) {
        return OaMoneyUtils.decText(value);
    }

    /** 输出侧标度: BigDecimal → JSON number (仅文件大小等非金额计数; 金额一律走字符串出口) */
    public static Object outNum(BigDecimal value) {
        return OaTexts.outNum(value);
    }

    /** 数量/金额齐套检查 (create lines 行: type/unit 必填) */
    public static boolean lineOk(String type, String unit) {
        return type != null && !type.isBlank() && unit != null && !unit.isBlank();
    }

    /** 不可变空列表兜底 (防御 null 入参) */
    public static <T> List<T> safe(List<T> value) {
        return value == null ? List.of() : value;
    }
}
