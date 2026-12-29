-- M1-1 작업 8: 탈퇴 상태와 탈퇴 시각
-- 탈퇴 후 같은 소셜 계정의 재가입은 허용하지 않으므로 uq_members_provider_account는 그대로 둔다.
ALTER TABLE members
    ADD COLUMN status       VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN withdrawn_at TIMESTAMPTZ;

ALTER TABLE members
    ADD CONSTRAINT ck_members_status CHECK (status IN ('ACTIVE', 'WITHDRAWN'));
