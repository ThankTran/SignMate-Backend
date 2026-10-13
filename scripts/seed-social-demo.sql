\set ON_ERROR_STOP on
BEGIN;
SELECT set_config('signmate.seed_email', :'target_email', true);
\if :{?target_user_id}
SELECT set_config('signmate.seed_user_id', :'target_user_id', true);
\else
SELECT set_config('signmate.seed_user_id', '', true);
\endif
DO $$
DECLARE
    target_id uuid;
    matches integer;
    person_id uuid;
    fixture_id uuid;
    pair text;
    stamp timestamptz;
    candidates uuid[];
    names text[] := ARRAY['Nguyễn Minh Anh','Trần Quốc Bảo','Lê Ngọc Hà','Phạm Gia Hân','Hoàng Minh Khang','Vũ Lan Chi','Đặng Đức Nam','Bùi Thảo Vy','Đỗ Tuấn Kiệt'];
    topics text[] := ARRAY['Gia đình','Công việc','Du lịch','Sở thích cá nhân','Giáo dục','Văn hóa & Nghệ thuật'];
BEGIN
    IF current_setting('signmate.seed_user_id') <> '' THEN
        SELECT array_agg(id) INTO candidates FROM app_users
          WHERE id=current_setting('signmate.seed_user_id')::uuid
            AND (lower(email)=lower(trim(current_setting('signmate.seed_email')))
              OR lower(login_email)=lower(trim(current_setting('signmate.seed_email'))));
    ELSE
        -- LocalAuthService.login identifies accounts by login_email, not profile email.
        SELECT array_agg(id) INTO candidates FROM app_users
          WHERE login_email=lower(trim(current_setting('signmate.seed_email')));
        IF coalesce(cardinality(candidates),0)=0 THEN
            SELECT array_agg(id) INTO candidates FROM app_users
              WHERE lower(email)=lower(trim(current_setting('signmate.seed_email')));
        END IF;
    END IF;
    matches := coalesce(cardinality(candidates),0);
    IF matches <> 1 THEN
        RAISE EXCEPTION 'Expected one account, found %. Candidate IDs: %. Use -UserId to select an account explicitly.', matches, candidates;
    END IF;
    target_id := candidates[1];
    RAISE NOTICE 'Seeding account ID: %', target_id;
    PERFORM pg_advisory_xact_lock(hashtext('signmate-social-demo:' || target_id));

    FOR i IN 1..9 LOOP
        person_id := md5('signmate-social-demo-person-v1:' || target_id || ':' || i)::uuid;
        INSERT INTO app_users (id,firebase_uid,name,email,bio,user_type,profile_privacy,
            friend_list_privacy,stats_privacy,xp,streak,best_streak,created_at,version,onboarding_complete)
        VALUES (person_id,'mock-social-' || person_id,names[i],'social-' || person_id || '@example.invalid',
            '[MOCK] Bạn luyện tập ngôn ngữ ký hiệu.','hearing','public','friends','public',
            0,0,0,now()-interval '14 days',0,true)
        ON CONFLICT (id) DO NOTHING;
        pair := least(target_id::text,person_id::text) || ':' || greatest(target_id::text,person_id::text);
        fixture_id := md5('signmate-social-demo-friend-v1:' || pair)::uuid;
        INSERT INTO friendships (id,pair_key,sender_id,recipient_id,status,created_at)
        VALUES (fixture_id,pair,
            CASE WHEN i BETWEEN 5 AND 7 THEN person_id ELSE target_id END,
            CASE WHEN i BETWEEN 5 AND 7 THEN target_id ELSE person_id END,
            CASE WHEN i<=4 THEN 'accepted' ELSE 'pending' END,
            now()-make_interval(hours=>i*3))
        ON CONFLICT (pair_key) DO NOTHING;
    END LOOP;

    FOR i IN 1..6 LOOP
        person_id := md5('signmate-social-demo-person-v1:' || target_id || ':' || (1+(i-1)%4))::uuid;
        fixture_id := md5('signmate-social-demo-call-v1:' || target_id || ':' || i)::uuid;
        stamp := now()-make_interval(hours=>i*5);
        INSERT INTO call_sessions (id,caller_id,callee_id,status,topic,common_topics,created_at,started_at,ended_at)
        VALUES (fixture_id,
            CASE WHEN i%2=0 THEN person_id ELSE target_id END,
            CASE WHEN i%2=0 THEN target_id ELSE person_id END,
            'ended',topics[i],json_build_array(topics[i])::text,stamp-interval '20 seconds',
            stamp,stamp+make_interval(mins=>4+i*2))
        ON CONFLICT (id) DO NOTHING;
    END LOOP;
    RAISE NOTICE 'Social demo ready: 4 friends, 3 incoming requests, 2 outgoing requests, 6 ended calls (existing fixtures preserved).';
END $$;
COMMIT;
