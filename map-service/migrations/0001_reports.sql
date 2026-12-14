CREATE TABLE reports (
 id TEXT PRIMARY KEY, campus TEXT NOT NULL CHECK(campus IN ('chennai','vellore')),
 version TEXT NOT NULL, kind TEXT NOT NULL, detail TEXT NOT NULL,
 lat REAL NOT NULL, lon REAL NOT NULL, feature TEXT,
 photo INTEGER NOT NULL DEFAULT 0, created INTEGER NOT NULL,
 status TEXT NOT NULL DEFAULT 'pending' CHECK(status IN ('pending','reviewing','resolved','dismissed'))
);
CREATE INDEX report_queue ON reports(status,created DESC);
CREATE INDEX report_expiry ON reports(created);
