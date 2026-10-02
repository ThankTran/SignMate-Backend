ALTER TABLE questions ADD COLUMN prompt varchar(250) NOT NULL DEFAULT 'Ký hiệu trong video có nghĩa là gì?';
ALTER TABLE questions ADD COLUMN content_status text NOT NULL DEFAULT '';
ALTER TABLE lessons ADD COLUMN published boolean NOT NULL DEFAULT false;
ALTER TABLE lessons ADD COLUMN content_version integer NOT NULL DEFAULT 2;
ALTER TABLE lesson_attempts ADD COLUMN content_version integer NOT NULL DEFAULT 1;
