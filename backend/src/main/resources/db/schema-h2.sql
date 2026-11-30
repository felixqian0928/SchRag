-- =============================================================
-- H2（MODE=MySQL）建表脚本 —— 仅用于免安装的本地演示环境（dev profile）
-- 与 db/schema-mysql.sql 表结构一一对应，差异只有：不写 ENGINE/CHARSET/COMMENT/二级索引
-- =============================================================

CREATE TABLE IF NOT EXISTS sys_user (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    username   VARCHAR(64)  NOT NULL UNIQUE,
    password   VARCHAR(100) NOT NULL,
    real_name  VARCHAR(64)  NOT NULL,
    role       VARCHAR(20)  NOT NULL,
    status     TINYINT      NOT NULL DEFAULT 1,
    gender     VARCHAR(10)  NOT NULL DEFAULT 'UNKNOWN',
    student_no VARCHAR(40),
    college    VARCHAR(80),
    major      VARCHAR(80),
    class_name VARCHAR(80),
    admin_flag TINYINT      NOT NULL DEFAULT 0,
    avatar_path VARCHAR(300),
    work_status VARCHAR(12) NOT NULL DEFAULT 'WORKING',
    join_status VARCHAR(12) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 存量 H2 文件库升级：新增列（新库执行时为 no-op）
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS gender VARCHAR(10) NOT NULL DEFAULT 'UNKNOWN';
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS student_no VARCHAR(40);
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS college VARCHAR(80);
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS major VARCHAR(80);
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS class_name VARCHAR(80);
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS admin_flag TINYINT NOT NULL DEFAULT 0;
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS avatar_path VARCHAR(300);
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS work_status VARCHAR(12) NOT NULL DEFAULT 'WORKING';
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS join_status VARCHAR(12) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE work_node ADD COLUMN IF NOT EXISTS start_time DATETIME;
ALTER TABLE work_node ADD COLUMN IF NOT EXISTS end_time DATETIME;

CREATE TABLE IF NOT EXISTS role_change_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT      NOT NULL,
    from_role   VARCHAR(20) NOT NULL,
    to_role     VARCHAR(20) NOT NULL,
    operator_id BIGINT      NOT NULL,
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS activity (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    title       VARCHAR(120) NOT NULL,
    description VARCHAR(2000),
    start_time  DATETIME,
    location    VARCHAR(120),
    status      VARCHAR(20)  NOT NULL DEFAULT 'ONGOING',
    created_by  BIGINT       NOT NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS work_node (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    activity_id BIGINT       NOT NULL,
    name        VARCHAR(120) NOT NULL,
    type        VARCHAR(30)  NOT NULL,
    assignee_id BIGINT       NOT NULL,
    start_time  DATETIME,
    end_time    DATETIME,
    status      VARCHAR(20)  NOT NULL DEFAULT 'ASSIGNED',
    remark      VARCHAR(500),
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS material (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    activity_id     BIGINT       NOT NULL,
    work_node_id    BIGINT       NOT NULL,
    uploader_id     BIGINT       NOT NULL,
    title           VARCHAR(120) NOT NULL,
    file_type       VARCHAR(20)  NOT NULL,
    file_path       VARCHAR(300) NOT NULL,
    file_name       VARCHAR(200) NOT NULL,
    file_size       BIGINT       NOT NULL DEFAULT 0,
    mime_type       VARCHAR(120),
    description     VARCHAR(2000),
    current_version INT          NOT NULL DEFAULT 1,
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    file_hash       VARCHAR(64),
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS material_version (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    material_id  BIGINT       NOT NULL,
    version_no   INT          NOT NULL,
    file_path    VARCHAR(300) NOT NULL,
    file_name    VARCHAR(200) NOT NULL,
    file_size    BIGINT       NOT NULL DEFAULT 0,
    mime_type    VARCHAR(120),
    description  VARCHAR(2000),
    change_note  VARCHAR(500),
    submitted_by BIGINT       NOT NULL,
    submitted_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (material_id, version_no)
);

CREATE TABLE IF NOT EXISTS material_review (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    material_id    BIGINT      NOT NULL,
    version_no     INT         NOT NULL,
    reviewer_id    BIGINT      NOT NULL,
    result         VARCHAR(20) NOT NULL,
    reason         VARCHAR(500),
    is_self_review TINYINT     NOT NULL DEFAULT 0,
    reviewed_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS material_tag (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    material_id BIGINT      NOT NULL,
    tag_name    VARCHAR(40) NOT NULL,
    source      VARCHAR(10) NOT NULL DEFAULT 'MANUAL',
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (material_id, tag_name)
);

CREATE TABLE IF NOT EXISTS article (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    activity_id     BIGINT       NOT NULL,
    title           VARCHAR(200) NOT NULL,
    author_id       BIGINT       NOT NULL,
    current_version INT          NOT NULL DEFAULT 1,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS article_version (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    article_id   BIGINT       NOT NULL,
    version_no   INT          NOT NULL,
    content      TEXT         NOT NULL,
    change_note  VARCHAR(500),
    submitted_by BIGINT       NOT NULL,
    submitted_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (article_id, version_no)
);

CREATE TABLE IF NOT EXISTS article_review (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    article_id     BIGINT      NOT NULL,
    version_no     INT         NOT NULL,
    reviewer_id    BIGINT      NOT NULL,
    result         VARCHAR(20) NOT NULL,
    reason         VARCHAR(500),
    is_self_review TINYINT     NOT NULL DEFAULT 0,
    reviewed_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS notification (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    receiver_id BIGINT       NOT NULL,
    type        VARCHAR(30)  NOT NULL,
    biz_id      BIGINT       NOT NULL,
    biz_type    VARCHAR(20)  NOT NULL,
    content     VARCHAR(500) NOT NULL,
    is_read     TINYINT      NOT NULL DEFAULT 0,
    action_type VARCHAR(30)  NOT NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS ai_task_log (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    material_id    BIGINT,
    task_type      VARCHAR(30)   NOT NULL,
    model_name     VARCHAR(80)   NOT NULL,
    input_summary  VARCHAR(500),
    output_summary VARCHAR(1000),
    operator_id    BIGINT,
    created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS embedding_chunk (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    biz_type    VARCHAR(20)   NOT NULL,
    biz_id      BIGINT        NOT NULL,
    activity_id BIGINT        NOT NULL,
    content     VARCHAR(2000) NOT NULL,
    vector_data TEXT          NOT NULL,
    dim         INT           NOT NULL,
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- =============================================================
-- v2 新增：组织邀请码、加入申请、成员技能画像、工作队伍
-- =============================================================

CREATE TABLE IF NOT EXISTS organization (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(120) NOT NULL,
    invite_code VARCHAR(40)  NOT NULL UNIQUE,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS join_application (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id       BIGINT       NOT NULL,
    invite_code   VARCHAR(40)  NOT NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    apply_remark  VARCHAR(500),
    review_reason VARCHAR(500),
    reviewer_id   BIGINT,
    reviewed_at   DATETIME,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS member_profile (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id        BIGINT       NOT NULL UNIQUE,
    specialties    VARCHAR(500),
    work_intents   VARCHAR(500),
    daily_hours    DECIMAL(4, 1),
    available_from DATE,
    available_to   DATE,
    work_experience CLOB,
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS member_skill (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT      NOT NULL,
    skill_name  VARCHAR(40) NOT NULL,
    proficiency TINYINT     NOT NULL DEFAULT 3,
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, skill_name)
);

CREATE TABLE IF NOT EXISTS node_worker (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    node_id        BIGINT   NOT NULL,
    user_id        BIGINT   NOT NULL,
    assigned_by    BIGINT   NOT NULL,
    force_assigned TINYINT  NOT NULL DEFAULT 0,
    assigned_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (node_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_join_status ON join_application (status);
CREATE INDEX IF NOT EXISTS idx_nw_user ON node_worker (user_id);
