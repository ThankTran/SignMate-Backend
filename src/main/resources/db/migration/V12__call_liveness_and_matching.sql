alter table call_sessions add column last_ping_at timestamp with time zone;
alter table call_sessions add column common_topics varchar(1000) not null default '[]';
update call_sessions set last_ping_at = coalesce(started_at, created_at);
alter table match_tickets add column topics_json varchar(1000) not null default '[]';
alter table match_tickets add column queued_at timestamp with time zone not null default current_timestamp;
create index idx_match_available on match_tickets(call_id, expires_at, queued_at);
