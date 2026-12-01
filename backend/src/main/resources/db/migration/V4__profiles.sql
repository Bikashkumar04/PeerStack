CREATE TABLE profiles (
    user_id uuid PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    display_name varchar(80) NOT NULL,
    headline varchar(160) NOT NULL,
    bio varchar(2000) NOT NULL,
    city varchar(100) NOT NULL,
    website varchar(300) NOT NULL,
    github_url varchar(300) NOT NULL,
    linkedin_url varchar(300) NOT NULL,
    avatar_url text,
    avatar_public_id text,
    updated_at timestamptz NOT NULL
);
CREATE TABLE profile_skills (
    user_id uuid NOT NULL REFERENCES profiles(user_id) ON DELETE CASCADE,
    skill varchar(50) NOT NULL,
    PRIMARY KEY (user_id, skill)
);
CREATE INDEX profile_skills_skill_idx ON profile_skills(skill);
CREATE TABLE profile_education (
    user_id uuid NOT NULL REFERENCES profiles(user_id) ON DELETE CASCADE,
    position integer NOT NULL,
    institution varchar(160) NOT NULL,
    degree varchar(160) NOT NULL,
    start_date date NOT NULL,
    end_date date,
    PRIMARY KEY (user_id, position),
    CHECK (end_date IS NULL OR end_date >= start_date)
);
CREATE TABLE profile_experience (
    user_id uuid NOT NULL REFERENCES profiles(user_id) ON DELETE CASCADE,
    position integer NOT NULL,
    company varchar(160) NOT NULL,
    role varchar(160) NOT NULL,
    start_date date NOT NULL,
    end_date date,
    PRIMARY KEY (user_id, position),
    CHECK (end_date IS NULL OR end_date >= start_date)
);
CREATE TABLE avatar_cleanup (
    public_id text PRIMARY KEY,
    created_at timestamptz NOT NULL DEFAULT now()
);
