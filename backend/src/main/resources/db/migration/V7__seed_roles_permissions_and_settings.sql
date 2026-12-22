-- ============================================================================
-- V7: Seed System Roles, Granular Permissions, Role Mappings & Default Settings
-- ============================================================================

INSERT INTO roles (code, name, is_system, description) VALUES
    ('CUSTOMER',           'Customer',           TRUE, 'Applicant submitting and tracking own visa applications'),
    ('SUPER_ADMIN',        'Super Admin',        TRUE, 'Full unrestricted platform administration and security controls'),
    ('ADMIN',              'Admin',              TRUE, 'Operational and configuration administrator'),
    ('OPERATIONS_MANAGER', 'Operations Manager', TRUE, 'Manages staff assignments, escalations, and partner SLA queues'),
    ('PROCESSING_STAFF',   'Processing Staff',   TRUE, 'Handles assigned applications and partner submissions'),
    ('DOCUMENT_VERIFIER',  'Document Verifier',  TRUE, 'Reviews and verifies/rejects uploaded passenger documents'),
    ('FINANCE_MANAGER',    'Finance Manager',    TRUE, 'Manages payment reconciliation, disputes, and refunds'),
    ('CUSTOMER_SUPPORT',   'Customer Support',   TRUE, 'Handles customer support tickets and non-financial inquiries');

INSERT INTO permissions (code, module, description) VALUES
    ('APPLICATION_CREATE_OWN',    'application', 'Create and submit own visa applications'),
    ('APPLICATION_READ_OWN',      'application', 'Read own visa applications and passenger statuses'),
    ('APPLICATION_READ_ASSIGNED', 'application', 'Read applications assigned to staff member'),
    ('APPLICATION_READ_ALL',      'application', 'Read all platform applications'),
    ('APPLICATION_ASSIGN_STAFF',  'application', 'Assign or reassign staff to applications'),
    ('APPLICATION_UPDATE_STATUS', 'application', 'Transition application/passenger processing status'),
    ('DOCUMENT_UPLOAD_OWN',       'document',    'Upload documents for own applications'),
    ('DOCUMENT_READ_OWN',         'document',    'Access pre-signed URLs for own documents and final visas'),
    ('DOCUMENT_VERIFY',           'document',    'Verify or reject clean applicant documents'),
    ('DOCUMENT_UPLOAD_FINAL_VISA','document',    'Upload issued final visa PDFs'),
    ('CATALOGUE_READ',            'catalogue',   'Browse active visa types, requirements, and pricing'),
    ('CATALOGUE_MANAGE',          'catalogue',   'Create and update visa types, requirements, and pricing'),
    ('PARTNER_MANAGE',            'partner',     'Manage authorized UAE processing partners'),
    ('PARTNER_SUBMIT',            'partner',     'Submit verified passengers to partners and log outcomes'),
    ('PAYMENT_INITIATE_OWN',      'payment',     'Initiate payment checkout for own applications'),
    ('PAYMENT_READ_ALL',          'payment',     'View all payments, attempts, disputes, and reconciliation alerts'),
    ('REFUND_MANAGE',             'payment',     'Initiate and reconcile refunds'),
    ('SUPPORT_TICKET_OWN',        'support',     'Create and reply to own support tickets'),
    ('SUPPORT_TICKET_MANAGE',     'support',     'View and respond to customer support tickets'),
    ('AUDIT_READ',                'audit',       'View immutable activity logs'),
    ('SETTINGS_MANAGE',           'audit',       'Update platform configuration settings'),
    ('USER_MANAGE',               'identity',    'Create, suspend, and manage staff/customer accounts and roles');

-- SUPER_ADMIN receives all permissions
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.code = 'SUPER_ADMIN';

-- CUSTOMER baseline permissions
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'CATALOGUE_READ',
    'APPLICATION_CREATE_OWN',
    'APPLICATION_READ_OWN',
    'DOCUMENT_UPLOAD_OWN',
    'DOCUMENT_READ_OWN',
    'PAYMENT_INITIATE_OWN',
    'SUPPORT_TICKET_OWN'
)
WHERE r.code = 'CUSTOMER';

-- DOCUMENT_VERIFIER baseline permissions
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'CATALOGUE_READ',
    'APPLICATION_READ_ASSIGNED',
    'DOCUMENT_VERIFY'
)
WHERE r.code = 'DOCUMENT_VERIFIER';

-- PROCESSING_STAFF baseline permissions
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'CATALOGUE_READ',
    'APPLICATION_READ_ASSIGNED',
    'APPLICATION_UPDATE_STATUS',
    'PARTNER_SUBMIT',
    'DOCUMENT_UPLOAD_FINAL_VISA'
)
WHERE r.code = 'PROCESSING_STAFF';

-- OPERATIONS_MANAGER baseline permissions
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'CATALOGUE_READ',
    'APPLICATION_READ_ALL',
    'APPLICATION_ASSIGN_STAFF',
    'APPLICATION_UPDATE_STATUS',
    'DOCUMENT_VERIFY',
    'DOCUMENT_UPLOAD_FINAL_VISA',
    'PARTNER_MANAGE',
    'PARTNER_SUBMIT',
    'SUPPORT_TICKET_MANAGE',
    'AUDIT_READ'
)
WHERE r.code = 'OPERATIONS_MANAGER';

-- FINANCE_MANAGER baseline permissions
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'CATALOGUE_READ',
    'APPLICATION_READ_ALL',
    'PAYMENT_READ_ALL',
    'REFUND_MANAGE',
    'AUDIT_READ'
)
WHERE r.code = 'FINANCE_MANAGER';

-- CUSTOMER_SUPPORT baseline permissions
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'CATALOGUE_READ',
    'APPLICATION_READ_ALL',
    'SUPPORT_TICKET_MANAGE'
)
WHERE r.code = 'CUSTOMER_SUPPORT';

-- ADMIN baseline permissions
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'CATALOGUE_READ',
    'CATALOGUE_MANAGE',
    'APPLICATION_READ_ALL',
    'APPLICATION_ASSIGN_STAFF',
    'APPLICATION_UPDATE_STATUS',
    'DOCUMENT_VERIFY',
    'DOCUMENT_UPLOAD_FINAL_VISA',
    'PARTNER_MANAGE',
    'PARTNER_SUBMIT',
    'PAYMENT_READ_ALL',
    'SUPPORT_TICKET_MANAGE',
    'AUDIT_READ',
    'SETTINGS_MANAGE',
    'USER_MANAGE'
)
WHERE r.code = 'ADMIN';

-- Default platform settings
INSERT INTO settings (setting_key, setting_value, value_type, description) VALUES
    ('pii.retention_days',            '180',  'INTEGER', 'Default days after completion/cancellation before S3 PII hard-purge'),
    ('document.max_file_size_bytes',  '10485760', 'INTEGER', 'Maximum allowed upload size per document (10 MiB)'),
    ('application.reference_prefix',  'DVP',  'STRING',  'Prefix used for human-readable application reference numbers'),
    ('platform.default_currency',     'AED',  'STRING',  'Default base currency for UAE visa pricing');
