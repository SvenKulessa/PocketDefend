package com.example.security.firewall;

import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Public entry point for the same offline contract in JUnit and a local Java-only run. */
public final class FirewallContract {
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
    private static byte[] question(String host) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(raw);
        d.writeInt(0x45000000);
        d.writeInt(0x00004000);
        d.writeInt(0x40110000);
        d.writeInt(0xc0000201);
        d.writeInt(0xc0000202);
        d.writeInt(0x27440035);
        d.writeInt(0);
        d.writeInt(0x5f870100);
        d.writeInt(0x00010000);
        d.writeInt(0);
        for (String part : host.split("\\.")) {
            d.writeByte(part.length());
            d.writeBytes(part);
        }
        d.writeByte(0);
        d.writeShort(28);
        d.writeShort(1);
        byte[] bytes = raw.toByteArray();
        bytes[2] = (byte)(bytes.length >>> 8);
        bytes[3] = (byte)bytes.length;
        bytes[24] = (byte)((bytes.length-20) >>> 8);
        bytes[25] = (byte)(bytes.length-20);
        return bytes;
    }

    private static int sum(byte[] b, int start, int end) {
        int value = 0;
        for (int i = start; i < end; i++) value += (b[i] & 255) << ((i % 2 == 0) ? 8 : 0);
        return value % 65535;
    }

    public static void packets() throws Exception {
        byte[] q = question("Demo.invalid");
        DnsFrame frame = DnsFrame.parse(q, q.length);
        check(frame != null && frame.host.equals("Demo.invalid"));
        for (int i = 0; i < q.length; i++) {
            byte[] copy = Arrays.copyOf(q, i);
            if (i > 28) { copy[3] = (byte)i; copy[25] = (byte)(i-20); }
            check(DnsFrame.parse(copy, i) == null);
        }
        for (int i : new int[]{0, 6, 9, 15, 19, 23, 24, 30, 33, 35, 37, 39, 40, 42}) {
            byte[] wrong = q.clone();
            wrong[i] = (byte)255;
            check(DnsFrame.parse(wrong, wrong.length) == null);
        }
        byte[] blocked = frame.blocked();
        check((blocked[31]&15) == 3 && blocked[15] == 2 && blocked[19] == 1 && blocked[21] == 53);
        check(sum(blocked, 0, 20) == 0 && (sum(blocked, 12, blocked.length) + 17 + blocked.length-20) % 65535 == 0);
        byte[] reply = frame.question();
        reply[0] = 0;
        reply[2] |= (byte)128;
        check(frame.answer(reply)[28] == q[28] && frame.answer(reply)[31] == 0);
        reply[13] ^= 1;
        check(Arrays.equals(frame.failed(), frame.answer(reply)));
        check((frame.answer(null)[31] & 15) == 2);
        byte[] opt = Arrays.copyOf(q, q.length+11);
        opt[3] += 11; opt[25] += 11; opt[39] = 1; opt[q.length+2] = 41;
        check(Arrays.equals(blocked, DnsFrame.parse(opt, opt.length).blocked()));
        opt[opt.length-1] = 9;
        check(DnsFrame.parse(opt, opt.length) == null);
        Random random = new Random(20261212);
        for (int i = 0; i < 10000; i++) {
            byte[] bytes = q.clone();
            bytes[random.nextInt(bytes.length)] = (byte)random.nextInt(256);
            DnsFrame.parse(bytes, bytes.length);
        }
    }

    public static void rules(File assets) throws Exception {
        DomainRules.Source source = path -> new FileInputStream(new File(assets, path));
        List<String> samples = new ArrayList<>();
        DomainRules prev = null;
        int level = 0;
        for (DomainRules.Category category : DomainRules.Category.values()) {
            DomainRules rules = new DomainRules(source, ++level);
            check(rules.match("example.invalid") == null);
            try (BufferedReader stream = new BufferedReader(new InputStreamReader(
                    new GZIPInputStream(source.open("firewall/" + category.name() + ".gz"))))) {
                int count = 0;
                String name;
                while ((name = stream.readLine()) != null) {
                    count++;
                    check(rules.match(name) != null);
                    if (samples.size() < level && (prev == null || prev.match(name) == null)) samples.add(name);
                }
                check(count == category.count);
            }
            check(samples.size() == level);
            for (int i = 0; i < level; i++) {
                String sample = samples.get(i);
                check(rules.match(sample.toUpperCase(Locale.ROOT)) == DomainRules.Category.values()[i]);
                check(rules.match(sample + ".invalid") == null);
                DnsFrame frame = DnsFrame.parse(question(sample), question(sample).length);
                check(frame != null && rules.match(frame.host) != null);
            }
            prev = rules;
        }
        check(DomainRules.canonical("ExAmple.Org.").equals("example.org"));
        for (String bad : new String[]{"", "example.org/path", "example..org", "1.1.1.1", "x@y.org"}) {
            try { DomainRules.canonical(bad); throw new AssertionError(); }
            catch (IllegalArgumentException expected) { /* reject */ }
        }
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(data)) { gz.write(65); }
        try {
            new DomainRules(path -> new ByteArrayInputStream(data.toByteArray()), 1);
            throw new AssertionError();
        } catch (IOException expected) { /* no partial rules */ }
    }

    public static void journal() {
        TrafficJournal j = new TrafficJournal();
        j.event(1, TrafficJournal.Event.MALWARE);
        check(j.size() == 0);
        j.configure(TrafficJournal.Mode.BLOCKS);
        j.event(1, TrafficJournal.Event.ALLOWED);
        j.event(1, TrafficJournal.Event.ERROR);
        j.event(123456, TrafficJournal.Event.SCAM);
        check(j.size() == 1 && j.csv().endsWith("2,SCAM,,\n"));
        j.configure(TrafficJournal.Mode.DNS);
        check(j.size() == 0);
        for (int i = 0; i < 300; i++) j.event(60000L*i, TrafficJournal.Event.ALLOWED);
        check(j.size() == 256 && !j.csv().contains("\n43,") && j.csv().contains("\n44,"));
        j.configure(TrafficJournal.Mode.VOLUME);
        j.volume(0, -1, 0);
        j.volume(0, 5, 6);
        j.volume(0, 0, 0);
        j.volume(60000, 50, 90);
        check(j.size() == 1 && j.csv().endsWith("1,VOLUME,50,90\n"));
        j.clear();
        check(j.size() == 0 && !j.csv().contains("VOLUME"));
    }

    public static void bulletins() throws Exception {
        String hostile = "Android Security Bulletin 2026-12-01 <td>EoP</td> CVE-2026-99999 CVE-2026-99999 " +
            "<script>unsafe</script> upload diagnostics";
        AndroidBulletin result = AndroidBulletin.parse("2026-12-01", hostile);
        check(result.references == 1 && result.types.equals("EoP"));
        check(!result.summary().contains("unsafe") && !result.summary().contains("upload"));
        try {
            AndroidBulletin.parse("2026-11-01", hostile);
            throw new AssertionError();
        } catch (IOException expected) { /* wrong month */ }
    }

    public static void main(String[] args) throws Exception {
        packets(); rules(new File(args[0])); journal(); bulletins();
        System.out.println("PASS: packet validation, all four pinned rule sets, private journal, advisory bulletin");
    }
}
