INSERT INTO plugin (id, code, base_url, mtls_cert_fingerprint, version, status, registered_at) VALUES
    ('b0000000-0000-0000-0000-000000000001', 'card-qr', 'http://localhost:8083', NULL, '0.1.0', 'ACTIVE', now()),
    ('b0000000-0000-0000-0000-000000000002', 'paypal',  'http://localhost:8084', NULL, '0.1.0', 'ACTIVE', now()),
    ('b0000000-0000-0000-0000-000000000003', 'crypto',  'http://localhost:8085', NULL, '0.1.0', 'ACTIVE', now());

INSERT INTO payment_method (id, code, name, plugin_id, currencies, active) VALUES
    ('c0000000-0000-0000-0000-000000000001', 'CARD',   'Payment card',   'b0000000-0000-0000-0000-000000000001', ARRAY['RSD', 'EUR', 'USD'], TRUE),
    ('c0000000-0000-0000-0000-000000000002', 'IPS_QR', 'IPS QR code',    'b0000000-0000-0000-0000-000000000001', ARRAY['RSD', 'EUR', 'USD'], TRUE),
    ('c0000000-0000-0000-0000-000000000003', 'PAYPAL', 'PayPal',         'b0000000-0000-0000-0000-000000000002', ARRAY['RSD', 'EUR', 'USD'], TRUE),
    ('c0000000-0000-0000-0000-000000000004', 'CRYPTO', 'Cryptocurrency', 'b0000000-0000-0000-0000-000000000003', ARRAY['RSD', 'EUR', 'USD'], TRUE);
