ALTER TABLE filing_record ADD COLUMN departments_json VARCHAR(10000) NOT NULL DEFAULT '[]';

UPDATE filing_record
SET departments_json = '[{"id":' || COALESCE(CAST(dept_id AS VARCHAR), 'null')
    || ',"name":"' || REPLACE(REPLACE(COALESCE(dept_name, CAST(dept_id AS VARCHAR), ''), '\', '\\'), '"', '\"')
    || '"}]'
WHERE dept_id IS NOT NULL OR dept_name IS NOT NULL;

DROP INDEX idx_filing_dept;
ALTER TABLE filing_record DROP COLUMN dept_id;
ALTER TABLE filing_record DROP COLUMN dept_name;
