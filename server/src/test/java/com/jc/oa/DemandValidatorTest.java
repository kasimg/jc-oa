package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jc.oa.common.web.BizException;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.dto.DemandAttachRequest;
import com.jc.oa.demand.dto.DemandCreateRequest;
import com.jc.oa.demand.dto.DemandVerifyRequest;
import com.jc.oa.demand.entity.DemandMainEntity;
import com.jc.oa.demand.enums.DemandStatusEnum;
import com.jc.oa.demand.mapper.DemandDictRefMapper;
import com.jc.oa.demand.mapper.DemandMainMapper;
import com.jc.oa.demand.mapper.DemandUserRefMapper;
import com.jc.oa.demand.service.DemandValidator;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * DemandValidator 纯规则表驱动: 入参值域 (标题/描述/说明/理由/留言/附件/分类/受理人/评分/工作量)
 * 与状态/当事人闸逐码断言 (不连库, 字典与人员投影用 Mockito 桩)。
 */
class DemandValidatorTest {

    private final DemandDictRefMapper dictRef = mock(DemandDictRefMapper.class);
    private final DemandUserRefMapper userRef = mock(DemandUserRefMapper.class);
    private final DemandMainMapper mainMapper = mock(DemandMainMapper.class);
    private DemandValidator validator;

    @BeforeEach
    void setUp() {
        when(dictRef.values(DemandConstants.DICT_CAT))
                .thenReturn(List.of("默认", "故障修复", "功能新增", "数据导出", "咨询", "其他"));
        when(userRef.person(7L))
                .thenReturn(new DemandUserRefMapper.PersonRow(7L, "受理人", true));
        validator = new DemandValidator(dictRef, userRef);
    }

    @Test
    @DisplayName("表单值域: 标题/描述必填限长, 分类字典命中, 优先级默认, 期望日期可空, 附件 ≤5 且 path 必填")
    void formRules() {
        DemandValidator.Form form = validator.form(new DemandCreateRequest(
                " 标题 ", "描述", "默认", null, "2026-12-31", "7",
                List.of(new DemandAttachRequest("1", "a.pdf", 10L, "pdf", " /p/a.pdf "))));
        assertThat(form.title()).isEqualTo("标题");
        assertThat(form.description()).isEqualTo("描述");
        assertThat(form.category()).isEqualTo("默认");
        assertThat(form.priority()).isEqualTo(DemandConstants.DEFAULT_PRIORITY);
        assertThat(form.dueDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(form.attachments()).hasSize(1);

        assertCode(() -> validator.form(req(null, "d", "默认", 2, null, "7", List.of())),
                "COMMON-0001");
        assertCode(() -> validator.form(req("x".repeat(101), "d", "默认", 2, null, "7", List.of())),
                "COMMON-0001");
        assertCode(() -> validator.form(req("t", "x".repeat(2001), "默认", 2, null, "7", List.of())),
                "COMMON-0001");
        assertCode(() -> validator.form(req("t", "d", null, 2, null, "7", List.of())), "DEMAND-1008");
        assertCode(() -> validator.form(req("t", "d", "未知分类", 2, null, "7", List.of())),
                "DEMAND-1008");
        assertCode(() -> validator.form(req("t", "d", "默认", 4, null, "7", List.of())),
                "COMMON-0001");
        assertCode(() -> validator.form(req("t", "d", "默认", 2, "2026-13-01", "7", List.of())),
                "COMMON-0001");
        assertCode(() -> validator.form(req("t", "d", "默认", 2, null, "7", many(6))),
                "COMMON-0001");
        assertCode(() -> validator.form(req("t", "d", "默认", 2, null, "7",
                List.of(new DemandAttachRequest("1", "a", 1L, "pdf", " ")))), "COMMON-0001");
        assertThat(validator.form(req("t", "d", "默认", 2, null, "7", many(5))).attachments())
                .hasSize(5);
        assertThat(validator.form(req("t", "d", "默认", 2, " ", "7", null)).dueDate()).isNull();
    }

    @Test
    @DisplayName("处理说明 1004 / 理由 1007 / 留言 1013 / 工作量 1005 必填码与限长")
    void requiredTextCodes() {
        assertCode(() -> validator.handleNote(" "), "DEMAND-1004");
        assertCode(() -> validator.handleNote("x".repeat(1001)), "COMMON-0001");
        assertThat(validator.handleNote(" 说明 ")).isEqualTo("说明");
        assertCode(() -> validator.reason(null), "DEMAND-1007");
        assertCode(() -> validator.reason("x".repeat(1001)), "COMMON-0001");
        assertThat(validator.reason("原因")).isEqualTo("原因");
        assertCode(() -> validator.comment("  "), "DEMAND-1013");
        assertCode(() -> validator.comment("x".repeat(1001)), "DEMAND-1013");
        assertThat(validator.comment(" 留言 ")).isEqualTo("留言");
        assertCode(() -> validator.workload(null), "DEMAND-1005");
        assertCode(() -> validator.workload(4), "DEMAND-1005");
        assertThat(validator.workload(3)).isEqualTo(3);
    }

    @Test
    @DisplayName("受理人/代录提交人: 无账号/停用 1009 (提交人 COMMON), 显示名快照")
    void personRules() {
        assertThat(validator.handler("7").displayName()).isEqualTo("受理人");
        assertCode(() -> validator.handler("999"), "DEMAND-1009");
        assertCode(() -> validator.handler("abc"), "DEMAND-1009");
        assertCode(() -> validator.submitter("999"), "COMMON-0001");
        when(userRef.person(8L)).thenReturn(new DemandUserRefMapper.PersonRow(8L, "停用", false));
        assertCode(() -> validator.handler("8"), "DEMAND-1009");
    }

    @Test
    @DisplayName("四维评分: 缺任一维 1006, 越界 COMMON-0001, 综合分四舍五入保留 1 位")
    void ratingRules() {
        assertCode(() -> validator.ratings(new DemandVerifyRequest(
                "1", null, 5, 4, 4, null)), "DEMAND-1006");
        assertCode(() -> validator.ratings(new DemandVerifyRequest(
                "1", 6, 5, 4, 4, null)), "COMMON-0001");
        DemandValidator.Rating rating = validator.ratings(new DemandVerifyRequest(
                "1", 4, 5, 4, 5, " 满意 "));
        assertThat(rating.avg()).isEqualByComparingTo("4.5");
        assertThat(rating.acceptNote()).isEqualTo("满意");
        assertThat(validator.ratings(new DemandVerifyRequest("1", 5, 5, 5, 5, null)).avg())
                .isEqualByComparingTo("5.0");
        assertThat(validator.ratings(new DemandVerifyRequest("1", 4, 5, 4, 4, null)).avg())
                .isEqualByComparingTo("4.3");
    }

    @Test
    @DisplayName("状态闸: 终态先拒 1010, 错位迁移 1002, 条件更新 0 行按最新状态出码")
    void statusGates() {
        validator.requireStatus(entity(0), DemandStatusEnum.PENDING);
        assertCode(() -> validator.requireStatus(entity(3), DemandStatusEnum.PENDING), "DEMAND-1010");
        assertCode(() -> validator.requireStatus(entity(5), DemandStatusEnum.PENDING), "DEMAND-1010");
        assertCode(() -> validator.requireStatus(entity(1), DemandStatusEnum.PENDING), "DEMAND-1002");
        assertCode(() -> validator.requireStatus(null, DemandStatusEnum.PENDING), "COMMON-0002");

        validator.requireUpdated(1, mainMapper, 1L, DemandStatusEnum.PENDING);
        when(mainMapper.selectById(1L)).thenReturn(entity(4));
        assertCode(() -> validator.requireUpdated(0, mainMapper, 1L, DemandStatusEnum.PENDING),
                "DEMAND-1010");
        when(mainMapper.selectById(2L)).thenReturn(entity(1));
        assertCode(() -> validator.requireUpdated(0, mainMapper, 2L, DemandStatusEnum.PENDING),
                "DEMAND-1002");
    }

    @Test
    @DisplayName("当事人闸: 受理类 1001, 提交人侧 1002, 管理点旁路标记 override")
    void partyGates() {
        DemandMainEntity pending = entity(0);
        assertThat(validator.gateHandler(pending, DemandStatusEnum.PENDING, 20L, false)).isFalse();
        assertThat(validator.gateHandler(pending, DemandStatusEnum.PENDING, 20L, true)).isFalse();
        assertThat(validator.gateHandler(pending, DemandStatusEnum.PENDING, 30L, true)).isTrue();
        assertCode(() -> validator.gateHandler(pending, DemandStatusEnum.PENDING, 30L, false),
                "DEMAND-1001");

        validator.gateSubmitter(pending, DemandStatusEnum.PENDING, 10L);
        assertCode(() -> validator.gateSubmitter(pending, DemandStatusEnum.PENDING, 20L),
                "DEMAND-1002");
        assertThat(validator.gateSubmitterOrManager(pending, DemandStatusEnum.PENDING, 30L, true))
                .isTrue();
        assertThat(validator.gateSubmitterOrManager(pending, DemandStatusEnum.PENDING, 10L, true))
                .isFalse();
        assertThat(validator.gateSubmitterOrManager(pending, DemandStatusEnum.PENDING, 10L, false))
                .isFalse();
        assertCode(() -> validator.gateSubmitterOrManager(pending, DemandStatusEnum.PENDING, 20L,
                false), "DEMAND-1002");

        validator.gateParticipant(pending, 10L);
        validator.gateParticipant(pending, 20L);
        assertCode(() -> validator.gateParticipant(pending, 30L), "DEMAND-1002");
        assertCode(() -> validator.gateParticipant(entity(3), 10L), "DEMAND-1010");
    }

    @Test
    @DisplayName("编辑闸: 非提交人 1002 → 受理后 1003 → 终态 1010")
    void editGate() {
        DemandMainEntity pending = entity(0);
        validator.requireEditable(pending, 10L);
        assertCode(() -> validator.requireEditable(pending, 20L), "DEMAND-1002");
        assertCode(() -> validator.requireEditable(entity(1), 10L), "DEMAND-1003");
        assertCode(() -> validator.requireEditable(entity(2), 10L), "DEMAND-1003");
        assertCode(() -> validator.requireEditable(entity(3), 10L), "DEMAND-1010");

        validator.requireEdited(1, mainMapper, 1L, 10L);
        when(mainMapper.selectById(3L)).thenReturn(entity(1));
        assertCode(() -> validator.requireEdited(0, mainMapper, 3L, 10L), "DEMAND-1003");
        when(mainMapper.selectById(4L)).thenReturn(entity(4));
        assertCode(() -> validator.requireEdited(0, mainMapper, 4L, 10L), "DEMAND-1010");
    }

    private static DemandCreateRequest req(String title, String description, String category,
            Integer priority, String dueDate, String handlerId, List<DemandAttachRequest> attachments) {
        return new DemandCreateRequest(title, description, category, priority, dueDate, handlerId,
                attachments);
    }

    private static List<DemandAttachRequest> many(int count) {
        return IntStream.range(0, count)
                .mapToObj(i -> new DemandAttachRequest(String.valueOf(i), "f" + i, 1L, "pdf",
                        "/p/" + i))
                .toList();
    }

    private static DemandMainEntity entity(int status) {
        DemandMainEntity entity = new DemandMainEntity();
        entity.setId(1L);
        entity.setStatus(status);
        entity.setSubmitterUserId(10L);
        entity.setHandlerUserId(20L);
        return entity;
    }

    private static void assertCode(Runnable action, String expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(BizException.class,
                        e -> assertThat(e.getErrorCode().code()).isEqualTo(expected));
    }
}