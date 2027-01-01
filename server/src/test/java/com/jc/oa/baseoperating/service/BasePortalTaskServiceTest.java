package com.jc.oa.baseoperating.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 基地门户任务服务纯逻辑单元测试（02 号工单：角色视角裁剪与所属项目状态同步）。
 */
@Tag("data-safety")
class BasePortalTaskServiceTest {

    @Test
    void resolveAllowedScope_cropsByPortalRole() {
        assertEquals("all",
                BasePortalTaskWriteService.resolveAllowedScope(BaseOperatingConstants.PORTAL_ROLE_HQ_MULTI, "all"));
        assertEquals("owned",
                BasePortalTaskWriteService.resolveAllowedScope(BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER, "owned"));
        assertEquals("claimed",
                BasePortalTaskWriteService.resolveAllowedScope(BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER, "claimed"));

        assertEquals("owned",
                BasePortalTaskWriteService.resolveAllowedScope(BaseOperatingConstants.PORTAL_ROLE_TASK_LEADER, "all"));
        assertEquals("claimed",
                BasePortalTaskWriteService.resolveAllowedScope(BaseOperatingConstants.PORTAL_ROLE_TASK_LEADER, "claimed"));

        assertEquals("claimed",
                BasePortalTaskWriteService.resolveAllowedScope(BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE, "all"));
        assertEquals("claimed",
                BasePortalTaskWriteService.resolveAllowedScope(BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE, "owned"));
    }

    @Test
    void normalizeProjectStatus_syncsCorrectly() {
        assertEquals("in_progress", BasePortalTaskWriteService.normalizeProjectStatus(null));
        assertEquals("in_progress", BasePortalTaskWriteService.normalizeProjectStatus(1));
        assertEquals("paused", BasePortalTaskWriteService.normalizeProjectStatus(2));
        assertEquals("ended", BasePortalTaskWriteService.normalizeProjectStatus(3));
    }
}
