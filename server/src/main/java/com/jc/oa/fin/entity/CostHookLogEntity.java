package com.jc.oa.fin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 挂点调整留痕 (V18 cost_hook_log, append-only: 永不 UPDATE/DELETE, CI grep 挡)。
 * 一次保存里每改一枚挂点落一行 (hook_key + from_code + to_code), what = 给人看的那句全路径差异。
 */
@Getter
@Setter
@TableName("cost_hook_log")
public class CostHookLogEntity extends AppendOnlyEntity {

    /** 改的是哪枚挂点 (settle / salary) */
    private String hookKey;

    /** 调整前的 E 编码 */
    private String fromCode;

    /** 调整后的 E 编码 */
    private String toCode;

    /** 留痕文案: 「结算挂点：全路径 → 全路径」 */
    private String what;

    /** 操作人显示名 (会话 nickname, 服务端取, 不信前端) */
    private String operatorName;
}
