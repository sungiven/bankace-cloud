INSERT INTO monitoring_rule (code, name, category, action, severity, enabled, params, updated_by) VALUES
    ('R-LARGE',  '大额',       'AML', 'ALERT',       'MEDIUM', true, '{"threshold":1000000}', 'system'),
    ('R-STRUCT', '可疑结构化', 'AML', 'ALERT',       'HIGH',   true, '{"lower":950000,"upper":1000000,"windowDays":7,"minCount":3}', 'system'),
    ('R-FREQ',   '短时高频',   'AML', 'ALERT',       'MEDIUM', true, '{"minCount":20}', 'system'),
    ('R-ROUND',  '整数金额',   'AML', 'RECORD_ONLY', 'LOW',    true, '{"multiple":100000}', 'system');
