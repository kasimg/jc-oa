package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.OrgWorkDistrictConstants;
import com.jc.oa.hros.org.OrgWorkDistrictConstants.City;
import com.jc.oa.hros.org.OrgWorkDistrictConstants.Province;
import com.jc.oa.hros.org.dto.WorkCityView;
import com.jc.oa.hros.org.dto.WorkDistrictView;
import com.jc.oa.hros.org.dto.WorkPlaceView;
import com.jc.oa.hros.org.entity.OrgWorkPlaceEntity;
import com.jc.oa.hros.org.mapper.OrgWorkPlaceMapper;
import com.jc.oa.hros.org.mapping.OrgWorkPlaceMapping;
import com.jc.oa.hros.org.util.OrgWorkDistrictUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作地点读服务: 全量列表、已用城市聚合 (原站 work_city_list = 员工已用城市, 非字典全量)、
 * 区划下拉字典。地点列表按 sort/id 升序。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgWorkPlaceQueryService {

    private final OrgWorkPlaceMapper workPlaceMapper;

    /** GET /api/org/work-places 全量行集 */
    public List<WorkPlaceView> list() {
        return allSorted().stream().map(OrgWorkPlaceMapping::placeView).toList();
    }

    /** GET /api/org/work-places/work-city-list: 按工作地点里实际使用的城市聚合 */
    public List<WorkCityView> workCityList() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, OrgWorkPlaceEntity> sample = new LinkedHashMap<>();
        for (OrgWorkPlaceEntity place : allSorted()) {
            if (!OaTexts.hasText(place.getCityId())) {
                continue;
            }
            counts.merge(place.getCityId(), 1, Integer::sum);
            sample.putIfAbsent(place.getCityId(), place);
        }
        List<WorkCityView> out = new ArrayList<>();
        for (Map.Entry<String, OrgWorkPlaceEntity> entry : sample.entrySet()) {
            Province province = OrgWorkDistrictUtils.provinceOrNull(
                    entry.getValue().getProvinceId());
            City city = OrgWorkDistrictUtils.cityOrNull(province, entry.getKey());
            if (city == null) {
                continue;
            }
            out.add(new WorkCityView(city.id(), city.name(), province.id(), province.name(),
                    counts.get(city.id())));
        }
        return List.copyOf(out);
    }

    /** GET /api/org/work-districts: 沙箱区划字典平铺 (省先市后, 字典顺序) */
    public List<WorkDistrictView> districtOptions() {
        List<WorkDistrictView> out = new ArrayList<>();
        for (Province province : OrgWorkDistrictConstants.PROVINCES) {
            out.add(OrgWorkPlaceMapping.provinceView(province));
            for (City city : province.cities()) {
                out.add(OrgWorkPlaceMapping.cityView(province, city));
            }
        }
        return List.copyOf(out);
    }

    /** 全量未删行 (sort + id 升序) */
    public List<OrgWorkPlaceEntity> allSorted() {
        return workPlaceMapper.selectList(Wrappers.<OrgWorkPlaceEntity>lambdaQuery()
                .orderByAsc(OrgWorkPlaceEntity::getSort)
                .orderByAsc(OrgWorkPlaceEntity::getId));
    }

    /** 单行 (可空语义方法: null = 不存在/已删) */
    public OrgWorkPlaceEntity findOrNull(Long id) {
        return id == null ? null : workPlaceMapper.selectById(id);
    }

    /** 单行视图 (写端点回显; 调用方保证行存在) */
    public WorkPlaceView toView(OrgWorkPlaceEntity entity) {
        return OrgWorkPlaceMapping.placeView(
                OrgErrorCode.WORK_PLACE_NOT_FOUND.require(entity));
    }
}
