-- ============================================================================
-- LedgerFlow — Sample Seed Data
-- Idempotent: uses ON CONFLICT DO NOTHING so this can run on every startup.
-- ============================================================================

-- 1. Sample Customers
INSERT INTO customers (customer_id, full_name, email, phone_number)
VALUES
    ('a1b2c3d4-e5f6-7890-abcd-ef1234567890', 'Aarav Sharma', 'aarav.sharma@example.com', '+91-9876543210'),
    ('b2c3d4e5-f6a7-8901-bcde-f12345678901', 'Priya Patel', 'priya.patel@example.com', '+91-9123456789'),
    ('c3d4e5f6-a7b8-9012-cdef-123456789012', 'Rohan Mehta', 'rohan.mehta@example.com', '+91-9988776655')
ON CONFLICT DO NOTHING;

-- 2. Sample Accounts
-- Aarav has 2 accounts: Savings (50,000) and Current (1,25,000)
INSERT INTO accounts (account_id, customer_id, account_number, balance, currency, status)
VALUES
    ('11111111-1111-1111-1111-111111111111', 'a1b2c3d4-e5f6-7890-abcd-ef1234567890',
     'ACC-SAV-001', 50000.00, 'INR', 'ACTIVE'),
    ('22222222-2222-2222-2222-222222222222', 'a1b2c3d4-e5f6-7890-abcd-ef1234567890',
     'ACC-CUR-002', 125000.00, 'INR', 'ACTIVE')
ON CONFLICT DO NOTHING;

-- Priya has 2 accounts: one Active (75,000) and one Frozen (10,000)
INSERT INTO accounts (account_id, customer_id, account_number, balance, currency, status)
VALUES
    ('33333333-3333-3333-3333-333333333333', 'b2c3d4e5-f6a7-8901-bcde-f12345678901',
     'ACC-SAV-003', 75000.00, 'INR', 'ACTIVE'),
    ('44444444-4444-4444-4444-444444444444', 'b2c3d4e5-f6a7-8901-bcde-f12345678901',
     'ACC-SAV-004', 10000.00, 'INR', 'FROZEN')
ON CONFLICT DO NOTHING;

-- Rohan has 1 Active account (2,00,000)
INSERT INTO accounts (account_id, customer_id, account_number, balance, currency, status)
VALUES
    ('55555555-5555-5555-5555-555555555555', 'c3d4e5f6-a7b8-9012-cdef-123456789012',
     'ACC-CUR-005', 200000.00, 'INR', 'ACTIVE')
ON CONFLICT DO NOTHING;
