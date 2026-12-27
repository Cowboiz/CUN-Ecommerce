package com.cun.ecommerce.identity.internal.application;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** Whose attempts are counted together. Only hashes, so the table contains no readable address. */
final class CounterKey {

    /** The provider gives a whole /64 network to one connection, so its owner could change the rest at will. */
    private static final int IPV6_NETWORK_BYTES = 8;

    private CounterKey() {}

    /** The same for every way to write an address. An IPv4 address inside an IPv6 address counts as IPv4. */
    static byte[] ofClient(String clientAddress) {
        try {
            // Otherwise Java would ask a name server.
            if (!clientAddress.matches("[0-9.]+|[0-9A-Fa-f:.]*:[0-9A-Fa-f:.]*(%.*)?")) {
                throw new IllegalArgumentException("Not a network address");
            }
            var address =
                    InetAddress.getByName(clientAddress.replaceFirst("%.*", "")).getAddress();
            return sha256(address.length == 4 ? address : Arrays.copyOf(address, IPV6_NETWORK_BYTES));
        } catch (UnknownHostException error) {
            throw new IllegalArgumentException("Not a network address");
        }
    }

    /** The same whether the account exists or not. */
    static byte[] ofAccount(String normalizedEmail) {
        return sha256(normalizedEmail.getBytes(StandardCharsets.UTF_8));
    }

    static byte[] ofAccountAndClient(String normalizedEmail, String clientAddress) {
        // Both parts have a fixed length, so two different pairs never give the same input.
        return sha256(ofAccount(normalizedEmail), ofClient(clientAddress));
    }

    private static byte[] sha256(byte[]... parts) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (var part : parts) {
                digest.update(part);
            }
            return digest.digest();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
