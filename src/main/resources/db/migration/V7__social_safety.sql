ALTER TABLE friendships ADD COLUMN rejected_at timestamp with time zone;
CREATE INDEX ix_friendships_sender_status ON friendships(sender_id,status);
CREATE INDEX ix_friendships_recipient_status ON friendships(recipient_id,status);
CREATE TABLE user_blocks (
 id uuid PRIMARY KEY,
 blocker_id uuid NOT NULL REFERENCES app_users(id),
 blocked_id uuid NOT NULL REFERENCES app_users(id),
 created_at timestamp with time zone NOT NULL,
 UNIQUE(blocker_id,blocked_id), CHECK(blocker_id<>blocked_id)
);
CREATE INDEX ix_blocks_blocked ON user_blocks(blocked_id);
CREATE TABLE friend_request_events (
 id uuid PRIMARY KEY,
 sender_id uuid NOT NULL REFERENCES app_users(id),
 created_at timestamp with time zone NOT NULL
);
CREATE INDEX ix_friend_request_events_sender_time ON friend_request_events(sender_id,created_at);
