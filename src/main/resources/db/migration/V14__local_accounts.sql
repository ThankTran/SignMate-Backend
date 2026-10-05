alter table app_users add column login_email varchar(320);
alter table app_users add column password_hash varchar(100);
alter table app_users add column onboarding_complete boolean not null default false;
create unique index ux_users_login_email on app_users(login_email);
create table account_sessions (
    token_hash varchar(64) primary key,
    user_id uuid not null references app_users(id) on delete cascade,
    created_at timestamp with time zone not null,
    expires_at timestamp with time zone not null
);
create index ix_account_sessions_user on account_sessions(user_id);
