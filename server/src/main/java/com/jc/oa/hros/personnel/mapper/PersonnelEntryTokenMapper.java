package com.jc.oa.hros.personnel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.personnel.entity.PersonnelEntryTokenEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_entry_token mapper —— 单表走 wrapper 链式 (红线 D19)。 */
@Mapper
public interface PersonnelEntryTokenMapper extends BaseMapper<PersonnelEntryTokenEntity> {
}
