package com.jc.oa.fin;

import com.jc.oa.common.web.ErrorCode;
import java.util.Map;

/**
 * 支出分类写域错误码 (EXP-xxxx, —— /exptree 页三处写动作:
 * 分类树增删改、备注映射增删改、单据分类挂点保存。
 *
 * <p>提示语与本仓前端 {@code src/data/exptree.ts} 的校验文案逐字同源 (两轨同一句人话);
 * 带节点名/备注动态段落的分支由 {@code BizException(枚举, 拼好的句子)} 覆盖 message,
 * 本枚举只登记默认段与码位。</p>
 */
public enum ExpErrorCode implements ErrorCode {

    /** EXP-0001 节点不存在 (改名/删除按 E 编码定位不到) */
    NODE_NOT_FOUND("EXP-0001", "节点不存在"),

    /** EXP-0002 名称留空 */
    NAME_EMPTY("EXP-0002", "名称不能为空"),

    /** EXP-0003 同层重名 (库侧 uk_exp_node_sibling 同判据, 应用层先拦为好文案) */
    SIBLING_DUP("EXP-0003", "同一层下已有同名节点"),

    /** EXP-0004 系统默认条目 (E9 其他): 不可删、不可改名 */
    SYS_LOCKED("EXP-0004", "「{}」是系统默认条目，不可删除、不可改名"),

    /** EXP-0005 有子节点 —— 只有空叶子才能删 */
    HAS_CHILDREN("EXP-0005", "该节点还有子节点，只有空叶子才能删除"),

    /** EXP-0006 被备注映射引用 */
    MAPPED("EXP-0006", "已有备注映射指向该节点，先解除映射"),

    /** EXP-0007 被银行流水引用 (bank_flow.node_id) */
    FLOW_USED("EXP-0007", "已有银行流水记录挂在该节点上"),

    /** EXP-0008 被报销单引用 (reim_reimbursement.node_id) */
    REIM_USED("EXP-0008", "已有报销单以该节点为用途"),

    /** EXP-0009 映射备注留空 */
    MAP_NOTE_EMPTY("EXP-0009", "银行流水备注必填（如「技术服务费」）"),

    /** EXP-0010 映射目标节点未选 */
    MAP_NODE_EMPTY("EXP-0010", "映射到的节点必选"),

    /** EXP-0011 映射目标节点已不在树里 */
    MAP_NODE_GONE("EXP-0011", "这个节点已经不在分类树里了"),

    /** EXP-0012 映射目标不是末级分类 */
    MAP_NODE_NOT_LEAF("EXP-0012", "「{}」下面还有子分类 —— 映射只能指到末级分类，指到中间节点等于把它下面一整支的支出都归到它头上"),

    /** EXP-0013 备注重复 (库侧 uk_exp_note 唯一) */
    MAP_NOTE_DUP("EXP-0013", "已经有一条「{}」了 —— 同一段备注配两条规则，谁生效要看谁更长，实际是谁也说不清"),

    /** EXP-0014 映射行不存在 */
    MAP_NOT_FOUND("EXP-0014", "备注映射不存在或已删除"),

    /** EXP-0015 挂点指向不存在的节点 */
    HOOK_NODE_GONE("EXP-0015", "{}指向的节点不存在：{}"),

    /** EXP-0016 挂点指向已停用节点 */
    HOOK_NODE_DISABLED("EXP-0016", "节点「{}」已停用，不能作为{}");

    /**
     * uk 约束名 → 业务码 (DupKeyGuard 撞号翻译, ProjectErrorCode 同款)。uk_exp_node_sibling 按
     * parent_id 判组而应用层按 E 编码判 (ExpNodeCodes 两套判据的错位窗口: 孤儿行 parent_id 为空
     * 被库当一级、编码上却是子级), 应用层查重放行后 insert/update 撞唯一时折 EXP-0003 同句人话,
     * 不冒 SYS-500; V224 已把 V18 孤儿挂回, 本映射管并发与历史错位残余。
     */
    public static final Map<String, ErrorCode> DUP_UKS =
            Map.of("uk_exp_node_sibling", SIBLING_DUP);

    private final String code;

    private final String message;

    ExpErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
