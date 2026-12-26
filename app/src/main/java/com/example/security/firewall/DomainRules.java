package com.example.security.firewall;

import java.io.*;
import java.net.IDN;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Exact hostnames only. No heuristics on suffixes, URLs, other packages or payloads. */
public final class DomainRules {
    public enum Category {
        Malware(27235, "a79dcad6805c6e7719eeae18ca9f4fc6f359f88ebce183ca4e6fda58be0dceb5"),
        Scam(6186, "38c0ee9d354c3aa9c88c1f50505f94366afe450a5dc58eb4f2cc390e21c32d89"),
        Tracking(134567, "a7ebddd0506af192604560cc338bd21f3af9db4490e7f55df55cee467f56aeff"),
        Risk(1289, "3bea07981e6c84d263457e03949d529cabfc783093e96073b0262c20fed8d6b3");
        final int count;
        final String digest;
        Category(int count, String digest) { this.count = count; this.digest = digest; }
    }

    public interface Source { InputStream open(String path) throws IOException; }
    private final Map<Category, String[]> lists = new EnumMap<>(Category.class);

    public DomainRules(Source source, int depth) throws IOException {
        if (depth < 1 || depth > Category.values().length) throw new IllegalArgumentException();
        for (Category category : Category.values()) {
            if (category.ordinal() == depth) break;
            lists.put(category, load(source, category));
        }
    }

    private static String[] load(Source source, Category category) throws IOException {
        MessageDigest sha;
        try { sha = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        String[] result = new String[category.count];
        try (InputStream asset = source.open("firewall/" + category.name() + ".gz");
             InputStream in = new DigestInputStream(new GZIPInputStream(asset), sha);
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII))) {
            for (int i = 0; i < result.length; i++) {
                String line = reader.readLine();
                if (line == null || line.length() > 253 ||
                        (i > 0 && result[i - 1].compareTo(line) >= 0)) throw new IOException("Invalid list");
                result[i] = line;
            }
            if (reader.readLine() != null) throw new IOException("Unexpected records");
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : sha.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 255));
        if (!category.digest.contentEquals(hex)) throw new IOException("List integrity");
        return result;
    }

    public static String canonical(String input) {
        if (input.length() > 254) throw new IllegalArgumentException();
        String name = input.endsWith(".") ? input.substring(0, input.length() - 1) : input;
        if (name.isEmpty() || name.length() > 253 || name.contains("..")) throw new IllegalArgumentException();
        String ascii = IDN.toASCII(name, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
        if (ascii.length() > 253 || !ascii.contains(".") || ascii.endsWith(".") ||
                ascii.matches("[0-9.]+")) throw new IllegalArgumentException();
        return ascii;
    }

    /** Caller passes the ASCII wire name or an explicitly normalized manual entry. */
    public Category match(String ascii) {
        String key = ascii.toLowerCase(Locale.ROOT);
        for (Map.Entry<Category, String[]> entry : lists.entrySet()) {
            if (Arrays.binarySearch(entry.getValue(), key) >= 0) return entry.getKey();
        }
        return null;
    }
}
