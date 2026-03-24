alter table jobs
    add column if not exists clip_start_sec double precision,
    add column if not exists clip_end_sec double precision;

