"""Synthetic read-only demo identity and records for a fresh, dedicated installation."""
SUBJECT = '00000000-0000-4000-8000-000000000035'


def seed(issuer):
    # The issuer comes from the installer's validated HTTP(S) origin.
    if "'" in issuer:
        raise ValueError('Invalid issuer')
    return f"""
BEGIN;
INSERT INTO app_identities(id, issuer, subject)
VALUES ('{SUBJECT}', '{issuer}', '{SUBJECT}');
INSERT INTO workspaces(id,name) VALUES ('00000000-0000-4000-8000-000000000001','Synthetic demo');
INSERT INTO projects(id,workspace_id,name) VALUES ('00000000-0000-4000-8000-000000000002',
'00000000-0000-4000-8000-000000000001','Sample services');
INSERT INTO workspace_memberships(workspace_id,identity_id,role)
VALUES ('00000000-0000-4000-8000-000000000001','{SUBJECT}','MEMBER');
INSERT INTO project_memberships(workspace_id,project_id,identity_id,role)
VALUES ('00000000-0000-4000-8000-000000000001','00000000-0000-4000-8000-000000000002','{SUBJECT}','VIEWER');
INSERT INTO monitored_services(id,project_id,service_key,display_name,environment)
VALUES ('00000000-0000-4000-8000-000000000003','00000000-0000-4000-8000-000000000002',
'checkout-sample','Checkout (synthetic sample)','STAGING');
INSERT INTO incidents(id,root_service_id,title,description,severity,status,created_at,updated_at,version)
VALUES ('00000000-0000-4000-8000-000000000004','00000000-0000-4000-8000-000000000003',
'Synthetic checkout outage','Demonstration data. No live outage or measured traffic.','SEV3','OPEN',now(),now(),0);
INSERT INTO service_health_monitors(service_id,health_status,total_checks,total_failed_checks,
last_checked_at,last_outcome,last_http_status,last_latency_ms)
VALUES ('00000000-0000-4000-8000-000000000003','DOWN',4,3,now(),'HTTP_ERROR',503,12);
COMMIT;
"""
