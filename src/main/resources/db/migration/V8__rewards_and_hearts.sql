ALTER TABLE app_users ADD COLUMN hearts integer NOT NULL DEFAULT 5 CHECK(hearts>=0);
ALTER TABLE app_users ADD COLUMN hearts_updated_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE lesson_attempts ADD COLUMN xp_reason varchar(20) NOT NULL DEFAULT 'FIRST';
ALTER TABLE practice_sessions ADD COLUMN awarded_xp integer NOT NULL DEFAULT 0;
