-- 교사도 날짜별 명단/출석률을 등록일 기준으로 계산한다.
-- NULL 허용: 값이 없으면 created_at 날짜를 등록일로 사용하고, 이전 버전으로 롤백해도 INSERT가 실패하지 않는다.
ALTER TABLE teacher
    ADD COLUMN registered_at DATE NULL;

-- 2025-05-17은 기존 교사를 일괄 입력한 날이므로 실제 등록일이 아니다.
UPDATE teacher
SET registered_at = CASE
    WHEN DATE(created_at) = '2025-05-17' THEN '2025-01-01'
    ELSE DATE(created_at)
END;
