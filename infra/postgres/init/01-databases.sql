CREATE ROLE iam LOGIN PASSWORD 'iam';
CREATE ROLE treasury LOGIN PASSWORD 'treasury';
CREATE ROLE compliance LOGIN PASSWORD 'compliance';
CREATE ROLE bankace LOGIN PASSWORD 'bankace';
CREATE DATABASE iam_db OWNER iam;
CREATE DATABASE treasury_db OWNER treasury;
CREATE DATABASE compliance_db OWNER compliance;
-- 单体形态（apps/bankace-monolith）：单库，schema iam / treasury / compliance / platform
CREATE DATABASE bankace_db OWNER bankace;
REVOKE ALL ON DATABASE iam_db FROM PUBLIC;
REVOKE ALL ON DATABASE treasury_db FROM PUBLIC;
REVOKE ALL ON DATABASE compliance_db FROM PUBLIC;
REVOKE ALL ON DATABASE bankace_db FROM PUBLIC;
