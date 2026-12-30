package com.jc.oa.hros.approval.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.util.CollectionUtils;

/**
 * lines 明细控件写侧单源 (段 B): 请求 ext.lines = [{k, rows:[{子控件类型键:值}]}], 校验
 * 链 = k 闸 → 行数 1..上限 → 逐行逐子控件 (行键 ⊆ children / 行内必填 / 格式 / 字典项 /
 * 行内附件 path 闸), 产出权威快照 (n/cols 服务端权威, 改名删列不影响已交单)。行内附件
 * 行对象自持不进整单 attachments; 金额合计 amountTotal 从落库 ext 读 (Factory 回填)。
 */
public final class ApprovalLinesCtrlSupport {

    private ApprovalLinesCtrlSupport() {
    }

    /** lines 快照写侧 (writeInstanceExt 委托): 权威化后装进 ext 根, 无内容不落键。组装在
     *  件内完成不对外返回 Map (service 包公开出参禁裸 Map); 行对象子键 = 子控件实例 key */
    public static void putLines(Map<String, Object> ext, Object raw, List<String> controls,
            Map<String, ApprovalCtrlProps> meta, ApprovalCustomCtrlSupport.BindingChecker binding) {
        if (raw == null) {
            return;
        }
        if (!(raw instanceof List<?> list)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(ApprovalConstants.TEXT_CTRL_EXT_INVALID);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Object item : list) {
            Map<String, Object> row = writeOne(item, controls, meta, binding, seen);
            if (row != null) {
                out.add(row);
            }
        }
        if (!CollectionUtils.isEmpty(out)) {
            ext.put(ApprovalCtrlConstants.FORM_EXT_KEY_LINES, out);
        }
    }

    /** 单明细实例: k 闸 → children 取用 → 行数组闸 → 逐行权威化 */
    private static Map<String, Object> writeOne(Object item, List<String> controls,
            Map<String, ApprovalCtrlProps> meta, ApprovalCustomCtrlSupport.BindingChecker binding,
            Set<String> seen) {
        if (!(item instanceof Map<?, ?> entry)
                || !(entry.get(ApprovalCtrlConstants.LINES_SNAPSHOT_KEY_K) instanceof String k)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(ApprovalConstants.TEXT_CTRL_EXT_INVALID);
        }
        String name = displayName(k, meta);
        if (!controls.contains(k)
                || !ApprovalCtrlConstants.CUSTOM_CONTROL_LINES.equals(
                        ApprovalCustomTypeMapping.typeOf(k))) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CTRL_UNKNOWN_OFF, k));
        }
        if (!seen.add(k)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CTRL_DUPLICATED, name));
        }
        ApprovalCtrlProps m = meta.get(k);
        List<ApprovalCtrlProps.Child> children = m == null ? null : m.children();
        if (CollectionUtils.isEmpty(children)) {
            // 防御: 保存口已闸 children 必配, 请求期配置缺失同拒 (脏模板不静默放行)
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_CTRL_CHILD_EMPTY, name));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(ApprovalCtrlConstants.LINES_SNAPSHOT_KEY_K, k);
        out.put(ApprovalCtrlConstants.LINES_SNAPSHOT_KEY_N, name);
        out.put(ApprovalCtrlConstants.LINES_SNAPSHOT_KEY_COLS, colsOf(children));
        out.put(ApprovalCtrlConstants.LINES_SNAPSHOT_KEY_ROWS, writeRows(name, children,
                entry.get(ApprovalCtrlConstants.LINES_SNAPSHOT_KEY_ROWS), binding));
        return out;
    }

    /** 列头快照 [{t,n}] (children 序; 详情按此出列, 不依赖当前模板) */
    private static List<Map<String, Object>> colsOf(List<ApprovalCtrlProps.Child> children) {
        List<Map<String, Object>> cols = new ArrayList<>();
        for (ApprovalCtrlProps.Child child : children) {
            Map<String, Object> col = new LinkedHashMap<>();
            col.put(ApprovalConstants.CTRL_SNAPSHOT_KEY_T, child.t());
            col.put(ApprovalConstants.CTRL_SNAPSHOT_KEY_N, childName(child));
            cols.add(col);
        }
        return cols;
    }

    /** 行数组闸 (1..上限) + 逐行权威化 */
    private static List<Map<String, Object>> writeRows(String name,
            List<ApprovalCtrlProps.Child> children, Object raw,
            ApprovalCustomCtrlSupport.BindingChecker binding) {
        if (!(raw instanceof List<?> rows) || CollectionUtils.isEmpty(rows)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_LINES_EMPTY, name));
        }
        if (rows.size() > ApprovalCtrlConstants.LINES_MAX_ROWS) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_LINES_OVER, name,
                    ApprovalCtrlConstants.LINES_MAX_ROWS));
        }
        List<Map<String, Object>> rowsOut = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            rowsOut.add(writeRow(name, children, rows.get(i), i + 1, binding));
        }
        return rowsOut;
    }

    /** 单行: 行键 ⊆ children (未知行键拒) → 按 children 序权威化各格 */
    private static Map<String, Object> writeRow(String name, List<ApprovalCtrlProps.Child> children,
            Object raw, int lineNo, ApprovalCustomCtrlSupport.BindingChecker binding) {
        if (!(raw instanceof Map<?, ?> row)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(ApprovalConstants.TEXT_CTRL_EXT_INVALID);
        }
        requireRowKeys(name, children, row);
        Map<String, Object> out = new LinkedHashMap<>();
        for (ApprovalCtrlProps.Child child : children) {
            String cellName = childName(child);
            String type = ApprovalCustomTypeMapping.typeOf(OaTexts.text(child.t()));
            if (ApprovalCtrlConstants.CUSTOM_CONTROL_ATTACH.equals(type)) {
                List<Map<String, Object>> attach = writeRowAttach(name, lineNo,
                        row.get(child.t()));
                if (attach != null) {
                    out.put(child.t(), attach);
                } else if (Boolean.TRUE.equals(child.required())) {
                    throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                            ApprovalCtrlConstants.TEXT_LINES_CELL_REQUIRED, name,
                            lineNo, cellName));
                }
                continue;
            }
            String value = cellText(row.get(child.t()));
            if (!OaTexts.hasText(value)) {
                if (Boolean.TRUE.equals(child.required())) {
                    throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                            ApprovalCtrlConstants.TEXT_LINES_CELL_REQUIRED, name,
                            lineNo, cellName));
                }
                continue;
            }
            checkCell(name, lineNo, cellName, child, value, binding);
            out.put(child.t(), value);
        }
        return out;
    }

    /** 行键闸: 每个行键须是模板的某个子控件实例 key (未知行键拒) */
    private static void requireRowKeys(String name, List<ApprovalCtrlProps.Child> children,
            Map<?, ?> row) {
        for (Object cellKey : row.keySet()) {
            if (childOf(children, OaTexts.text(String.valueOf(cellKey))) == null) {
                throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                        ApprovalCtrlConstants.TEXT_CTRL_CHILD_UNKNOWN, name,
                        OaTexts.text(String.valueOf(cellKey))));
            }
        }
    }

    /** 单格格式闸 (按实例 key 的类型分派, 续例如 text#2 同走类型闸; 行内 dictPick 经绑定闸查库) */
    private static void checkCell(String name, int lineNo, String cellName,
            ApprovalCtrlProps.Child child, String value,
            ApprovalCustomCtrlSupport.BindingChecker binding) {
        String type = ApprovalCustomTypeMapping.typeOf(OaTexts.text(child.t()));
        int max = ApprovalConstants.CUSTOM_CONTROL_TEXTAREA.equals(type)
                ? ApprovalConstants.CTRL_TEXTAREA_MAX
                : ApprovalConstants.CUSTOM_CONTROL_NUMBER.equals(type)
                        || ApprovalConstants.CUSTOM_CONTROL_AMOUNT.equals(type)
                        ? ApprovalConstants.CTRL_NUMBER_MAX
                        : ApprovalConstants.CTRL_TEXT_MAX;
        if (value.length() > max) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_LINES_CELL_OVER, name, lineNo, cellName, max));
        }
        if (ApprovalConstants.CUSTOM_CONTROL_NUMBER.equals(type)
                || ApprovalConstants.CUSTOM_CONTROL_AMOUNT.equals(type)) {
            try {
                new BigDecimal(value);
            } catch (NumberFormatException e) {
                throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                        ApprovalCtrlConstants.TEXT_LINES_CELL_NOT_NUMBER, name, lineNo, cellName));
            }
        }
        if (ApprovalConstants.CUSTOM_CONTROL_DATE.equals(type) && OaTime.parseDate(value) == null) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_LINES_CELL_DATE_INVALID, name, lineNo, cellName));
        }
        if (ApprovalCtrlConstants.CUSTOM_CONTROL_DICT_PICK.equals(type) && binding != null
                && binding.resolve(type, value, child.dictType()) == null) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_LINES_CELL_DICT_INVALID, name, lineNo, cellName));
        }
    }

    /** 行内附件 (行对象内自持按行回显, 不进整单 attachments): 条目形状同整单附件
     *  (name/path 必填 + path 首段 approval/; size 透传), 文件本体已在 FileStore 落盘 */
    private static List<Map<String, Object>> writeRowAttach(String name, int lineNo, Object raw) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof List<?> list)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_LINES_CELL_ATTACH_INVALID, name, lineNo));
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> a)
                    || !(a.get(ApprovalCtrlConstants.ATTACH_KEY_NAME) instanceof String n)
                    || !OaTexts.hasText(n)
                    || !(a.get(ApprovalCtrlConstants.ATTACH_KEY_PATH) instanceof String path)
                    || !path.startsWith(ApprovalConstants.ATTACH_PATH_PREFIX)) {
                throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                        ApprovalCtrlConstants.TEXT_LINES_CELL_ATTACH_INVALID, name, lineNo));
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put(ApprovalCtrlConstants.ATTACH_KEY_NAME, OaTexts.trim(n));
            row.put(ApprovalCtrlConstants.ATTACH_KEY_PATH, path);
            if (a.get(ApprovalCtrlConstants.ATTACH_KEY_SIZE) instanceof Number size) {
                row.put(ApprovalCtrlConstants.ATTACH_KEY_SIZE, size.longValue());
            }
            out.add(row);
        }
        return CollectionUtils.isEmpty(out) ? null : out;
    }

    /** 行内取格: 字符串修剪; 数字载荷 (防御性) 折串; 其余形状 = 未填 */
    private static String cellText(Object v) {
        if (v instanceof String s) {
            return OaTexts.text(OaTexts.trim(s));
        }
        if (v instanceof Number n) {
            return String.valueOf(n);
        }
        return OaConstants.EMPTY;
    }

    /** children 里找子控件配置 (行键 = 子控件类型; 无 = null) */
    private static ApprovalCtrlProps.Child childOf(List<ApprovalCtrlProps.Child> children,
            String t) {
        for (ApprovalCtrlProps.Child c : children) {
            if (t.equals(c.t())) {
                return c;
            }
        }
        return null;
    }

    /** 子控件名 (缺折子类型默认名, 单源 mapping.defaultName; 类型按实例 key 折) */
    private static String childName(ApprovalCtrlProps.Child child) {
        String name = OaTexts.text(OaTexts.trim(child.name()));
        return name.isEmpty()
                ? ApprovalCustomTypeMapping.defaultName(
                        ApprovalCustomTypeMapping.typeOf(OaTexts.text(child.t())))
                : name;
    }

    /** 控件名 (实例 id; 缺设置折默认名) */
    private static String displayName(String k, Map<String, ApprovalCtrlProps> meta) {
        ApprovalCtrlProps m = meta.get(k);
        return m == null ? ApprovalCustomTypeMapping.defaultName(k) : m.name();
    }
}
