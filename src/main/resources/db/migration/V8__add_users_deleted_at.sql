-- V8: Soft delete를 위한 deleted_at 컬럼 추가

ALTER TABLE users ADD COLUMN deleted_at DATETIME(6);