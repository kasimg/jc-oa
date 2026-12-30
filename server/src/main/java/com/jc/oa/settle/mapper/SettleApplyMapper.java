package com.jc.oa.settle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleApplyEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * settle_apply mapper (单表查走 wrapper, 零 XML) —— 单号 uk 唯一 requireRow 按 code 定位。
 */
@Mapper
public interface SettleApplyMapper extends BaseMapper<SettleApplyEntity> {

    /** 草稿物理删 (V236): @TableLogic 下 deleteById 是逻辑删, 逻辑删行从单号判重集消失
     *  会造重号撞 uk —— 草稿删除必须物理删 (明细行随删, 留痕 append-only 不删) */
    @Delete("DELETE FROM settle_apply WHERE id = #{id}")
    int hardDeleteById(@Param(SettleConstants.ID) long id);

    /** 批次号序列 (V400): 并发批量发起原子取号, 不同批绝不撞号 */
    @Select("SELECT nextval('settle_apply_batch_seq')")
    Long nextBatchSeq();

    /** 批次号登记 (V400): 主键唯一约束保障不同批次的号不重复 */
    @Insert("INSERT INTO settle_apply_batch (code) VALUES (#{code})")
    int insertBatchCode(@Param(SettleConstants.CODE) String code);

    /** 申请单号按期发号串行化 (同周期并发批量发起不撞 SA-YYMM-NNN) */
    @Select("select pg_advisory_xact_lock(hashtext(#{key}))")
    Object lockApplyCode(@Param("key") String key);
}
