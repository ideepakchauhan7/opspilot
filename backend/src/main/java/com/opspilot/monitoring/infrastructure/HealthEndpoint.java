package com.opspilot.monitoring.infrastructure;

import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

public final class HealthEndpoint implements DnsResolver {

    public static URI validate(String url) {
        URI uri = URI.create(url);
        String host = uri.getHost() == null ? null : uri.getHost().toLowerCase(java.util.Locale.ROOT);
        if (host == null || !host.matches("[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,63}")
                || host.endsWith(".localhost") || host.endsWith(".local")
                || !(("https".equals(uri.getScheme()) && (uri.getPort() == -1 || uri.getPort() == 443))
                    || ("http".equals(uri.getScheme()) && (uri.getPort() == -1 || uri.getPort() == 80)))
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null || !uri.getRawPath().matches("/[a-zA-Z0-9._/-]*")
                || uri.getRawPath().contains("/../") || uri.getRawPath().endsWith("/..")
                || !uri.normalize().equals(uri) || url.length() > 1024) {
            throw new IllegalArgumentException("Invalid health endpoint");
        }
        return uri;
    }

    // The connection manager connects to these exact addresses. Never validate
    // a hostname and then give another resolver a chance to change the answer.
    @Override
    public InetAddress[] resolve(String host) throws UnknownHostException {
        return publicAddresses(SystemDefaultDnsResolver.INSTANCE.resolve(host));
    }

    static InetAddress[] publicAddresses(InetAddress[] addresses) throws UnknownHostException {
        if (addresses.length == 0) {
            throw new UnknownHostException("Empty health endpoint answer");
        }
        for (var address : addresses) {
            if (!isPublic(address.getAddress())) {
                throw new UnknownHostException("Restricted health endpoint address");
            }
        }
        return addresses;
    }

    private static boolean isPublic(byte[] ip) {
        int first = Byte.toUnsignedInt(ip[0]);
        int second = Byte.toUnsignedInt(ip[1]);
        int third = Byte.toUnsignedInt(ip[2]);
        if (ip.length == 16) {
            // Global unicast only, excluding special assignments, documentation and 6to4.
            int prefix = first * 256 + second;
            return (first & 0xe0) == 0x20
                    && !(prefix == 0x2001 && (third < 2 || (third == 13 && ip[3] == (byte) 184)))
                    && prefix != 0x2002 && !(prefix == 0x3fff && third < 16);
        }
        return first != 0 && first != 10 && first != 127 && first < 224
                && !(first == 100 && second >= 64 && second <= 127)
                && !(first == 169 && second == 254)
                && !(first == 172 && second >= 16 && second <= 31)
                && !(first == 192 && (second == 168 || (second == 0 && (third == 0 || third == 2))
                        || (second == 88 && third == 99)))
                && !(first == 198 && (second == 18 || second == 19 || (second == 51 && third == 100)))
                && !(first == 203 && second == 0 && third == 113)
                && !(first == 168 && second == 63 && third == 129 && ip[3] == 16);
    }

    @Override
    public String resolveCanonicalHostname(String host) {
        return host;
    }
}
