LOCK TABLE member IN SHARE ROW EXCLUSIVE MODE;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM member GROUP BY lower(btrim(email)) HAVING count(*) > 1) THEN
        RAISE EXCEPTION 'Member email normalization conflict. Resolve duplicate accounts before migrating.';
    END IF;
END
$$;

UPDATE member SET email = lower(btrim(email)) WHERE email <> lower(btrim(email));

CREATE UNIQUE INDEX ux_member_email_normalized ON member (lower(btrim(email)));
