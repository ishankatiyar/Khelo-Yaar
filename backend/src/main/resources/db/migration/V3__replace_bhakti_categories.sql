-- Retires the original Sanskrit stotra seed (KRISHNA/RADHA/RAM/HANUMAN/SHIV/TRADITIONAL)
-- and replaces the category scheme with PRAANDHAN/MANGALACHARAN/NARAYAN_KAVACH.
DELETE FROM bhajan_questions WHERE category IN ('KRISHNA','RADHA','RAM','HANUMAN','SHIV','TRADITIONAL');
ALTER TABLE bhajan_questions DROP CONSTRAINT bhajan_questions_category_check;
ALTER TABLE bhajan_questions ADD CONSTRAINT bhajan_questions_category_check CHECK (category IN ('PRAANDHAN','MANGALACHARAN','NARAYAN_KAVACH'));
