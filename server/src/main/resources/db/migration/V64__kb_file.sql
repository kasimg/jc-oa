-- 公司资料 (任务计划 2026-10-19 刀③ KB1): 扁平列表+类目, 附件数组 JSONB 单表载体, 不建附件子表
CREATE TABLE kb_file (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title      VARCHAR(200)  NOT NULL, -- 标题
    cat        VARCHAR(100)  NOT NULL, -- 类目 (存字典名称, CT4 后「单据认名称」口径)
    note       TEXT,                   -- 说明
    files      JSONB         NOT NULL DEFAULT '[]', -- 附件数组 [{path,name,size,type}] (FileStore 落盘元数据)
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
