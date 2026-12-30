package com.jc.oa.common.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** ErrorCode.require 单测 (方法词表刀1 T2): null 抛本码 BizException, 非 null 原样返回 */
class ErrorCodeRequireTest {

    /** 测试码: 无占位固定文案 (NOT_FOUND 族真实形状) */
    private enum TestCode implements ErrorCode {
        THING_GONE("TST-0001", "资源不存在");

        private final String code;
        private final String message;

        TestCode(String code, String message) {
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

    @Test
    void nullThrowsBizExceptionWithOwnCode() {
        BizException e = assertThrows(BizException.class, () -> TestCode.THING_GONE.require(null));
        assertEquals("TST-0001", e.getErrorCode().code());
        assertEquals("资源不存在", e.getMessage());
    }

    @Test
    void foundPassesThroughUnchanged() {
        Object row = new Object();
        assertSame(row, TestCode.THING_GONE.require(row));
        assertNotNull(TestCode.THING_GONE.require("x"));
    }
}
