-- V30: 考试链 (t3.1b, app exam.js v29 + exam-take.js)
--   exam_question 题库 (客观题选项/答案 JSONB; 判断题选项固定 A正确/B错误)
--   exam_paper    试卷 (考生名单 JSONB 直选 [培训链移出, 见 specs/exam.md §3]; 满分算出不存)
--   exam_sheet    答卷 (答题中可 resume; 客观题交卷即判; 问答题待阅卷; UNIQUE paper×user×attempt)
--   exam_sheet_log 留痕 append-only

CREATE TABLE exam_question (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stem       TEXT         NOT NULL,
    type       SMALLINT     NOT NULL,              -- 1 单选 2 多选 3 判断 4 问答
    score      INT          NOT NULL DEFAULT 5,
    cat        VARCHAR(50),
    state      SMALLINT     NOT NULL DEFAULT 1,    -- 1 启用 2 停用
    analysis   TEXT,
    options    JSONB        NOT NULL DEFAULT '[]', -- [{k,t}]
    answer     JSONB,                              -- "A" 或 ["A","B"]; 问答 NULL
    created_by BIGINT,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted    BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE exam_paper (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    candidates JSONB        NOT NULL DEFAULT '[]', -- [userId...]
    items      JSONB        NOT NULL DEFAULT '[]', -- [{qid, score}]
    pass       INT,                                -- NULL=不设及格线
    duration   INT,                                -- NULL=不限时
    state      SMALLINT     NOT NULL DEFAULT 1,    -- 1 草稿 2 已发布 3 已停用
    retake     BOOLEAN      NOT NULL DEFAULT FALSE,
    show_answer BOOLEAN     NOT NULL DEFAULT FALSE,
    by_name    VARCHAR(100),
    created_by BIGINT,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted    BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE exam_sheet (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    paper_id   BIGINT      NOT NULL,
    user_id    BIGINT      NOT NULL,
    name       VARCHAR(100) NOT NULL,             -- 考生名快照
    attempt    INT         NOT NULL DEFAULT 1,
    start_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    submit_at  TIMESTAMPTZ,
    timeout    BOOLEAN     NOT NULL DEFAULT FALSE,
    state      SMALLINT    NOT NULL DEFAULT 0,    -- 0 答题中 1 待阅卷 2 已判分
    obj_score  INT,
    subj_score INT,
    score      INT,                               -- NULL=还没有分 (待阅卷≠0分)
    blanks     INT         NOT NULL DEFAULT 0,
    wrongs     INT         NOT NULL DEFAULT 0,
    answers    JSONB       NOT NULL DEFAULT '{}', -- {qid: 作答}
    grades     JSONB       NOT NULL DEFAULT '{}', -- {qid: 阅卷给分}
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_exam_sheet UNIQUE (paper_id, user_id, attempt)
);

CREATE TABLE exam_sheet_log (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sheet_id   BIGINT      NOT NULL,
    action     VARCHAR(20) NOT NULL,              -- 开始/交卷/判分
    detail     VARCHAR(500),
    operator   VARCHAR(100),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_exam_sheet_log_sheet ON exam_sheet_log (sheet_id);

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (340, 0, '考试管理', 1, '/admin/exam', 'admin/exam', 'exam:edit', 74, 0, 0),
    (341, 340, '阅卷',    2, NULL, NULL, 'exam:grade', 10, 0, 0),
    (342, 0, '我的考试', 1, '/my-exam', 'my-exam', 'exam:take', 30, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 340), (1, 341), (1, 342),
    (2, 342), (3, 342), (5, 342), (6, 342),
    (7, 342), (8, 342), (9, 342), (10, 342);
