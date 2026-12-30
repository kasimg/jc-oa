package com.jc.oa.hros.personnel.enums;

import java.util.Arrays;
import java.util.List;

/**
 * 员工在职状态机 (hros_employee.work_status)。
 * 转移口径 (写侧探测台账 recon/probe/personnel-probe.jsonl 证实):
 * -1 未填写 --确认入职--> 1 试用 (probation>0) 或 2 正式 (probation=0, 「试用期入职才产生试用」);
 * 1 试用 --转正--> 2 正式; 1/2 --发起离职--> 3 待离职 --离职确认 (日期已到)--> 4 已离职。
 * -1 待入职 --放弃入职--> -2 放弃入职 (入职入口层; -2 只出现在待入职池, 不进花名册流转)。
 */
public enum WorkStatusEnum {

    GIVE_UP(-2, "放弃入职"),
    NOT_FILLED(-1, "未填写"),
    PROBATION(1, "试用"),
    FORMAL(2, "正式"),
    PRE_LEAVE(3, "待离职"),
    LEFT(4, "已离职");

    private final int code;
    private final String text;

    WorkStatusEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 枚举 (可空语义: null / 未登记码 → null) */
    public static WorkStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (WorkStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        WorkStatusEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }

    // ==== 分档口径单源 (2026-11-08 员工状态口径单源刀; 双源钉 = EmployeeWorkStatusPolicyParityTest) ====
    // 消费域纪律 (红线 19b「自持 + 双源校验」): SQL 谓词写死字面量 (${} 拼接被拦, 引不了常量)、
    // Java 侧同值自持常量 (域边界冻结回头边不许 import), 两边一致性全靠双源校验测试逐值钉 ——
    // 改分档先改这里, 测试红会点名全部待同步消费点 (SQL 字面量见钉测 REGISTER 登记表)。

    /** 已离职码: 考勤/薪酬「部门圈定展开剔除」(AttendanceConstants / PayrollConstants
     *  .EMPLOYEE_STATUS_LEFT 同值自持)。 */
    public static final int LEFT_CODE = LEFT.code;

    /** 在册口径 {1 试用, 2 正式, 3 待离职}: 花名册 PersonnelFieldConstants.ROSTER_ALL_SQL、
     *  组织删部门/组织树/岗位在职反查、日报按部门圈人、
     *  stats 工作台与部门分布在职区间 (DashboardConstants.WORK_STATUS_ONJOB_*)、考勤/打卡/基地
     *  挂组与闸 (三域 EMPLOYEE_ON_DUTY_* 自持) 同此。 */
    public static final List<Integer> ON_ROSTER_CODES = List.of(PROBATION.code, FORMAL.code, PRE_LEAVE.code);

    /** 在岗口径 {1 试用, 2 正式} (未提离职单): 合同域在职记录与到期提醒用此 —— 待离职(3)者
     *  不再进合同到期提醒 (ContractEmployeeRefMapper 字面量)。与考勤域 EMPLOYEE_ON_DUTY_*
     *  (值域 = 在册 1~3) 用词区分: 考勤「在职」语义含待离职, 本口径不含。 */
    public static final List<Integer> ON_POST_CODES = List.of(PROBATION.code, FORMAL.code);

    /**
     * 统计用状态清单 (五档, 声明序): 全量剔除放弃入职 -2 —— -2 只在待入职池, 不进花名册流转,
     * 人员统计原设计即五档 (含未填写 -1 与已离职 4)。单一来源: personnel/employee-stats 直取,
     * stats 看板在职状态分布经 PersonnelVocabularyQuery 窗口取, 两处同一份清单。
     */
    public static List<WorkStatusEnum> statsValues() {
        return Arrays.stream(values()).filter(v -> v != GIVE_UP).toList();
    }
}
