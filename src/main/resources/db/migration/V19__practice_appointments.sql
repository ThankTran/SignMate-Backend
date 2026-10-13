create table practice_appointments (
    id uuid primary key,
    sender_id uuid not null references app_users(id),
    recipient_id uuid not null references app_users(id),
    starts_at timestamp with time zone not null,
    topic varchar(150) not null,
    status varchar(20) not null check (status in ('pending','accepted','declined')),
    created_at timestamp with time zone not null,
    check (sender_id <> recipient_id)
);
create index ix_appointments_sender_time on practice_appointments(sender_id, starts_at);
create index ix_appointments_recipient_time on practice_appointments(recipient_id, starts_at);
