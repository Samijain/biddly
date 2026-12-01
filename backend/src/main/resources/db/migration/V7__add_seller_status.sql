-- Challenge 11e (R32): creating auctions needs an admin-approved seller status. Bidding needs nothing.
-- NONE -> PENDING (the user asks) -> APPROVED or REJECTED (an admin decides); REJECTED -> PENDING again.
ALTER TABLE users ADD COLUMN seller_status VARCHAR(20) NOT NULL DEFAULT 'NONE';
ALTER TABLE users ADD CONSTRAINT ck_users_seller_status CHECK (seller_status IN ('NONE', 'PENDING', 'APPROVED', 'REJECTED'));

-- When the user last asked: the admin queue is oldest first.
ALTER TABLE users ADD COLUMN seller_requested_at TIMESTAMPTZ;

-- Anyone who already has auctions keeps selling.
UPDATE users SET seller_status = 'APPROVED' WHERE id IN (SELECT DISTINCT seller_id FROM auctions);

-- The admin queue. Only pending rows are in the index, so it stays tiny however many users there are.
CREATE INDEX idx_users_seller_requests_pending ON users (seller_requested_at) WHERE seller_status = 'PENDING';
