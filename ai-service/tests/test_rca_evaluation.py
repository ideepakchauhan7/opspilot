from evaluate_rca import classify


def test_rubric_scores_first_category_and_rejects_ambiguous_text():
    assert classify('DNS resolution returned NXDOMAIN.') == 'DNS_FAILURE'
    assert classify('The TLS certificate has expired.') == 'TLS_EXPIRY'
    assert classify('Database connection pool exhaustion may explain the timeout.') == 'DB_POOL_EXHAUSTION'
    assert classify('An upstream provider outage may explain the errors.') == 'UPSTREAM_OUTAGE'
    assert classify('The new release introduced a regression.') == 'DEPLOYMENT_REGRESSION'
    assert classify('DNS or TLS problems may explain this.') == 'AMBIGUOUS'
    assert classify('') == 'UNCLASSIFIED'
