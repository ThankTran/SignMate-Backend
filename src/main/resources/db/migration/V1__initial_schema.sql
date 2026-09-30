create table app_users (
    id uuid primary key,
    firebase_uid varchar(128) not null unique,
    name varchar(100) not null,
    email varchar(320),
    bio varchar(500) not null,
    user_type varchar(20) not null,
    profile_privacy varchar(20) not null,
    friend_list_privacy varchar(20) not null,
    stats_privacy varchar(20) not null,
    xp integer not null,
    streak integer not null,
    best_streak integer not null,
    last_active_date date,
    created_at timestamp with time zone not null,
    version bigint not null
);

create table chapters (
    id bigint primary key,
    title varchar(150) not null,
    description varchar(500) not null,
    header_x double precision not null,
    header_y double precision not null,
    quiz_x double precision not null,
    quiz_y double precision not null
);

create table lessons (
    id bigint primary key,
    chapter_id bigint not null,
    title varchar(150) not null,
    icon varchar(40) not null,
    x double precision not null,
    y double precision not null,
    position integer not null,
    foreign key (chapter_id) references chapters(id)
);

create table questions (
    id bigint primary key,
    lesson_id bigint not null,
    position integer not null,
    title varchar(150) not null,
    video_url varchar(250) not null,
    explanation varchar(500) not null,
    correct_option varchar(1) not null,
    options_json text not null,
    foreign key (lesson_id) references lessons(id)
);

create table lesson_attempts (
    id uuid primary key,
    user_id uuid not null,
    lesson_id bigint not null,
    session_key varchar(128) not null,
    hearts integer not null,
    started_at timestamp with time zone not null,
    finished_at timestamp with time zone,
    score integer not null,
    awarded_xp integer not null,
    unique (user_id,lesson_id,session_key),
    foreign key (user_id) references app_users(id),
    foreign key (lesson_id) references lessons(id)
);

create table answers (
    id uuid primary key,
    attempt_id uuid not null,
    question_id bigint not null,
    selected_option varchar(1) not null,
    correct boolean not null,
    unique (attempt_id,question_id),
    foreign key (attempt_id) references lesson_attempts(id),
    foreign key (question_id) references questions(id)
);

create table lesson_progress (
    id uuid primary key,
    user_id uuid not null,
    lesson_id bigint not null,
    best_score integer not null,
    completed boolean not null,
    xp_awarded boolean not null,
    unique (user_id,lesson_id),
    foreign key (user_id) references app_users(id),
    foreign key (lesson_id) references lessons(id)
);

create table quiz_attempts (
    id uuid primary key,
    user_id uuid not null,
    chapter_id bigint not null,
    session_key varchar(128) not null,
    score integer not null,
    correct_count integer not null,
    total_questions integer not null,
    awarded_xp integer not null,
    created_at timestamp with time zone not null,
    unique (user_id,chapter_id,session_key),
    foreign key (user_id) references app_users(id),
    foreign key (chapter_id) references chapters(id)
);

create table xp_events (
    id uuid primary key,
    user_id uuid not null,
    amount integer not null,
    source varchar(40) not null,
    created_at timestamp with time zone not null,
    foreign key (user_id) references app_users(id)
);

create table friendships (
    id uuid primary key,
    pair_key varchar(73) not null,
    sender_id uuid not null,
    recipient_id uuid not null,
    status varchar(20) not null,
    created_at timestamp with time zone not null,
    unique (pair_key),
    foreign key (sender_id) references app_users(id),
    foreign key (recipient_id) references app_users(id)
);

create table notifications (
    id uuid primary key,
    user_id uuid not null,
    type varchar(40) not null,
    message varchar(500) not null,
    read_at timestamp with time zone,
    created_at timestamp with time zone not null,
    foreign key (user_id) references app_users(id)
);

create table call_sessions (
    id uuid primary key,
    caller_id uuid not null,
    callee_id uuid not null,
    status varchar(20) not null,
    topic varchar(150) not null,
    created_at timestamp with time zone not null,
    started_at timestamp with time zone,
    ended_at timestamp with time zone,
    foreign key (caller_id) references app_users(id),
    foreign key (callee_id) references app_users(id)
);

create table call_reviews (
    id uuid primary key,
    call_id uuid not null,
    user_id uuid not null,
    rating integer not null,
    comment varchar(1000) not null,
    unique (call_id,user_id),
    foreign key (call_id) references call_sessions(id),
    foreign key (user_id) references app_users(id)
);

create table call_reports (
    id uuid primary key,
    call_id uuid not null,
    user_id uuid not null,
    reason varchar(1000) not null,
    created_at timestamp with time zone not null,
    foreign key (call_id) references call_sessions(id),
    foreign key (user_id) references app_users(id)
);

create table call_signals (
    id bigint generated by default as identity primary key,
    call_id uuid not null,
    user_id uuid not null,
    type varchar(20) not null,
    payload text not null,
    created_at timestamp with time zone not null,
    foreign key (call_id) references call_sessions(id),
    foreign key (user_id) references app_users(id)
);

create table chat_messages (
    id bigint generated by default as identity primary key,
    call_id uuid not null,
    user_id uuid not null,
    text varchar(2000) not null,
    created_at timestamp with time zone not null,
    foreign key (call_id) references call_sessions(id),
    foreign key (user_id) references app_users(id)
);

create table match_tickets (
    id uuid primary key,
    user_id uuid not null,
    topic varchar(150) not null,
    expires_at timestamp with time zone not null,
    call_id uuid,
    unique (user_id),
    foreign key (user_id) references app_users(id),
    foreign key (call_id) references call_sessions(id)
);

create table match_lock (
    id bigint primary key
);

create table practice_sessions (
    id uuid primary key,
    user_id uuid not null,
    session_key varchar(128) not null,
    sign varchar(100) not null,
    started_at timestamp with time zone not null,
    finished_at timestamp with time zone,
    unique (user_id,session_key),
    foreign key (user_id) references app_users(id)
);

insert into match_lock (id) values (1);
create index idx_xp_user_time on xp_events(user_id, created_at);
create index idx_notifications_user_time on notifications(user_id, created_at);
create index idx_calls_caller_time on call_sessions(caller_id, created_at);
create index idx_calls_callee_time on call_sessions(callee_id, created_at);
create index idx_signals_call_id on call_signals(call_id, id);
create index idx_chat_call_id on chat_messages(call_id, id);
create index idx_match_topic_expiry on match_tickets(topic, expires_at);

