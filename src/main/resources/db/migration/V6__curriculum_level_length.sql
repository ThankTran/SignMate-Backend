ALTER TABLE app_users ALTER COLUMN curriculum_level TYPE varchar(20);
ALTER TABLE app_users ADD COLUMN has_set_level boolean NOT NULL DEFAULT false;
