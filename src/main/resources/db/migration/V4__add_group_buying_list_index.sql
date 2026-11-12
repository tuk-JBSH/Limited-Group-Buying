-- v4: 인덱스 생성
CREATE INDEX idx_group_buying_list ON group_buying (start_at, end_at, qty_sold, qty_limited);