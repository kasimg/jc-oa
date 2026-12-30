package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleBillFileRequest;
import com.jc.oa.settle.dto.SettleBillUploadResult;
import com.jc.oa.settle.dto.SettleBillFilesRequest;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 上传材料包解析 (V345 代传必须真实材料): files 必填, 盖章件/发票各至少一份 (STL-0006);
 * 每项落盘 path 非空 (STL-0005); 条目追加到已有列表 (驳回时列表已清空 = 干净一轮)。
 */
@Component
public class SettleBillUploadSupport {

    public SettleBillUploadResult resolve(SettleBillEntity bill, SettleBillFilesRequest files, String operator) {
        if (files == null || SettleMapping.safe(files.stamps()).isEmpty()
                || SettleMapping.safe(files.invs()).isEmpty()) {
            throw SettleErrorCode.FILES_INCOMPLETE.of();
        }
        for (SettleBillFileRequest item : files.stamps()) {
            requirePath(item);
        }
        for (SettleBillFileRequest item : files.invs()) {
            requirePath(item);
        }
        String at = OaTime.now().format(OaTime.DATE_TIME);
        return new SettleBillUploadResult(
                fileItems(bill, SettleConstants.FILE_STAMP, bill.getStampFiles(), files.stamps(), at, operator),
                fileItems(bill, SettleConstants.FILE_INV, bill.getInvFiles(), files.invs(), at, operator));
    }

    private static void requirePath(SettleBillFileRequest item) {
        if (item == null || !hasText(trim(item.path()))) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
    }

    /** 附件条目组装 (id 照 mock `{prefix}-{code}-{len+1}`; size JSON number 保真, by=操作人) */
    private static List<Map<String, Object>> fileItems(SettleBillEntity bill, String prefix, String json,
            List<SettleBillFileRequest> files, String at, String operator) {
        List<Map<String, Object>> list = OaJsonb.readList(json);
        for (SettleBillFileRequest f : files) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put(SettleConstants.ID, prefix + SettleConstants.SEP_DASH + bill.getCode() + SettleConstants.SEP_DASH + (list.size() + 1));
            item.put(SettleConstants.NAME, text(f.name()));
            item.put(SettleConstants.SIZE, SettleMapping.outNum(SettleMapping.num(f.size())));
            item.put(SettleConstants.TYPE, text(f.type()));
            item.put(SettleConstants.PATH, trim(f.path()));
            item.put(SettleConstants.AT, at);
            item.put(SettleConstants.BY, operator);
            list.add(item);
        }
        return list;
    }
}
