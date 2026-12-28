package com.example.security.firewall;

import java.util.Arrays;

/**
 * Split DNS, not a generic packet proxy. One IPv4 virtual endpoint, UDP/53 only.
 * A and AAAA questions use the same path. Reject fragments, multiple questions,
 * ambiguous label encodings, answer injection and unexpected additional records.
 */
public final class DnsFrame {
    public static final String LOCAL = "192.0.2.1";
    public static final String RESOLVER = "192.0.2.2";
    public static final int MTU = 4096;
    private static final int OFFSET = 28;
    private final byte[] query;
    private final int port, end;
    public final String host;

    private DnsFrame(byte[] packet, int length, int end, String host) {
        this.query = Arrays.copyOfRange(packet, OFFSET, length);
        this.port = read(packet, 20);
        this.end = end - OFFSET;
        this.host = host;
    }

    private static int read(byte[] b, int i) {
        return ((b[i] & 255) << 8) | (b[i+1] & 255);
    }

    private static void write(byte[] b, int i, int value) {
        b[i] = (byte)(value >>> 8);
        b[i+1] = (byte)value;
    }

    public static DnsFrame parse(byte[] packet, int n) {
        if (n < 45 || n > MTU || n > packet.length || packet[0] != 0x45 ||
                read(packet, 2) != n || (read(packet, 6) & 0xbfff) != 0 || packet[9] != 17 ||
                read(packet, 12) != 0xc000 || read(packet, 14) != 0x0201 ||
                read(packet, 16) != 0xc000 || read(packet, 18) != 0x0202 ||
                read(packet, 20) == 0 || read(packet, 22) != 53 || read(packet, 24) != n - 20 ||
                (read(packet, 30) & ~0x0130) != 0 || read(packet, 32) != 1 ||
                read(packet, 34) != 0 || read(packet, 36) != 0 || read(packet, 38) > 1) return null;
        StringBuilder name = new StringBuilder();
        int i = 40;
        while (i < n && packet[i] != 0) {
            int length = packet[i++] & 255;
            if (length > 63 || i + length >= n) return null;
            if (name.length() != 0) name.append('.');
            for (int j = 0; j < length; j++) {
                int c = packet[i++] & 255;
                if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' ||
                        c >= '0' && c <= '9' || c == '-' || c == '_')) return null;
                name.append((char)c);
            }
            if (name.length() > 253) return null;
        }
        if (name.length() == 0 || i + 5 > n || read(packet, i + 3) != 1) return null;
        int end = i + 5;
        if (read(packet, 38) == 0) {
            if (end != n) return null;
        } else if (end + 11 > n || packet[end] != 0 || read(packet, end + 1) != 41 ||
                end + 11 + read(packet, end + 9) != n) return null;
        return new DnsFrame(packet, n, end, name.toString());
    }

    public byte[] question() { return query.clone(); }

    public byte[] blocked() { return error(3); }
    public byte[] failed() { return error(2); }

    private byte[] error(int code) {
        byte[] response = Arrays.copyOf(query, end);
        write(response, 2, 0x8080 | (read(query, 2) & 0x0100) | code);
        write(response, 10, 0);
        return wrap(response);
    }

    /** Android's network-bound resolver may rewrite the transaction ID. Verify
     * QR, opcode, question and size, then restore the caller's ID. */
    public byte[] answer(byte[] response) {
        if (response == null || response.length < end || response.length > MTU - OFFSET ||
                (read(response, 2) & 0xf800) != 0x8000 || read(response, 4) != 1) return failed();
        for (int i = 12; i < end; i++) if (query[i] != response[i]) return failed();
        return wrap(response);
    }

    private byte[] wrap(byte[] dns) {
        byte[] packet = new byte[OFFSET + dns.length];
        packet[0] = 0x45;
        write(packet, 2, packet.length);
        packet[8] = 64;
        packet[9] = 17;
        write(packet, 12, 0xc000);
        write(packet, 14, 0x0202);
        write(packet, 16, 0xc000);
        write(packet, 18, 0x0201);
        write(packet, 20, 53);
        write(packet, 22, port);
        write(packet, 24, dns.length + 8);
        System.arraycopy(dns, 0, packet, OFFSET, dns.length);
        write(packet, OFFSET, read(query, 0));
        write(packet, 10, checksum(packet, 0, 20, 0));
        int udp = checksum(packet, 12, packet.length, 17 + 8 + dns.length);
        write(packet, 26, udp == 0 ? 65535 : udp);
        return packet;
    }

    private static int checksum(byte[] data, int start, int end, int sum) {
        for (int i = start; i < end; i += 2) {
            sum += (data[i] & 255) << 8;
            if (i + 1 < end) sum += data[i+1] & 255;
        }
        while ((sum >>> 16) != 0) sum = (sum & 65535) + (sum >>> 16);
        return (~sum) & 65535;
    }
}
