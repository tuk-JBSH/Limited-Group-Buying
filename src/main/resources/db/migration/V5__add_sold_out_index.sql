ALTER TABLE group_buying ADD COLUMN is_sold_out BOOLEAN
    GENERATED ALWAYS AS (qty_sold >= qty_limited) STORED;
CREATE INDEX idx_group_buying_sold_out ON group_buying (is_sold_out, start_at);