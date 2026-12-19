CREATE TABLE crawler_term_successes (
    term_key VARCHAR(15) NOT NULL,
    last_success_at DATETIME(6) NOT NULL,
    PRIMARY KEY (term_key)
) ENGINE=InnoDB;
