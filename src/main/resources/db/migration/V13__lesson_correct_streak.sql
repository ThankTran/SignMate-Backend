alter table lesson_attempts add column correct_streak integer not null default 0;
alter table lesson_attempts add column signs_recorded boolean not null default false;
