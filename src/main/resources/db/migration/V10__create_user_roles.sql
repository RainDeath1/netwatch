
CREATE TABLE user_roles (
    user_id BIGINT NOT NULL
        REFERENCES users(id) ON DELETE CASCADE,

    role_id BIGINT NOT NULL
        REFERENCES roles(id),

    PRIMARY KEY (user_id, role_id)
);

CREATE INDEX idx_user_roles_role_id
    ON user_roles(role_id);
