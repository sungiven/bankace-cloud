INSERT INTO currency (code, decimals, usd_per) VALUES
    ('USD', 2, 1),
    ('EUR', 2, 1.085),
    ('GBP', 2, 1.265),
    ('CNY', 2, 0.13986),
    ('KZT', 2, 0.0021044);

INSERT INTO currency_pair (pair, base_ccy, term_ccy, mid, pip, one_side_pips) VALUES
    ('EUR/USD', 'EUR', 'USD', 1.0850, 0.0001, 2),
    ('GBP/USD', 'GBP', 'USD', 1.2650, 0.0001, 2),
    ('USD/KZT', 'USD', 'KZT', 475.20, 0.01, 20),
    ('USD/CNY', 'USD', 'CNY', 7.1500, 0.0001, 10);

INSERT INTO holiday (holiday_date, currency, name) VALUES
    ('2026-01-01', '*',   '元旦'),
    ('2026-03-21', 'KZT', 'Nauryz'),
    ('2026-03-22', 'KZT', 'Nauryz'),
    ('2026-03-23', 'KZT', 'Nauryz'),
    ('2026-05-01', 'KZT', '劳动节'),
    ('2026-07-03', 'USD', '美国独立日(observed)'),
    ('2026-12-25', 'USD', '圣诞'),
    ('2026-12-25', 'EUR', '圣诞'),
    ('2026-12-25', 'GBP', '圣诞');

INSERT INTO counterparty (code, name, bic, resident) VALUES
    ('CITI_FX', 'Citi FX', 'CITIUS33', true),
    ('JPM_LDN', 'JP Morgan London', 'CHASGB2L', false);

INSERT INTO counterparty_balance (counterparty_code, currency, balance) VALUES
    ('CITI_FX', 'USD', 5000000),
    ('CITI_FX', 'EUR', 2000000),
    ('JPM_LDN', 'USD', 10000000),
    ('JPM_LDN', 'EUR', 5000000),
    ('JPM_LDN', 'GBP', 3000000);

INSERT INTO nostro_account (currency, correspondent, account_no, balance) VALUES
    ('USD', 'Correspondent USD', 'NOSTRO-USD-0001', 50000000),
    ('EUR', 'Correspondent EUR', 'NOSTRO-EUR-0001', 20000000),
    ('GBP', 'Correspondent GBP', 'NOSTRO-GBP-0001', 10000000),
    ('CNY', 'Correspondent CNY', 'NOSTRO-CNY-0001', 50000000),
    ('KZT', 'Correspondent KZT', 'NOSTRO-KZT-0001', 5000000000);

INSERT INTO gl_account (code, currency, name, normal_side)
SELECT '1801', code, '头寸-' || code, 'D' FROM currency;
INSERT INTO gl_account (code, currency, name, normal_side)
SELECT '2101', code, '客户结算-' || code, 'C' FROM currency;
-- 点差收入以 term 币种入账：USD / KZT / CNY
INSERT INTO gl_account (code, currency, name, normal_side)
SELECT '6011', ccy, '点差收入-FX', 'C' FROM (VALUES ('USD'), ('KZT'), ('CNY')) t(ccy);

INSERT INTO limit_line (level, ref_key, name, limit_amount, used_amount) VALUES
    ('GROUP',        'FX_ALL',       '全行外汇敞口',  30000000, 9200000),
    ('COUNTERPARTY', 'CITI_FX',      'Citi FX',       8000000,  2400000),
    ('COUNTERPARTY', 'JPM_LDN',      'JP Morgan',     6000000,  5100000),
    ('PRODUCT',      'SPOT',         '即期 Spot',     12000000, 3200000),
    ('PRODUCT',      'FORWARD',      '远期 Forward',  10000000, 4600000),
    ('PRODUCT',      'SWAP',         '掉期 Swap',     8000000,  2100000),
    ('TENOR',        'FWD_1Y_PLUS',  '1年以上远期',   5000000,  1200000);

INSERT INTO purpose_contract (contract_no, counterparty_code, purpose_code, purpose_name, status, amount_usd, used_usd)
VALUES ('SVC-2026-331', 'CITI_FX', '120', '服务贸易付汇', 'VERIFIED', 2000000, 0);
