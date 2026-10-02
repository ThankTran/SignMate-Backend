-- Curriculum selection must not be inferred from earned XP.
alter table app_users add column curriculum_level varchar(30) not null default 'Cơ bản';
alter table app_users add constraint chk_curriculum_level check (curriculum_level in ('Cơ bản','Trung cấp','Nâng cao'));
