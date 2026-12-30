package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.base.BaseConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.stats.DashboardConstants;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * 员工状态口径双源钉 (2026-11-08 员工状态口径单源刀): hros_employee.work_status 的分档口径
 * 单源 = personnel 域 {@link WorkStatusEnum} (LEFT_CODE / ON_ROSTER_CODES / ON_POST_CODES)。
 * 消费域照红线 19b「自持 + 双源校验」先例 (ContractNotSignedVocabularyTest 同形态) 各写各的
 * —— SQL 谓词写死字面量 (${} 拼接被拦引不了常量)、域边界冻结回头边不许 import —— 本测试
 * 钉两边逐值一致:
 * <ul>
 *   <li>常量对照: 考勤/打卡/薪酬/stats/基地五域自持常量 vs 口径集;</li>
 *   <li>词面扫描: src/main/java 全量扫 work_status 谓词行 —— 未登记文件命中 = 新增消费点未
 *       评审、登记文件谓词集与期望不符 = 口径漂移或条目陈旧该删, 即红。</li>
 * </ul>
 * 改分档先改 WorkStatusEnum 口径集, 本测试红点名的文件同步后再合 (测试对照 import 人事域
 * 枚举与常量不受域闸限制)。
 */
class EmployeeWorkStatusPolicyParityTest {

    private static final Path MAIN_DIR = Path.of("src/main/java");

    /** work_status 谓词提取 (in(...) / 比较符+数字或 mybatis 占位符 / between 两端)。 */
    private static final Pattern PREDICATE = Pattern.compile(
            "work_status\\s*(in\\s*\\([^)]*\\)|(?:=|<>|!=|<|>)\\s*(?:-?\\d+|#\\{[^}]*\\})"
                    + "|between\\s*(?:-?\\d+|#\\{[^}]*\\})\\s*and\\s*(?:-?\\d+|#\\{[^}]*\\}))");

    /** 注释与注解行不扫 (javadoc 口径说明、@Operation 文案里的 work_status=-1 不是查询谓词;
     *  行首锚定防字符串里 // 误跳, @Select 本体 SQL 在后续 text block 行照扫)。 */
    private static final Pattern COMMENT_LINE = Pattern.compile("^\\s*(//|\\*|/\\*|@)");

    /** 登记表 (文件 → 允许出现的谓词集, 空白折叠单空格): 新消费点评审后进表, 消费口径语义
     *  见 WorkStatusEnum 口径集 javadoc 的消费域点名。 */
    private static final Map<String, Set<String>> REGISTER = new TreeMap<>(Map.ofEntries(
            Map.entry("com/jc/oa/hros/personnel/PersonnelFieldConstants.java", Set.of(
                    "work_status in (1, 2, 3)",   // ROSTER_ALL_SQL 在册口径 SQL 单源本体
                    "work_status = 1")),          // ROSTER_SOON_FORMAL_SQL 试用期将满档
            Map.entry("com/jc/oa/hros/personnel/mapper/PersonnelEmployeeMapper.java", Set.of(
                    "work_status in (1, 2, 3)",   // 花名册速览卡在职四格 + 岗位在职人数 (positionId 维)
                    "work_status = 1", "work_status = 2", "work_status = 3")), // 速览卡单档计数
            Map.entry("com/jc/oa/hros/org/mapper/OrgEmployeeRefMapper.java", Set.of(
                    "work_status in (1, 2, 3)")), // 删部门/组织树/岗位在职反查
            Map.entry("com/jc/oa/hros/contract/mapper/ContractEmployeeRefMapper.java", Set.of(
                    "work_status in (1, 2)",      // 在岗口径 (未提离职单): 在职记录与合同到期提醒
                    "work_status = 3")),          // 待离职档: 离职中合同提醒
            Map.entry("com/jc/oa/report/mapper/ReportEmployeeRefMapper.java", Set.of(
                    "work_status in (1, 2, 3)")), // 日报按部门圈人在册过滤
            Map.entry("com/jc/oa/report/mapper/ReportUserRefMapper.java", Set.of(
                    "work_status in (1, 2, 3)")), // 汇报对象统一 (2026-12-19) 人员候选可用性口径 = 在册
            Map.entry("com/jc/oa/hros/approval/mapper/ApprovalOrgRefMapper.java", Set.of(
                    "work_status between 1 and 3")), // 审批人候选桥投影 ATT-1079 在职口径 (账号启用且无桥或有桥在职)
            Map.entry("com/jc/oa/stats/mapper/DashboardEmployeeRefMapper.java", Set.of(
                    "work_status between #{workStatusMin} and #{workStatusMax}")))); // 实参 = ONJOB 常量

    /** 五域自持常量与口径集逐值一致 (值漂移即红)。 */
    @Test
    void self_held_constants_match_policy() {
        // 在册 {1,2,3}: 考勤/打卡/基地「在职值域」min-max 自持 + stats 工作台区间
        assertThat(WorkStatusEnum.ON_ROSTER_CODES).containsExactly(1, 2, 3);
        assertThat(AttendanceConstants.EMPLOYEE_ON_DUTY_MIN).isEqualTo(1);
        assertThat(AttendanceConstants.EMPLOYEE_ON_DUTY_MAX).isEqualTo(3);
        assertThat(CheckinConstants.EMPLOYEE_ON_DUTY_MIN).isEqualTo(1);
        assertThat(CheckinConstants.EMPLOYEE_ON_DUTY_MAX).isEqualTo(3);
        assertThat(BaseConstants.EMPLOYEE_ON_DUTY_MIN).isEqualTo(1);
        assertThat(BaseConstants.EMPLOYEE_ON_DUTY_MAX).isEqualTo(3);
        assertThat(DashboardConstants.WORK_STATUS_ONJOB_MIN).isEqualTo(1);
        assertThat(DashboardConstants.WORK_STATUS_ONJOB_MAX).isEqualTo(3);
        // 已离职码: 考勤/薪酬「圈定展开剔除」自持
        assertThat(WorkStatusEnum.LEFT_CODE).isEqualTo(4);
        assertThat(AttendanceConstants.EMPLOYEE_STATUS_LEFT).isEqualTo(WorkStatusEnum.LEFT_CODE);
        assertThat(PayrollConstants.EMPLOYEE_STATUS_LEFT).isEqualTo(WorkStatusEnum.LEFT_CODE);
        // 待离职码 (V284 离职折算「未确认」判据): 薪酬自持
        assertThat(PayrollConstants.EMPLOYEE_STATUS_PRE_LEAVE).isEqualTo(WorkStatusEnum.PRE_LEAVE.code());
        // 在岗 {1,2}: 合同域 (SQL 字面量由词面扫描钉)
        assertThat(WorkStatusEnum.ON_POST_CODES).containsExactly(1, 2);
        // 在册 SQL 单源本体写死互证 (口径集与本体串谁改都会红, 提醒同步)
        assertThat(PersonnelFieldConstants.ROSTER_ALL_SQL).isEqualTo("work_status in (1, 2, 3)");
    }

    /** 词面扫描三红: 未登记文件命中 = 新增未评审 / 实际谓词集 ⊘ 期望集 = 漂移或条目陈旧。 */
    @Test
    void literals_match_register_no_new_no_drift_no_stale() throws IOException {
        Map<String, Set<String>> found = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(MAIN_DIR)) {
            List<Path> javaFiles = walk.filter(p -> p.toString().endsWith(".java")).toList();
            for (Path p : javaFiles) {
                for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                    if (COMMENT_LINE.matcher(line).lookingAt()) {
                        continue;
                    }
                    Matcher m = PREDICATE.matcher(line);
                    while (m.find()) {
                        found.computeIfAbsent(MAIN_DIR.relativize(p).toString(), k -> new TreeSet<>())
                                .add(m.group().replaceAll("\\s+", " ").trim());
                    }
                }
            }
        }
        List<String> unknown = found.keySet().stream()
                .filter(f -> !REGISTER.containsKey(f)).toList();
        assertThat(unknown)
                .as("work_status 谓词出现在未登记文件 —— 新消费点先对 WorkStatusEnum 口径, 评审后进 REGISTER")
                .isEmpty();
        for (Map.Entry<String, Set<String>> entry : REGISTER.entrySet()) {
            assertThat(found.getOrDefault(entry.getKey(), Set.of()))
                    .as("文件 %s 的 work_status 谓词集与登记不符 (口径漂移, 或消费点已消失该删条目)",
                            entry.getKey())
                    .containsExactlyInAnyOrderElementsOf(entry.getValue());
        }
    }
}
