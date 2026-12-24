CREATE TABLE ticket_job (
    job_id BIGINT NOT NULL AUTO_INCREMENT,
    ticket VARCHAR(128) NOT NULL,
    draft VARCHAR(500),
    attempts INT NOT NULL DEFAULT 0,
    claimed_at DATETIME(6),
    failed_at DATETIME(6),
    retry_at DATETIME(6),
    lease_token CHAR(36),
    lease_until DATETIME(6),
    completed_at DATETIME(6),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (job_id),
    INDEX expired_attempts (attempts, lease_until),
    INDEX pending_jobs (completed_at, failed_at, job_id),
    CHECK (CHAR_LENGTH(TRIM(ticket)) > 0)
) ENGINE=InnoDB;

CREATE TABLE ticket_outbox (
    job_id BIGINT NOT NULL,
    ticket VARCHAR(128) NOT NULL,
    draft VARCHAR(500) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    claimed_at DATETIME(6),
    failed_at DATETIME(6),
    retry_at DATETIME(6),
    lease_token CHAR(36),
    lease_until DATETIME(6),
    sent_at DATETIME(6),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (job_id),
    INDEX expired_attempts (attempts, lease_until),
    FOREIGN KEY (job_id) REFERENCES ticket_job (job_id),
    INDEX pending_events (sent_at, failed_at, job_id)
) ENGINE=InnoDB;
