package com.jc.oa.hros.org.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.OrgWorkDistrictConstants.City;
import com.jc.oa.hros.org.OrgWorkDistrictConstants.Province;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.dto.WorkPlaceCreateRequest;
import com.jc.oa.hros.org.dto.WorkPlaceUpdateRequest;
import com.jc.oa.hros.org.dto.WorkPlaceView;
import com.jc.oa.hros.org.entity.OrgWorkPlaceEntity;
import com.jc.oa.hros.org.factory.OrgWorkPlaceFactory;
import com.jc.oa.hros.org.mapper.OrgWorkPlaceMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.org.util.OrgWorkDistrictUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作地点写服务: 新建/编辑/删除。省市必须落在沙箱区划字典内 (原站自造 id 拦「参数错误」,
 * §7.7); cityId 可空, 传了必须属于所选省份。
 */
@Service
@RequiredArgsConstructor
public class OrgWorkPlaceWriteService {

    private final OrgWorkPlaceMapper workPlaceMapper;
    private final OrgWorkPlaceQueryService queryService;
    private final OrgWorkPlaceFactory factory;

    /** 新建 (name/address/provinceId 必填链在请求体注解, 区划合法性在此) */
    @Transactional
    public WorkPlaceView create(WorkPlaceCreateRequest req) {
        validateDistrict(req.provinceId(), req.cityId());
        OrgWorkPlaceEntity entity = factory.place(req.name(), req.address(),
                req.provinceId(), req.cityId(), req.sort());
        workPlaceMapper.insert(entity);
        return queryService.toView(requireRow(entity.getId()));
    }

    /** 编辑: 名称/地址/区划可改; sort 不传保留原值 */
    @Transactional
    public WorkPlaceView update(WorkPlaceUpdateRequest req) {
        Long id = requirePlaceId(req.id());
        OrgWorkPlaceEntity current = OrgErrorCode.WORK_PLACE_NOT_FOUND.require(
                queryService.findOrNull(id));
        validateDistrict(req.provinceId(), req.cityId());
        Integer sort = req.sort() == null ? current.getSort() : req.sort();
        OrgWorkPlaceEntity entity = factory.place(req.name(), req.address(),
                req.provinceId(), req.cityId(), sort);
        entity.setId(id);
        workPlaceMapper.updateById(entity);
        return queryService.toView(requireRow(id));
    }

    /** 删除 (逻辑删); 原站 work_place/delete 单条口径 */
    @Transactional
    public void delete(OrgIdRequest req) {
        Long id = requirePlaceId(req.id());
        OrgErrorCode.WORK_PLACE_NOT_FOUND.require(queryService.findOrNull(id));
        workPlaceMapper.deleteById(id);
    }

    /** 区划校验: 省份必填且在字典内; 城市可空, 传了必须属于该省 */
    private static void validateDistrict(String rawProvinceId, String rawCityId) {
        Province province = OrgWorkDistrictUtils.provinceOrNull(OaTexts.trim(rawProvinceId));
        if (province == null) {
            throw OrgErrorCode.WORK_PLACE_PROVINCE_INVALID.of();
        }
        String cityId = OaTexts.blankToNull(OaTexts.trim(rawCityId));
        if (cityId == null) {
            return;
        }
        City city = OrgWorkDistrictUtils.cityOrNull(province, cityId);
        if (city == null) {
            throw OrgErrorCode.WORK_PLACE_CITY_INVALID.of();
        }
    }

    private static Long requirePlaceId(String raw) {
        Long id = OrgIdUtils.parseOrNull(raw);
        if (id == null) {
            throw OrgErrorCode.WORK_PLACE_NOT_FOUND.of();
        }
        return id;
    }

    private OrgWorkPlaceEntity requireRow(Long id) {
        return OrgErrorCode.WORK_PLACE_NOT_FOUND.require(workPlaceMapper.selectById(id));
    }
}
