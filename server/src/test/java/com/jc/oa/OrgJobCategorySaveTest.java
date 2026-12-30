package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.org.dto.JobCategoryIdsView;
import com.jc.oa.hros.org.dto.JobCategorySaveRequest;
import com.jc.oa.hros.org.entity.OrgJobCategoryEntity;
import com.jc.oa.hros.org.mapper.OrgJobCategoryMapper;
import com.jc.oa.hros.org.service.OrgJobCategoryWriteService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 岗位类别保存契约 (2026-11-15 全链修): 原 /save 只 INSERT 且 DTO 只收 title/sup ——
 * 前端发 id/code/description/sort 全被丢, 编辑退化成新增, ORG-1014/1015 是零抛出点的死码。
 * 本类钉四条: ① 新增带 code/description/sort 真落库; ② 编辑走 update 不插重复行;
 * ③ 编码重复 ORG-1014; ④ 换父成环 ORG-1015。
 * 夹具 QA-CAT- 前缀自建自清 (临时库每 JVM 新建, 但同类多方法共享, 故逐方法清)。
 */
class OrgJobCategorySaveTest extends OaIntegrationTest {

    @Autowired
    private OrgJobCategoryWriteService writeService;
    @Autowired
    private OrgJobCategoryMapper categoryMapper;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void purgeFixtures() {
        jdbc.update("delete from hros_job_category where code like 'QA-CAT-%'");
    }

    @Test
    void createPersistsAllFields() {
        JobCategoryIdsView view = writeService.save(new JobCategorySaveRequest(List.of(
                new JobCategorySaveRequest.Group("合同测试类别A", null, null, "QA-CAT-A", "备注甲", 7))));
        OrgJobCategoryEntity row = categoryMapper.selectById(view.ids().get(0));
        assertThat(row.getName()).isEqualTo("合同测试类别A");
        assertThat(row.getCode()).isEqualTo("QA-CAT-A");
        assertThat(row.getDescription()).isEqualTo("备注甲");
        assertThat(row.getSort()).isEqualTo(7);
        assertThat(row.getParentId()).isNull();
    }

    /** 编辑: 同 id 二次保存 = 改名, 行数不增 (原实现会插出第二行) */
    @Test
    void updateChangesRowWithoutInserting() {
        Long id = writeService.save(new JobCategorySaveRequest(List.of(
                new JobCategorySaveRequest.Group("合同测试类别B", null, null, "QA-CAT-B", null, 0))))
                .ids().get(0);
        writeService.save(new JobCategorySaveRequest(List.of(
                new JobCategorySaveRequest.Group("合同测试类别B改", null, String.valueOf(id),
                        "QA-CAT-B", "改后备注", 3))));
        OrgJobCategoryEntity row = categoryMapper.selectById(id);
        assertThat(row.getName()).isEqualTo("合同测试类别B改");
        assertThat(row.getDescription()).isEqualTo("改后备注");
        assertThat(row.getSort()).isEqualTo(3);
        assertThat(categoryMapper.selectCount(
                Wrappers.<OrgJobCategoryEntity>lambdaQuery()
                        .eq(OrgJobCategoryEntity::getCode, "QA-CAT-B"))).isEqualTo(1);
    }

    /** 编码未删行内唯一 (ORG-1014); 编辑自己不改编码不撞 */
    @Test
    void duplicateCodeRejectedButSelfUpdateAllowed() {
        Long id = writeService.save(new JobCategorySaveRequest(List.of(
                new JobCategorySaveRequest.Group("合同测试类别C", null, null, "QA-CAT-C", null, 0))))
                .ids().get(0);
        assertThatThrownBy(() -> writeService.save(new JobCategorySaveRequest(List.of(
                new JobCategorySaveRequest.Group("合同测试类别D", null, null, "QA-CAT-C", null, 0)))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("QA-CAT-C");
        writeService.save(new JobCategorySaveRequest(List.of(
                new JobCategorySaveRequest.Group("合同测试类别C改", null, String.valueOf(id),
                        "QA-CAT-C", null, 0))));
    }

    /** 换父防环 (ORG-1015): 挂到自己或自己后代下面即拒 */
    @Test
    void cyclicParentRejected() {
        Long parent = writeService.save(new JobCategorySaveRequest(List.of(
                new JobCategorySaveRequest.Group("合同测试父类", null, null, "QA-CAT-P", null, 0))))
                .ids().get(0);
        Long child = writeService.save(new JobCategorySaveRequest(List.of(
                new JobCategorySaveRequest.Group("合同测试子类", String.valueOf(parent), null,
                        "QA-CAT-CH", null, 0)))).ids().get(0);
        assertThatThrownBy(() -> writeService.save(new JobCategorySaveRequest(List.of(
                new JobCategorySaveRequest.Group("合同测试父类", String.valueOf(child),
                        String.valueOf(parent), "QA-CAT-P", null, 0)))))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> writeService.save(new JobCategorySaveRequest(List.of(
                new JobCategorySaveRequest.Group("合同测试父类", String.valueOf(parent),
                        String.valueOf(parent), "QA-CAT-P", null, 0)))))
                .isInstanceOf(BizException.class);
    }
}
