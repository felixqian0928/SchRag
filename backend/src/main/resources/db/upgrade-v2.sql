-- =============================================================
-- v1 → v2 升级脚本（仅对已存在的旧库执行一次）
-- 新库直接跑 schema-mysql.sql 即可，不需要执行本文件
-- 用法：mysql -uroot -p campus_media < db/upgrade-v2.sql
-- =============================================================

ALTER TABLE sys_user
    ADD COLUMN gender      VARCHAR(10)  NOT NULL DEFAULT 'UNKNOWN' COMMENT 'MALE/FEMALE/OTHER/UNKNOWN',
    ADD COLUMN student_no  VARCHAR(40)  COMMENT '学号/工号',
    ADD COLUMN college     VARCHAR(80)  COMMENT '所属二级学院',
    ADD COLUMN avatar_path VARCHAR(300) COMMENT '头像相对存储路径',
    ADD COLUMN work_status VARCHAR(12)  NOT NULL DEFAULT 'WORKING' COMMENT 'WORKING 工作 / OFF 不工作',
    ADD COLUMN join_status VARCHAR(12)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'PENDING/APPLIED/ACTIVE/REJECTED';

ALTER TABLE work_node
    ADD COLUMN start_time DATETIME COMMENT '工作开始时间',
    ADD COLUMN end_time   DATETIME COMMENT '工作结束时间';

-- 新表（也已包含在 schema-mysql.sql 中，重复执行无副作用）
CREATE TABLE IF NOT EXISTS organization (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    name        VARCHAR(120) NOT NULL,
    invite_code VARCHAR(40)  NOT NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_org_invite_code (invite_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='组织（单组织部署，只存一行）';

CREATE TABLE IF NOT EXISTS join_application (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    user_id       BIGINT       NOT NULL,
    invite_code   VARCHAR(40)  NOT NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    apply_remark  VARCHAR(500),
    review_reason VARCHAR(500),
    reviewer_id   BIGINT,
    reviewed_at   DATETIME,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_join_user (user_id),
    KEY idx_join_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='加入组织申请';

CREATE TABLE IF NOT EXISTS member_profile (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    user_id         BIGINT        NOT NULL,
    specialties     VARCHAR(500),
    work_intents    VARCHAR(500),
    daily_hours     DECIMAL(4, 1),
    available_from  DATE,
    available_to    DATE,
    work_experience TEXT,
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_profile_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='成员档案';

CREATE TABLE IF NOT EXISTS member_skill (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    user_id     BIGINT      NOT NULL,
    skill_name  VARCHAR(40) NOT NULL,
    proficiency TINYINT     NOT NULL DEFAULT 3,
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_skill_user_name (user_id, skill_name),
    KEY idx_skill_name (skill_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='成员技能及熟练度';

CREATE TABLE IF NOT EXISTS node_worker (
    id             BIGINT   NOT NULL AUTO_INCREMENT,
    node_id        BIGINT   NOT NULL,
    user_id        BIGINT   NOT NULL,
    assigned_by    BIGINT   NOT NULL,
    force_assigned TINYINT  NOT NULL DEFAULT 0,
    assigned_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_nw_node_user (node_id, user_id),
    KEY idx_nw_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='工作节点工作队伍';
