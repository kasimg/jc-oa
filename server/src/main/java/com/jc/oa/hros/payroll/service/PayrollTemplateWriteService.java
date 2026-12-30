package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollTemplateSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollTemplateView;
import com.jc.oa.hros.payroll.entity.PayrollTemplateEntity;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollTemplateMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工资表模板写服务: 新增/编辑 (列定义) 与删除守卫。
 * 模板名未删行内唯一 (SAL-1012, 编辑排除自身; DB partial unique 兜底);
 * 列定义项目逐个须为未删项目 (SAL-1013; 停用项目允许快照引用 —— 同招聘投放渠道快照口径〔自研定案〕);
 * 删除守卫: 仍被薪资组挂载拒删 (SAL-1014) —— 引用守卫链中段「项目↔模板↔组↔组员」。
 */
@Service
@RequiredArgsConstructor
public class PayrollTemplateWriteService {

    private final PayrollTemplateMapper templateMapper;
    private final PayrollQueryService queryService;
    private final PayrollFactory factory;
    private final PayrollOpLogWriteService opLog;
    private final PayrollItemValidator itemValidator;

    /** 新增/编辑合一: id 空 = 新增; 回显模板详情 */
    @Transactional
    public PayrollTemplateView save(PayrollTemplateSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        PayrollTemplateEntity current = id == null ? null
                : PayrollErrorCode.TEMPLATE_NOT_FOUND.require(queryService.findTemplateOrNull(id));
        PayrollTemplateEntity entity = factory.template(req);
        assertNameUnique(entity.getName(), current);
        assertItemsExist(entity);
        itemValidator.checkUniqueEngineKinds(OaJsonb.readStrList(entity.getItemIds()).stream()
                .map(raw -> queryService.findItemOrNull(OrgIdUtils.parseOrNull(raw))).toList());
        if (current == null) {
            templateMapper.insert(entity);
            opLog.record(PayrollOpModuleEnum.TEMPLATE, PayrollOpActionEnum.CREATE, entity.getName(), itemCountDetail(entity));
        } else {
            entity.setId(current.getId());
            PayrollZoneSqlSupport.updateById(templateMapper, entity, PayrollTemplateEntity::getId,
                    PayrollTemplateEntity::getZone);
            opLog.record(PayrollOpModuleEnum.TEMPLATE, PayrollOpActionEnum.UPDATE, entity.getName(), itemCountDetail(entity));
        }
        return queryService.templateDetail(entity.getId());
    }

    /** 删除: 仍被薪资组挂载拒删 SAL-1014 → 软删 (组换挂模板后旧模板即可删) */
    @Transactional
    public void delete(PayrollIdRequest req) {
        PayrollTemplateEntity template = PayrollErrorCode.TEMPLATE_NOT_FOUND.require(
                queryService.findTemplateOrNull(OrgIdUtils.parseOrNull(req.id())));
        if (queryService.groupsUsingTemplate(template.getId()) > 0) {
            throw PayrollErrorCode.TEMPLATE_REFERENCED_BY_GROUP.of(OaTexts.text(template.getName()));
        }
        PayrollZoneSqlSupport.deleteById(templateMapper, PayrollTemplateEntity::getId,
                PayrollTemplateEntity::getZone, template.getId());
        opLog.record(PayrollOpModuleEnum.TEMPLATE, PayrollOpActionEnum.DELETE, OaTexts.text(template.getName()), OaConstants.EMPTY);
    }

    /** 模板名未删行内唯一, 编辑排除自身 (SAL-1012) */
    private void assertNameUnique(String name, PayrollTemplateEntity self) {
        PayrollTemplateEntity hit = templateMapper.selectOne(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollTemplateEntity>lambdaQuery()
                .eq(PayrollTemplateEntity::getName, name)
                .ne(self != null, PayrollTemplateEntity::getId, self == null ? null : self.getId())
                .last(OaConstants.SQL_LIMIT_ONE), PayrollTemplateEntity::getZone));
        if (hit != null) {
            throw PayrollErrorCode.TEMPLATE_NAME_DUPLICATE.of(name);
        }
    }

    /** 列数摘要 (操作记录 detail) */
    private String itemCountDetail(PayrollTemplateEntity entity) {
        return String.format(PayrollConstants.OP_DETAIL_ITEM_COUNT, OaJsonb.readStrList(entity.getItemIds()).size());
    }

    /** 列定义项目存在性闸 (SAL-1013; 数字闸已在 factory.idSet, 此处只查「未删存在」) */
    private void assertItemsExist(PayrollTemplateEntity entity) {
        for (String raw : OaJsonb.readStrList(entity.getItemIds())) {
            if (queryService.findItemOrNull(OrgIdUtils.parseOrNull(raw)) == null) {
                throw PayrollErrorCode.TEMPLATE_ITEMS_INVALID.of(OaTexts.text(raw));
            }
        }
    }
}
