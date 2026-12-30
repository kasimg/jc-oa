package com.jc.oa.asset.dto;

/** 资产流转行出参 (照前端 AssetLog 逐键): id=AL+主键, at=created_at 日期段;
 *  dueOn=预计归还日期 (AB3 追加尾键, 空=长期配发/非领用动作, 前端缺键兜空串兼容)。 */
public record AssetLogView(String id, String assetId, String kind, String who, String at,
        String note, String by, String dueOn) {
}
