INSERT INTO iam_role (code, name) VALUES
 ('TRADER', '交易员'), ('RISK_MANAGER', '风控经理'), ('COMPLIANCE_OFFICER', '合规专员'),
 ('RELATIONSHIP_MANAGER', '客户经理'), ('OPERATIONS', '运营专员'), ('SYS_ADMIN', '系统管理员');

INSERT INTO iam_role_permission (role_code, module, level) VALUES
 ('TRADER', 'TREASURY', 'OPERATE'),
 ('RISK_MANAGER', 'TREASURY', 'APPROVE'), ('RISK_MANAGER', 'REPORTS', 'OPERATE'),
 ('COMPLIANCE_OFFICER', 'COMPLIANCE', 'APPROVE'), ('COMPLIANCE_OFFICER', 'FATCA', 'APPROVE'),
 ('COMPLIANCE_OFFICER', 'WORKFLOW', 'APPROVE'),
 ('RELATIONSHIP_MANAGER', 'WEALTH', 'OPERATE'), ('RELATIONSHIP_MANAGER', 'REPORTS', 'VIEW'),
 ('OPERATIONS', 'WORKFLOW', 'OPERATE'), ('OPERATIONS', 'TREASURY', 'VIEW'), ('OPERATIONS', 'WEALTH', 'VIEW'),
 ('SYS_ADMIN', 'TREASURY', 'ADMIN'), ('SYS_ADMIN', 'WEALTH', 'ADMIN'), ('SYS_ADMIN', 'COMPLIANCE', 'ADMIN'),
 ('SYS_ADMIN', 'FATCA', 'ADMIN'), ('SYS_ADMIN', 'WORKFLOW', 'ADMIN'), ('SYS_ADMIN', 'REPORTS', 'ADMIN'),
 ('SYS_ADMIN', 'SYSTEM', 'ADMIN');

-- password_hash 留空，由 DevPasswordInitializer 按配置注入初始密码哈希
INSERT INTO iam_user (id, emp_no, name, username, password_hash, department, status) VALUES
 ('U-1001', 'E1001', '陈明', 'chenming', NULL, '资金交易部', 'ACTIVE'),
 ('U-1002', 'E1002', '周丽', 'zhouli', NULL, '风险管理部', 'DISABLED'),
 ('U-1003', 'E1003', '刘洋', 'liuyang', NULL, '风险管理部', 'ACTIVE'),
 ('U-1004', 'E1004', '李娜', 'lina', NULL, '财富管理部', 'ACTIVE'),
 ('U-1005', 'E1005', '赵敏', 'zhaomin', NULL, '合规部', 'ACTIVE'),
 ('U-1006', 'E1006', '演示用户', 'demo_biz', NULL, '信息技术部', 'ACTIVE');

INSERT INTO iam_user_role (user_id, role_code) VALUES
 ('U-1001', 'TRADER'), ('U-1002', 'RISK_MANAGER'), ('U-1003', 'RISK_MANAGER'),
 ('U-1004', 'RELATIONSHIP_MANAGER'), ('U-1005', 'COMPLIANCE_OFFICER'), ('U-1006', 'SYS_ADMIN');
