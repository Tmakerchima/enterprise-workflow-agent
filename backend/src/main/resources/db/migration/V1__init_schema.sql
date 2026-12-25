-- Enterprise Workflow Agent - Initial Schema (PostgreSQL 16 & H2 PostgreSQL-mode compatible)

CREATE TABLE organizations (
    id VARCHAR(36) PRIMARY KEY,
    code VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(200) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE users (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL REFERENCES organizations(id),
    username VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    email VARCHAR(160) NOT NULL,
    role VARCHAR(32) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_users_org ON users(organization_id);

CREATE TABLE system_policies (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL UNIQUE REFERENCES organizations(id),
    confidence_threshold DOUBLE PRECISION NOT NULL DEFAULT 0.75,
    require_approval_for_customer_profile_update BOOLEAN NOT NULL DEFAULT TRUE,
    max_step_retries INTEGER NOT NULL DEFAULT 3,
    step_timeout_ms BIGINT NOT NULL DEFAULT 15000,
    rate_limit_per_minute INTEGER NOT NULL DEFAULT 120,
    updated_by VARCHAR(64) NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE customers (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL REFERENCES organizations(id),
    code VARCHAR(64) NOT NULL,
    name VARCHAR(200) NOT NULL,
    taxpayer_type VARCHAR(40) NOT NULL,
    industry VARCHAR(120),
    contact_name VARCHAR(120) NOT NULL,
    contact_email VARCHAR(160) NOT NULL,
    contact_phone VARCHAR(40),
    status VARCHAR(32) NOT NULL,
    notes TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_customers_org_code UNIQUE (organization_id, code)
);
CREATE INDEX idx_customers_org ON customers(organization_id);

CREATE TABLE customer_document_requirements (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL REFERENCES organizations(id),
    customer_id VARCHAR(36) NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    document_type VARCHAR(40) NOT NULL,
    required BOOLEAN NOT NULL DEFAULT TRUE,
    min_count INTEGER NOT NULL DEFAULT 1,
    description VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_customer_req_type UNIQUE (customer_id, document_type)
);
CREATE INDEX idx_req_org_customer ON customer_document_requirements(organization_id, customer_id);

CREATE TABLE documents (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL REFERENCES organizations(id),
    customer_id VARCHAR(36) NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    billing_period VARCHAR(16) NOT NULL,
    original_file_name VARCHAR(255) NOT NULL,
    extension VARCHAR(16) NOT NULL,
    content_type VARCHAR(120),
    file_size_bytes BIGINT NOT NULL,
    storage_path VARCHAR(600) NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    version_number INTEGER NOT NULL DEFAULT 1,
    document_type VARCHAR(40) NOT NULL,
    status VARCHAR(40) NOT NULL,
    confidence DOUBLE PRECISION,
    detected_period VARCHAR(16),
    classification_reason TEXT,
    is_duplicate BOOLEAN NOT NULL DEFAULT FALSE,
    duplicate_of_id VARCHAR(36),
    is_corrupted BOOLEAN NOT NULL DEFAULT FALSE,
    parse_error TEXT,
    page_count INTEGER,
    sheet_count INTEGER,
    image_width INTEGER,
    image_height INTEGER,
    extracted_text TEXT,
    metadata_json TEXT,
    confirmed_by VARCHAR(64),
    confirmed_at TIMESTAMP WITH TIME ZONE,
    uploaded_by VARCHAR(64) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_docs_org_customer_period ON documents(organization_id, customer_id, billing_period);
CREATE INDEX idx_docs_sha256 ON documents(organization_id, customer_id, billing_period, sha256);

CREATE TABLE workflow_tasks (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL REFERENCES organizations(id),
    customer_id VARCHAR(36) NOT NULL REFERENCES customers(id),
    billing_period VARCHAR(16) NOT NULL,
    title VARCHAR(255) NOT NULL,
    current_state VARCHAR(48) NOT NULL,
    execution_status VARCHAR(32) NOT NULL,
    failed_step VARCHAR(48),
    cycle_number INTEGER NOT NULL DEFAULT 1,
    retry_count INTEGER NOT NULL DEFAULT 0,
    total_duration_ms BIGINT NOT NULL DEFAULT 0,
    last_error TEXT,
    missing_report_json TEXT,
    created_by VARCHAR(64) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX idx_tasks_org_state ON workflow_tasks(organization_id, current_state);
CREATE INDEX idx_tasks_exec_status ON workflow_tasks(execution_status);
CREATE INDEX idx_tasks_org_customer ON workflow_tasks(organization_id, customer_id);

CREATE TABLE workflow_step_executions (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL REFERENCES organizations(id),
    task_id VARCHAR(36) NOT NULL REFERENCES workflow_tasks(id) ON DELETE CASCADE,
    step_name VARCHAR(48) NOT NULL,
    cycle_number INTEGER NOT NULL DEFAULT 1,
    status VARCHAR(32) NOT NULL,
    attempt INTEGER NOT NULL DEFAULT 1,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    finished_at TIMESTAMP WITH TIME ZONE,
    duration_ms BIGINT,
    input_summary TEXT,
    output_summary TEXT,
    error_message TEXT,
    idempotency_key VARCHAR(160),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_steps_task ON workflow_step_executions(task_id, started_at);
CREATE INDEX idx_steps_org ON workflow_step_executions(organization_id, created_at);

CREATE TABLE notifications (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL REFERENCES organizations(id),
    task_id VARCHAR(36) REFERENCES workflow_tasks(id) ON DELETE SET NULL,
    customer_id VARCHAR(36) NOT NULL REFERENCES customers(id),
    channel VARCHAR(32) NOT NULL,
    recipient_name VARCHAR(120) NOT NULL,
    recipient_contact VARCHAR(160) NOT NULL,
    subject VARCHAR(300) NOT NULL,
    content TEXT NOT NULL,
    status VARCHAR(32) NOT NULL,
    adapter_mode VARCHAR(40) NOT NULL,
    simulated BOOLEAN NOT NULL DEFAULT TRUE,
    approval_request_id VARCHAR(36),
    idempotency_key VARCHAR(160),
    sent_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_notif_org ON notifications(organization_id, created_at);
CREATE INDEX idx_notif_task ON notifications(task_id);

CREATE TABLE approval_requests (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL REFERENCES organizations(id),
    task_id VARCHAR(36) REFERENCES workflow_tasks(id) ON DELETE SET NULL,
    customer_id VARCHAR(36) REFERENCES customers(id) ON DELETE SET NULL,
    billing_period VARCHAR(16),
    type VARCHAR(48) NOT NULL,
    status VARCHAR(32) NOT NULL,
    title VARCHAR(300) NOT NULL,
    summary TEXT,
    notification_id VARCHAR(36) REFERENCES notifications(id) ON DELETE SET NULL,
    missing_report_json TEXT,
    proposed_payload TEXT,
    current_payload TEXT,
    requested_by VARCHAR(64) NOT NULL,
    decided_by VARCHAR(64),
    decision_comment TEXT,
    idempotency_key VARCHAR(160),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    decided_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX idx_approvals_org_status ON approval_requests(organization_id, status, created_at);
CREATE INDEX idx_approvals_task ON approval_requests(task_id);

CREATE TABLE tool_call_logs (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL REFERENCES organizations(id),
    task_id VARCHAR(36),
    step_name VARCHAR(48),
    tool_name VARCHAR(80) NOT NULL,
    status VARCHAR(32) NOT NULL,
    input_json TEXT,
    output_json TEXT,
    error_message TEXT,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    idempotency_key VARCHAR(160),
    executed_by VARCHAR(64) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_tool_logs_org ON tool_call_logs(organization_id, created_at);
CREATE INDEX idx_tool_logs_task ON tool_call_logs(task_id);

CREATE TABLE llm_call_logs (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL REFERENCES organizations(id),
    task_id VARCHAR(36),
    document_id VARCHAR(36),
    operation VARCHAR(64) NOT NULL,
    provider VARCHAR(32) NOT NULL,
    model_name VARCHAR(80) NOT NULL,
    prompt_tokens INTEGER NOT NULL DEFAULT 0,
    completion_tokens INTEGER NOT NULL DEFAULT 0,
    total_tokens INTEGER NOT NULL DEFAULT 0,
    latency_ms BIGINT NOT NULL DEFAULT 0,
    valid_structured_output BOOLEAN NOT NULL DEFAULT TRUE,
    retry_count INTEGER NOT NULL DEFAULT 0,
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_llm_logs_org ON llm_call_logs(organization_id, created_at);
CREATE INDEX idx_llm_logs_task ON llm_call_logs(task_id);

CREATE TABLE audit_logs (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL REFERENCES organizations(id),
    actor_username VARCHAR(64) NOT NULL,
    actor_role VARCHAR(32) NOT NULL,
    action VARCHAR(80) NOT NULL,
    resource_type VARCHAR(64) NOT NULL,
    resource_id VARCHAR(64),
    details TEXT,
    client_ip VARCHAR(64),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_audit_logs_org ON audit_logs(organization_id, created_at);

CREATE TABLE idempotency_records (
    id VARCHAR(36) PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL REFERENCES organizations(id),
    idempotency_key VARCHAR(180) NOT NULL,
    operation_type VARCHAR(64) NOT NULL,
    response_payload TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_idempotency_org_key UNIQUE (organization_id, idempotency_key)
);
CREATE INDEX idx_idempotency_key ON idempotency_records(organization_id, idempotency_key);
