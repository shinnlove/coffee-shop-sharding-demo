-- 同一 mysql 会话须先设置 @first_bucket、@sale、@capacity。
-- 重跑只补缺失的行。绝不能把正在售卖的活动余额重置为初始配额。
INSERT INTO sale_stock_0 (bucket_id, sale_id, capacity, available)
VALUES (@first_bucket, @sale, @capacity, @capacity)
ON DUPLICATE KEY UPDATE capacity = capacity;

INSERT INTO sale_stock_1 (bucket_id, sale_id, capacity, available)
VALUES (@first_bucket + 1, @sale, @capacity, @capacity)
ON DUPLICATE KEY UPDATE capacity = capacity;
