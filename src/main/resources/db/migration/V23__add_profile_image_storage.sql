CREATE TABLE image_object (
    object_key varchar(120) PRIMARY KEY,
    kind varchar(16) NOT NULL CHECK (kind IN ('PROFILE', 'REVIEW')),
    state varchar(16) NOT NULL CHECK (state IN ('PREPARED', 'LIVE', 'RETIRED')),
    cleanup_at timestamptz,
    CONSTRAINT ck_image_object_cleanup CHECK ((state = 'LIVE') = (cleanup_at IS NULL))
);

CREATE INDEX ix_image_object_cleanup ON image_object (kind, cleanup_at, object_key) WHERE cleanup_at IS NOT NULL;

ALTER TABLE member ADD COLUMN profile_image_key varchar(120);
ALTER TABLE member ADD CONSTRAINT fk_member_profile_image FOREIGN KEY (profile_image_key) REFERENCES image_object(object_key);
