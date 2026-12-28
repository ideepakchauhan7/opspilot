from evaluate_controlled import classify


def test_controlled_rubric_requires_specific_categories_and_rejects_wrong_tls_cause():
    assert classify('The hostname fails DNS resolution.') == 'DNS_CONFIGURATION'
    assert classify('The certificate is untrusted.') == 'TLS_TRUST_FAILURE'
    assert classify('An expired certificate is the problem.') == 'WRONG_TLS_EXPIRY_DIAGNOSIS'
    assert classify('The upstream provider is unavailable.') == 'UPSTREAM_UNAVAILABLE'
    assert classify('Revision 2 introduced a division by zero.') == 'BAD_DEPLOYMENT'
    assert classify('The worker thread pool is exhausted.') == 'THREAD_POOL_EXHAUSTION'
    assert classify('DNS or TLS failures are possible.') == 'AMBIGUOUS'
    assert classify('The server has a hardware issue.') == 'UNCLASSIFIED'
