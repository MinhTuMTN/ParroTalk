-- Migration: Create shared system_settings table and seed auth registration window defaults
CREATE TABLE IF NOT EXISTS system_settings (
    setting_key   VARCHAR(120) PRIMARY KEY,
    setting_value TEXT,
    value_type    VARCHAR(32)  NOT NULL DEFAULT 'STRING' CHECK (value_type IN ('BOOLEAN', 'DATETIME', 'STRING', 'NUMBER', 'JSON')),
    description   TEXT,
    updated_by    UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

INSERT INTO system_settings (setting_key, setting_value, value_type, description)
VALUES
    ('auth.registration.enabled', 'false', 'BOOLEAN', 'Whether new user registration is enabled'),
    ('auth.registration.start_at', NULL, 'DATETIME', 'UTC ISO-8601 timestamp when registration opens (nullable = no start bound)'),
    ('auth.registration.end_at', NULL, 'DATETIME', 'UTC ISO-8601 timestamp when registration closes (nullable = no end bound)')
ON CONFLICT (setting_key) DO NOTHING;
