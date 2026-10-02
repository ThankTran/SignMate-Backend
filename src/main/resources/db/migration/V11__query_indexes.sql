create index idx_users_privacy_xp on app_users(stats_privacy, xp desc);
create index idx_calls_status_created on call_sessions(status, created_at);
create index idx_progress_user_completed on lesson_progress(user_id, completed);
