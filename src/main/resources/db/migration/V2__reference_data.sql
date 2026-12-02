-- Reference rows are inserted only when absent, preserving existing descriptions and limits.
INSERT INTO permission (name, description) VALUES
  ('SEE_PERSONAL_INFO', 'See personal information'),
  ('SEE_TRANSACTION_HISTORY', 'See transaction history'),
  ('SEE_ALL_TRANSACTIONS', 'See all transactions'),
  ('SEE_ALL_CUSTOMER_INFO', 'See all customer information'),
  ('CREATE_ACCOUNT', 'Create account'),
  ('DELETE_ACCOUNT', 'Delete account')
ON DUPLICATE KEY UPDATE name = name;

INSERT INTO role (name, description) VALUES
  ('CUSTOMER', 'Customer role'),
  ('ADMIN', 'Admin role')
ON DUPLICATE KEY UPDATE name = name;

INSERT INTO role_permissions (role_id, permission_id) VALUES
  ('CUSTOMER', 'SEE_PERSONAL_INFO'),
  ('CUSTOMER', 'SEE_TRANSACTION_HISTORY'),
  ('ADMIN', 'SEE_PERSONAL_INFO'),
  ('ADMIN', 'SEE_TRANSACTION_HISTORY'),
  ('ADMIN', 'SEE_ALL_TRANSACTIONS'),
  ('ADMIN', 'SEE_ALL_CUSTOMER_INFO'),
  ('ADMIN', 'CREATE_ACCOUNT'),
  ('ADMIN', 'DELETE_ACCOUNT')
ON DUPLICATE KEY UPDATE role_id = role_id;

INSERT INTO customer_type (id, code, max_transaction_limit)
SELECT UUID_TO_BIN(UUID()), 'INDIVIDUAL', 50000000.00
WHERE NOT EXISTS (SELECT 1 FROM customer_type WHERE code = 'INDIVIDUAL');

INSERT INTO customer_type (id, code, max_transaction_limit)
SELECT UUID_TO_BIN(UUID()), 'BUSINESS', 500000000.00
WHERE NOT EXISTS (SELECT 1 FROM customer_type WHERE code = 'BUSINESS');
