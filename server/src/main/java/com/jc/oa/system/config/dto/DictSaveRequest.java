package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.List;

/**
 * 字典维护保存入参 (覆写 + keyed 行级 diff 双语义): code=字典编码, values=新的枚举值全集 (顺序即展示顺序),
 * codes=与 values 下标对齐的英文标识 (V39/CT1, 可缺省=全部按同 label 保留原标识),
 * ids=与 values 下标对齐的行主键 JSON 串 (keyed 先行刀 S2b, 仅 keyed 字典且含非空项时走行级 diff
 * —— 命中 UPDATE 保行 id / 无 id INSERT / 缺行 DELETE; 缺省或全空=全量覆写兼容窗口, plain 不送)。
 * 空列表 = 清空该字典; 逐项非空由 service 校验 (与前端抽屉同语义)。
 */
public record DictSaveRequest(
        @NotBlank(message = "字典编码不能为空") String code,
        List<String> values,
        List<String> codes,
        List<String> ids) {
}
