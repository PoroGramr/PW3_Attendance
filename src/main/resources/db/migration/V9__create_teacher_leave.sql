-- 입대, 유학 등으로 잠시 떠난 교사의 휴직 기간. return_date는 다시 나오는 첫날이며 NULL이면 복귀 미정이다.
CREATE TABLE teacher_leave (
    id BIGINT NOT NULL AUTO_INCREMENT,
    teacher_id BIGINT NOT NULL,
    start_date DATE NOT NULL,
    return_date DATE NULL,
    reason VARCHAR(20) NOT NULL,
    memo VARCHAR(255) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_teacher_leave_start UNIQUE (teacher_id, start_date),
    CONSTRAINT fk_teacher_leave_teacher FOREIGN KEY (teacher_id) REFERENCES teacher (id)
) ENGINE=InnoDB;
