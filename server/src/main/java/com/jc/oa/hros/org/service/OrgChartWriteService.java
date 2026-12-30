package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.AgencyCreateRequest;
import com.jc.oa.hros.org.dto.CompanyLeaderRequest;
import com.jc.oa.hros.org.dto.OrgChartNodeView;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.entity.OrgAgencyEntity;
import com.jc.oa.hros.org.entity.OrgCompanyEntity;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.factory.OrgChartFactory;
import com.jc.oa.hros.org.mapper.OrgAgencyMapper;
import com.jc.oa.hros.org.mapper.OrgCompanyMapper;
import com.jc.oa.hros.org.mapper.OrgEmployeeRefMapper;
import com.jc.oa.hros.org.mapping.OrgChartMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 架构图写服务: 管理机构新建/删除 + 公司负责人设置/卸任。
 *
 * <p>公司负责人: empId 空 = 卸任; 非空必须命中未删员工 (ORG-1056), 姓名与岗位职务快照
 * 由员工档案回读。原站空对象即成功清空属无入参校验缺陷 (§7.10), 沙箱不复刻 ——
 * 请求体缺失走参数错误, 显式空 empId 才执行卸任。</p>
 *
 * <p>管理机构变更留痕本轮不做 (任务书可选项; 原站亦未观测 history 接口),
 * 后续如需补留痕可新增 agency 历史表, 不改现有接口形状。</p>
 */
@Service
@RequiredArgsConstructor
public class OrgChartWriteService {

    private final OrgCompanyMapper companyMapper;
    private final OrgAgencyMapper agencyMapper;
    private final OrgChartQueryService queryService;
    private final OrgPositionQueryService positionQueryService;
    private final OrgEmployeeRefMapper employeeRefMapper;
    private final OrgChartFactory factory;

    /** 新建管理机构: type=4 由出参置值, 名称 trim 后入库, 返回节点视图 */
    @Transactional
    public OrgChartNodeView createAgency(AgencyCreateRequest req) {
        OrgAgencyEntity agency = factory.agency(req.name());
        agencyMapper.insert(agency);
        return OrgChartMapping.agencyNode(agency);
    }

    /** 删除管理机构: 逻辑删; id 非数字/查无同折 ORG-1088 */
    @Transactional
    public void deleteAgency(OrgIdRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        OrgAgencyEntity agency = OrgErrorCode.AGENCY_NOT_FOUND.require(
                id == null ? null : agencyMapper.selectById(id));
        agencyMapper.deleteById(agency.getId());
    }

    /** 设置/卸任公司负责人: 首次写时建单例行, 已有行只动负责人三列 (名称/展示位保留) */
    @Transactional
    public void updateCompanyLeader(CompanyLeaderRequest req) {
        OrgEmployeeRefMapper.EmployeeRow employee = resolveEmployee(req.empId());
        Long leaderId = employee == null ? null : employee.employeeId();
        String leaderName = employee == null ? OaConstants.EMPTY : OaTexts.text(employee.empName());
        String jobTitle = employee == null ? OaConstants.EMPTY : positionTitle(employee.positionId());
        OrgCompanyEntity company = queryService.findCompanyOrNull();
        if (company == null) {
            companyMapper.insert(factory.company(leaderId, leaderName, jobTitle));
            return;
        }
        companyMapper.update(null, Wrappers.<OrgCompanyEntity>lambdaUpdate()
                .eq(OrgCompanyEntity::getId, OrgConstants.COMPANY_SINGLETON_ID)
                .set(OrgCompanyEntity::getLeaderEmpId, leaderId)
                .set(OrgCompanyEntity::getLeaderName, leaderName)
                .set(OrgCompanyEntity::getLeaderJobTitle, jobTitle)
                .set(OrgCompanyEntity::getUpdatedAt, OaTime.now()));
    }

    /** 负责人当前岗位名 (查无/未挂岗位折空串, 列 NOT NULL 需要空串而非 null) */
    private String positionTitle(Long positionId) {
        OrgPositionEntity position = positionId == null ? null
                : positionQueryService.findOrNull(positionId);
        return position == null ? OaConstants.EMPTY : OaTexts.text(position.getName());
    }

    /** empId 空 = 卸任; 传了值则须命中未删员工 (ORG-1056) */
    private OrgEmployeeRefMapper.EmployeeRow resolveEmployee(String rawEmpId) {
        if (!OaTexts.hasText(rawEmpId)) {
            return null;
        }
        Long empId = OrgIdUtils.parseOrNull(rawEmpId);
        OrgEmployeeRefMapper.EmployeeRow employee = empId == null ? null
                : employeeRefMapper.findById(empId);
        if (employee == null) {
            throw OrgErrorCode.EMPLOYEE_NOT_FOUND.of();
        }
        return employee;
    }
}
